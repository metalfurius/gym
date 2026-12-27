package es.codeoverdose.gym.data

import android.app.Application
import es.codeoverdose.gym.domain.*
import kotlinx.coroutines.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=Application::class)
class DurableStoreTest {
    private lateinit var db:GymDatabase
    @Before fun setup(){val context=RuntimeEnvironment.getApplication();context.deleteDatabase("gym-native-v1.db");db=GymDatabase(context)}
    @After fun close(){db.close()}
    private fun draft()=Capture.start("owner",WireDocument("projects/test/databases/(default)/documents/users/owner/routines/routine",obj("name" to text("Routine"),"exercises" to arrayValue(listOf(mapValue(obj("name" to text("Squat"),"sets" to int(1),"type" to text("strength"))))))))
    private fun fields(id:String)=obj("userId" to text("owner"),"sessionId" to text(id),"ejercicios" to arrayValue(emptyList()))
    @Test fun `failed submitted draft persistence rolls back queue and invalidation`() {
        val d=draft();val id=d.getValue("captureId").jsonPrimitive.content;db.saveDraft("owner",d);db.local("backup.owner","retained")
        db.writableDatabase.execSQL("CREATE TRIGGER fail_draft BEFORE INSERT ON drafts BEGIN SELECT RAISE(IGNORE); END")
        val epoch=db.previousReferenceVersion("owner")
        assertTrue(runCatching{db.submit("owner",id,obj("userId" to str("owner"),"fields" to fields(id)),d)}.isFailure)
        assertTrue(db.pending("owner").isEmpty());assertEquals(d,db.draft("owner"));assertEquals("retained",db.local("backup.owner"));assertSame(epoch,db.previousReferenceVersion("owner"))
    }
    @Test fun `capture changed or removed after form collection cannot be resurrected by submit`() {
        val original=draft();val id=original.getValue("captureId").jsonPrimitive.content;db.saveDraft("owner",original)
        val edited=original.with("notes" to str("new intent"));db.saveDraft("owner",edited)
        assertTrue(runCatching{db.submit("owner",id,obj("userId" to str("owner"),"fields" to fields(id)),original)}.isFailure)
        assertEquals(edited,db.draft("owner"));assertTrue(db.pending("owner").isEmpty())
        db.saveDraft("owner",null)
        assertTrue(runCatching{db.submit("owner",id,obj("userId" to str("owner"),"fields" to fields(id)),original)}.isFailure)
        assertNull(db.draft("owner"));assertTrue(db.pending("owner").isEmpty())
    }
    @Test fun `acknowledgement failure preserves original intent and previous cache`() {
        val id=newId();val previous=WireDocument("projects/test/databases/(default)/documents/users/owner/sesiones_entrenamiento/$id",fields(id).with("notas" to text("before")))
        db.putDocument("owner","sessions",previous,id)
        db.enqueue("owner",id,"session.create",id,obj("userId" to str("owner"),"fields" to fields(id)))
        val pending=db.pending("owner").single()
        db.writableDatabase.execSQL("CREATE TRIGGER fail_ack BEFORE INSERT ON acknowledgements BEGIN SELECT RAISE(IGNORE); END")
        val epoch=db.previousReferenceVersion("owner")
        assertTrue(runCatching{db.acknowledge(pending,previous.copy(fields=fields(id)),"sessions")}.isFailure)
        assertEquals(pending,db.pending("owner").single());assertEquals(previous,db.documents("owner","sessions").single());assertNull(db.outcome("owner",id));assertSame(epoch,db.previousReferenceVersion("owner"))
    }
    @Test fun `parent outcomes survive queue acknowledgement and owner isolation`() {
        val parent=newId();val child=newId();db.enqueue("owner",parent,"session.edit","session",obj("userId" to str("owner")))
        db.enqueue("owner",child,"session.edit","session",obj("userId" to str("owner")),parent)
        db.acknowledge(db.pending("owner").first(),null)
        assertEquals("applied",db.outcome("owner",parent));assertEquals(parent,db.pending("owner").single().parent)
        assertNull(db.outcome("other",parent));assertTrue(db.pending("other").isEmpty())
        db.stateOperation(child,"owner","conflict","review");db.stateOperation(child,"owner","dismissed",null)
        assertEquals("conflict",db.outcome("owner",child));assertTrue(db.pending("owner").isEmpty())
    }
    @Test fun `scheduler failure after durable submission cannot invite a new identity`()=runBlocking {
        val vault=object:CredentialVault { var stored:Account?=Account("owner","test@example.invalid","test","refresh",Long.MAX_VALUE)
            override fun read()=stored;override fun write(value:Account){stored=value};override fun clear(){stored=null} }
        val auth=AuthStore(vault);val repo=GymRepository(auth,db,CloudClient(auth));repo.onQueued={error("scheduler unavailable")}
        val id=newId();repo.queueSession(auth.scope(),id,fields(id))
        assertEquals(id,db.pending("owner").single().id)
    }
    @Test fun `dismissed dependency observed by worker cannot be revived at claim`()=runBlocking {
        val vault=object:CredentialVault { override fun read()=Account("owner","test@example.invalid","test","refresh",Long.MAX_VALUE);override fun write(value:Account){};override fun clear(){} }
        val auth=AuthStore(vault);val repo=GymRepository(auth,db,CloudClient(auth));val parent=newId();val child=newId()
        db.enqueue("owner",parent,"session.edit","session",obj("userId" to str("owner")))
        db.enqueue("owner",child,"session.edit","session",obj("userId" to str("owner")),parent)
        db.stateOperation(child,"owner","dependency","waiting");val observed=db.pending("owner").last()
        db.acknowledge(db.pending("owner").first(),null)
        repo.dismissConflict(auth.scope(),child)
        assertNull(repo.claim(auth.scope(),observed.id));assertEquals("cancelled",db.outcome("owner",child))
        assertTrue(db.pending("owner").isEmpty())
    }
    @Test fun `malformed edit receipt proof or predecessor cannot acknowledge durable intent`() {
        val auth=AuthStore(object:CredentialVault{override fun read():Account?=null;override fun write(value:Account){};override fun clear(){}})
        val repo=GymRepository(auth,db,CloudClient(auth));val id=newId()
        val payload=obj("sessionId" to str("session"),"operationId" to str(id))
        val fields=obj("sessionId" to text("session"),"operationId" to text(id),"kind" to text("edit"),"status" to text("applied"),
            "intentHash" to text("a".repeat(64)),"afterHash" to text("b".repeat(64)),"revision" to int(1),"baseUpdateTime" to text("2026-12-01T10:00:00Z"),
            "predecessorOperationId" to nil(),"proof" to arrayValue(emptyList()))
        val receipt=WireDocument("test/$id",fields)
        assertTrue(repo.validEditReceipt(receipt,payload))
        assertFalse(repo.validEditReceipt(receipt.copy(fields=fields.with("predecessorOperationId" to text("short"))),payload))
        assertFalse(repo.validEditReceipt(receipt.copy(fields=fields.with("proof" to arrayValue(listOf(mapValue(obj("index" to int(-1),"sets" to arrayValue(listOf(int(-2))))))))),payload))
        assertFalse(repo.validEditReceipt(receipt.copy(fields=fields.with("proof" to text("not an array"))),payload))
    }

