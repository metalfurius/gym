package es.codeoverdose.gym.data

import android.app.Application
import es.codeoverdose.gym.domain.*
import kotlinx.coroutines.runBlocking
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
        assertTrue(runCatching{db.submit("owner",id,obj("userId" to str("owner"),"fields" to fields(id)),d)}.isFailure)
        assertTrue(db.pending("owner").isEmpty());assertEquals(d,db.draft("owner"));assertEquals("retained",db.local("backup.owner"))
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
        assertTrue(runCatching{db.acknowledge(pending,previous.copy(fields=fields(id)),"sessions")}.isFailure)
        assertEquals(pending,db.pending("owner").single());assertEquals(previous,db.documents("owner","sessions").single());assertNull(db.outcome("owner",id))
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
}