    private fun priorHistory(auth:AuthStore,owner:String="owner")=synchronized(db) {
        PreviousHistory.build(owner,auth.generation,db.previousReferenceVersion(owner),db.documents(owner,"sessions"),
            PreviousHistory.excluded(owner,db.pending(owner)))
    }
    private fun previousDraft()=draft().with("startedAt" to JsonPrimitive(java.time.Instant.parse("2026-12-27T08:00:00Z").toEpochMilli()))
    @Test fun previousFillUsesLatestDraftAndExactlyOneWriteWithoutChangingRestOrQueue()=runBlocking {
        val original=previousDraft()
        val source=previousDocument(original);db.putDocument("owner","sessions",source,source.id);db.saveDraft("owner",original)
        val auth=previousAuth();val history=priorHistory(auth);val offer=history.offer(original,0)!!
        // Simulate a persisted measurement and typed value after reference
        // render, with the same capture and unchanged source epoch.
        val current=Capture.editSet(Capture.editSet(original,0,0,"weight","13,25"),0,0,"rest","01:59")
            .with("notes" to str("Concurrent note"),"bodyweight" to str("77"))
        db.saveDraft("owner",current);db.local("rest.active","synthetic-sentinel");db.local("backup.owner","retained")
        val before=db.changes.value;val generation=db.domainGeneration("owner");val version=db.previousReferenceVersion("owner")
        val caller=Thread.currentThread()
        val filled=withContext(Dispatchers.IO){assertNotSame(caller,Thread.currentThread());fillPreviousDraft(auth,db,history,offer)}
        val expected=Capture.editSet(current,0,0,"reps","8")
        assertEquals(expected,filled);assertEquals(expected,db.draft("owner"));assertEquals(before+1,db.changes.value)
        assertEquals("synthetic-sentinel",db.local("rest.active"));assertEquals("retained",db.local("backup.owner"))
        assertEquals(generation,db.domainGeneration("owner"));assertSame(version,db.previousReferenceVersion("owner"))
        assertEquals(listOf(source),db.documents("owner","sessions"));assertTrue(db.pending("owner").isEmpty())
        assertNull(fillPreviousDraft(auth,db,history,offer));assertEquals(before+1,db.changes.value)
        // A subsequent real manual edit is not reverted when an old result
        // returns, and the existing compare-and-submit fence rejects a stale
        // save payload (never queue an earlier draft).
        val edited=Capture.editSet(expected,0,0,"reps","9");db.saveDraft("owner",edited)
        assertTrue(runCatching{db.submit("owner","stale-save",obj("userId" to str("owner"),"fields" to fields("stale-save")),expected)}.isFailure)
        assertEquals(edited,db.draft("owner"));assertTrue(db.pending("owner").isEmpty())
    }
    @Test fun previousFillRejectsSourceChangesPendingDeleteCaptureAndAtoBtoAOwnerGeneration()=runBlocking {
        val original=previousDraft();val source=previousDocument(original)
        db.putDocument("owner","sessions",source,source.id);db.saveDraft("owner",original)
        val auth=previousAuth()
        suspend fun unchanged(history:PreviousHistory,offer:PreviousOffer){
            val before=db.changes.value;val intact=db.draft("owner")
            assertNull(fillPreviousDraft(auth,db,history,offer));assertEquals(before,db.changes.value);assertEquals(intact,db.draft("owner"))
        }
        val stale=priorHistory(auth);val staleOffer=stale.offer(original,0)!!
        db.putDocument("owner","sessions",source.copy(updateTime="2026-12-26T11:00:00Z"),source.id);unchanged(stale,staleOffer)
        db.putDocument("owner","sessions",source,source.id)
        val active=priorHistory(auth);val offer=active.offer(original,0)!!
        db.saveDraft("owner",original.with("captureId" to str("another")));unchanged(active,offer)
        db.saveDraft("owner",null);unchanged(active,offer);db.saveDraft("owner",original)
        db.enqueue("owner","pending-delete","session.delete",source.id,obj("userId" to str("owner")));unchanged(active,offer)
        assertNull(priorHistory(auth).offer(original,0))
        db.stateOperation("pending-delete","owner","conflict","synthetic");unchanged(active,offer)
        assertNull(priorHistory(auth).offer(original,0))
        db.stateOperation("pending-delete","owner","dismissed",null)
        val current=priorHistory(auth);val currentOffer=current.offer(original,0)!!
        val epoch=db.previousReferenceVersion("owner")
        auth.logout();auth.signIn("other@example.invalid","synthetic-password");unchanged(current,currentOffer)
        auth.logout();auth.signIn("owner@example.invalid","synthetic-password");unchanged(current,currentOffer)
        assertSame(epoch,db.previousReferenceVersion("owner"));assertEquals("owner",auth.account?.uid);assertTrue(auth.generation>currentOffer.generation)
    }
    @Test fun previousFillFailedDraftWriteRollsBackWithoutQueueMutation()=runBlocking {
        val original=previousDraft();val source=previousDocument(original)
        db.putDocument("owner","sessions",source,source.id);db.saveDraft("owner",original)
        val auth=previousAuth();val history=priorHistory(auth);val offer=history.offer(original,0)!!
        db.writableDatabase.execSQL("CREATE TRIGGER fail_previous BEFORE INSERT ON drafts BEGIN SELECT RAISE(IGNORE); END")
        val before=db.changes.value
        assertTrue(runCatching{fillPreviousDraft(auth,db,history,offer)}.isFailure)
        assertEquals(before,db.changes.value);assertEquals(original,db.draft("owner"));assertTrue(db.pending("owner").isEmpty())
    }
    @Test fun previousFillMasksUserClearAndReplacementDatabaseInstance()=runBlocking {
        val original=Capture.editSet(previousDraft(),0,0,"weight","18")
        val source=previousDocument(original);db.putDocument("owner","sessions",source,source.id);db.saveDraft("owner",original)
        val auth=previousAuth();val history=priorHistory(auth);val offer=history.offer(original,0)!!
        val cleared=Capture.editSet(original,0,0,"weight","");db.saveDraft("owner",cleared)
        // Same SQLite file and auth generation but a new DB instance: no
        // reference identity reuse after helper/process replacement.
        val other=GymDatabase(RuntimeEnvironment.getApplication())
        try{
            assertNotSame(history.version,other.previousReferenceVersion("owner"))
            assertNull(fillPreviousDraft(auth,other,history,offer));assertEquals(cleared,other.draft("owner"))
        }finally{other.close()}
        val saved=fillPreviousDraft(auth,db,history,offer)
        assertEquals(Capture.editSet(cleared,0,0,"reps","8"),saved)
        assertEquals(saved,db.draft("owner"));assertEquals(str(""),saved!!.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[0].jsonObject["weight"])
    }
    @Test fun previousOfferCannotSurviveClosingAndReopeningSameDatabaseHelper()=runBlocking {
        val original=previousDraft();val source=previousDocument(original)
        db.putDocument("owner","sessions",source,source.id);db.saveDraft("owner",original)
        val auth=previousAuth();val old=priorHistory(auth);val offer=old.offer(original,0)!!
        val before=db.changes.value
        db.close()
        // The attempted action itself reopens the same helper; no old
        // identity may write even though the stored owner/draft survived.
        assertNull(fillPreviousDraft(auth,db,old,offer))
        assertEquals(before,db.changes.value);assertEquals(original,db.draft("owner"))
        val fresh=priorHistory(auth);assertNotSame(old.version,fresh.version)
        assertNotNull(fillPreviousDraft(auth,db,fresh,fresh.offer(original,0)!!))
    }
    @Test fun previousReferenceVersionCoversEverySessionMutationAndNoUnrelatedOwnerOrDraft() {
        val owner="owner";val source=previousDocument(previousDraft())
        val payload=obj("userId" to str(owner))
        fun changed(block:()->Unit){val before=db.previousReferenceVersion(owner);block();assertNotSame(before,db.previousReferenceVersion(owner))}
        fun unchanged(block:()->Unit){val before=db.previousReferenceVersion(owner);block();assertSame(before,db.previousReferenceVersion(owner))}
        changed{db.replace(owner,"sessions",listOf(source),true)}
        changed{db.putDocument(owner,"sessions",source.copy(updateTime="2026-12-26T09:00:00Z"),source.id)}
        changed{db.putDocument(owner,"sessions",null,source.id)}
        changed{db.putDocument(owner,"sessions",source,source.id)}
        unchanged{db.saveDraft(owner,previousDraft());db.local("rest.active","synthetic");db.setting(owner,"rest.duration","60",true)}
        unchanged{db.replace(owner,"routines",emptyList(),true);db.putDocument(owner,"preferences",null,"pref");db.invalidateBackup(owner)}
        val otherEpoch=db.previousReferenceVersion("other")
        unchanged{db.replace("other","sessions",emptyList(),true)}
        assertNotSame(otherEpoch,db.previousReferenceVersion("other"))
        unchanged{db.enqueue(owner,"routine-op","routine.save","routine",payload)}
        unchanged{db.stateOperation("routine-op",owner,"blocked","synthetic");db.stateOperation("routine-op",owner,"conflict","synthetic");db.stateOperation("routine-op",owner,"dismissed",null)}
        changed{db.enqueue(owner,"delete","session.delete",source.id,payload)}
        for(status in listOf("blocked","pending","dependency","conflict","dismissed"))changed{db.stateOperation("delete",owner,status,null)}
        changed{db.enqueueBatch(owner,listOf(PendingOperation(1,owner,"batch-session","session.edit",source.id,payload,"pending",null),
            PendingOperation(2,owner,"batch-routine","routine.save","routine",payload,"pending",null)))}
        unchanged{db.enqueueBatch(owner,listOf(PendingOperation(3,owner,"routine-only","routine.save","routine",payload,"pending",null)))}
        changed{db.submit(owner,"quick-create",payload,null)}
        val sessionOp=db.pending(owner).single{it.id=="batch-session"}
        changed{db.acknowledge(sessionOp,source,"sessions")}
        val quick=db.pending(owner).single{it.id=="quick-create"}
        changed{db.acknowledge(quick,null)} // session.* alone invalidates.
        val routine=db.pending(owner).single{it.id=="batch-routine"}
        unchanged{db.acknowledge(routine,null,"routines")}
        // All documents updates are fenced even in an unusual explicit kind.
        db.enqueue(owner,"other-kind","routine.save",source.id,payload)
        changed{db.acknowledge(db.pending(owner).single{it.id=="other-kind"},source,"sessions")}
    }
    @Test fun previousReferenceEpochNeverReusedAfterNestedRollbackButFailedTopLevelWriteLeavesDataIntact()=runBlocking {
        val original=previousDraft();val source=previousDocument(original)
        db.replace("owner","sessions",listOf(source),true);db.saveDraft("owner",original)
        val auth=previousAuth();val history=priorHistory(auth);val offer=history.offer(original,0)!!
        val first=db.previousReferenceVersion("owner")
        assertTrue(runCatching{db.atomic{
            db.putDocument("owner","sessions",source.copy(updateTime="2026-12-26T11:00:00Z"),source.id)
            error("Rollback outer transaction")
        }}.isFailure)
        val after=db.previousReferenceVersion("owner")
        assertNotSame(first,after);assertEquals(listOf(source),db.documents("owner","sessions"))
        assertNull(fillPreviousDraft(auth,db,history,offer))
        db.writableDatabase.execSQL("CREATE TRIGGER fail_source BEFORE INSERT ON documents BEGIN SELECT RAISE(ABORT,'synthetic'); END")
        assertTrue(runCatching{db.replace("owner","sessions",listOf(source),true)}.isFailure)
        assertSame(after,db.previousReferenceVersion("owner"));assertEquals(listOf(source),db.documents("owner","sessions"))
    }
    @Test fun cancelledPreviousFillWaitingForLocalDatabaseCannotWrite()=runBlocking {
        val original=previousDraft();val source=previousDocument(original)
        db.putDocument("owner","sessions",source,source.id);db.saveDraft("owner",original)
        val auth=previousAuth();val history=priorHistory(auth);val offer=history.offer(original,0)!!
        val before=db.changes.value
        val locked=CountDownLatch(1);val release=CountDownLatch(1);val entered=CountDownLatch(1)
        val blocker=launch(Dispatchers.IO){synchronized(db){locked.countDown();check(release.await(5,TimeUnit.SECONDS))}}
        check(locked.await(5,TimeUnit.SECONDS))
        try {
            val worker=async(Dispatchers.IO){entered.countDown();fillPreviousDraft(auth,db,history,offer)}
            check(entered.await(5,TimeUnit.SECONDS));worker.cancel();release.countDown();worker.join()
            assertTrue(worker.isCancelled)
        }finally{release.countDown();blocker.join()}
        assertEquals(before,db.changes.value);assertEquals(original,db.draft("owner"));assertTrue(db.pending("owner").isEmpty())
    }
    private fun previousDocument(draft:JsonObject):WireDocument {
        val id="previous-session"
        val old=Capture.editSet(Capture.editSet(draft.with("captureId" to str(id)),0,0,"weight","12.5"),0,0,"reps","8")
        return WireDocument("projects/test/databases/(default)/documents/users/owner/sesiones_entrenamiento/$id",
            Capture.session(old,java.time.Instant.parse("2026-12-26T08:00:00Z")),"2026-12-26T08:00:01Z")
    }
    private fun previousAuth():AuthStore {
        val vault=object:CredentialVault{
            var value:Account?=Account("owner","owner@example.invalid","test","refresh",Long.MAX_VALUE)
            override fun read()=value
            override fun write(value:Account){this.value=value}
            override fun clear(){value=null}
        }
        val transport=object:AuthTransport{
            override fun json(url:String,body:JsonObject):JsonObject {
                val email=body.getValue("email").jsonPrimitive.content
                return obj("localId" to str(email.substringBefore('@')),"email" to str(email),"idToken" to str("test"),"refreshToken" to str("refresh"),"expiresIn" to str("3600"))
            }
            override fun refresh(url:String,token:String):JsonObject=error("No network in local previous-session test")
        }
        return AuthStore(vault,transport)
    }
}
