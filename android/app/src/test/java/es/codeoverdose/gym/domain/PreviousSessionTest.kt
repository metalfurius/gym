package es.codeoverdose.gym.domain

import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class PreviousSessionTest {
    private val started=Instant.parse("2026-12-27T08:00:00Z")
    private val older=started.minusSeconds(86400)
    private val version=PreviousHistoryVersion()
    private fun ex(name:String="Sentadilla búlgara",mode:String="one_hand",load:String="external",sets:List<JsonElement> = listOf(set()))=obj(
        "nombreEjercicio" to text(name),"tipoEjercicio" to text("strength"),"modoEjecucion" to text(mode),"tipoCarga" to text(load),
        "sets" to arrayValue(sets))
    private fun set(weight:JsonElement?=number(12.5),reps:JsonElement?=int(8),extra:JsonElement?=null)=mapValue(JsonObject(buildMap {
        weight?.let{put("peso",it)};reps?.let{put("reps",it)};extra?.let{put("pesoTotal",it)}
        put("tiempoDescanso",text("01:12"))
    }))
    private fun document(id:String="session",instant:Instant=older,owner:String="A",exercises:List<JsonObject> = listOf(ex()))=
        WireDocument("projects/test/databases/(default)/documents/users/$owner/sesiones_entrenamiento/$id",
            obj("userId" to text(owner),"fecha" to timestamp(instant),"ejercicios" to arrayValue(exercises.map(::mapValue))),"2026-12-26T09:00:00Z")
    private fun draft(name:String="Sentadilla búlgara",mode:String="one_hand",load:String="external",rows:Int=1,owner:String="A")=obj(
        "userId" to str(owner),"captureId" to str("capture"),"startedAt" to JsonPrimitive(started.toEpochMilli()),"submitted" to JsonPrimitive(false),
        "bodyweight" to str("79"),"notes" to str("Draft notes"),"routineId" to str("routine"),
        "exercises" to JsonArray(listOf(obj("name" to str(name),"type" to str("strength"),"mode" to str(mode),"load" to str(load),
            "notes" to str("Keep me"),"duration" to str(""),"sets" to JsonArray(List(rows){Capture.blankSet()})))))
    private fun row(draft:JsonObject,index:Int=0)=draft.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[index].jsonObject
    private fun history(vararg docs:WireDocument,generation:Long=1,excluded:Set<String> = emptySet(),owner:String="A")=
        PreviousHistory.build(owner,generation,version,docs.toList(),excluded)

    @Test fun normalizationKeepsDistinctAccentsPunctuationAndModeLoad() {
        val d=draft(name="  SENTADILLA\tBÚLGARA  ")
        val match=document("match")
        val wrongAccent=document("accent",older.plusSeconds(4),exercises=listOf(ex(name="Sentadilla bulgara")))
        val wrongPunctuation=document("punctuation",older.plusSeconds(5),exercises=listOf(ex(name="Sentadilla-búlgara")))
        val machine=document("machine",older.plusSeconds(6),exercises=listOf(ex(mode="machine")))
        val body=document("body",older.plusSeconds(7),exercises=listOf(ex(load="bodyweight")))
        val h=history(match,wrongAccent,wrongPunctuation,machine,body)
        assertEquals("match",h.offer(d,0)?.source?.document?.id)
        assertNull(h.offer(draft(mode="unknown"),0));assertNull(h.offer(draft(load="unrecognized"),0))
    }
    @Test fun legacyAliasesMatchOnlyWhenExplicitValuesAgreeAndAbsentDefaultsAreDocumented() {
        val raw=ex(mode="two_hand").without("nombreEjercicio","modoEjecucion","tipoCarga")
        val aliases=raw.with("name" to text("sentadilla búlgara"),"ejercicio" to text(" Sentadilla búlgara "), "execution_mode" to text("two_hand"),
            "modo" to text(" TWO_HAND "),"load_type" to text("external"))
        val d=draft(mode="two_hand")
        assertNotNull(history(document(exercises=listOf(aliases))).offer(d,0))
        assertNotNull(history(document(exercises=listOf(aliases.without("execution_mode","modo","load_type")))).offer(d,0))
        for(invalid in listOf(aliases.with("modo" to text("machine")),aliases.with("loadType" to text("other")),aliases.with("name" to text("Otra cosa")),aliases.with("tipoCarga" to int(2)))) {
            assertNull(history(document(exercises=listOf(invalid))).offer(d,0))
        }
    }
    @Test fun strictEarlierDateDeterministicTieAndOwner() {
        val d=draft()
        val a=document("a");val b=document("b")
        val future=document("future",started.plusMillis(1));val exact=document("exact",started)
        val capture=document("capture",older.plusSeconds(10))
        val wrongOwner=document("other",older.plusSeconds(8),owner="B")
        val wrongField=document("bad",older.plusSeconds(3)).let{it.copy(fields=it.fields.with("userId" to text("B")))}
        val invalidDate=document("bad-date").let{it.copy(fields=it.fields.with("fecha" to text("bad"),"fechaIso" to text(older.toString())))}
        assertEquals("a",history(b,future,wrongOwner,a,capture,exact,wrongField,invalidDate).offer(d,0)?.source?.document?.id)
        assertNull(history(a).offer(draft(owner="B"),0))
    }
    @Test fun ambiguousLatestExerciseCannotBorrowAnotherOccurrenceOrOlderSession() {
        val d=draft()
        val latest=document("latest",older.plusSeconds(20),exercises=listOf(ex(),ex(sets=listOf(set(number(25.0))))))
        assertNull(history(document("older"),latest).offer(d,0))
        val twoDraftExercises=d.with("exercises" to JsonArray(d.getValue("exercises").jsonArray+d.getValue("exercises").jsonArray))
        assertNull(history(document("older")).offer(twoDraftExercises,0))
    }
    @Test fun gapsPreserveOrdinalIndependentValidFieldsAndManualInput() {
        val d=Capture.editSet(Capture.editSet(draft(rows=4),0,0,"weight","13,25"),0,1,"rest","01:33")
        val sets=listOf(set(number(12.5),int(8)),set(null,int(0)),set(number(0.0),number(3.2)),set(number(900.0),null))
        val h=history(document(exercises=listOf(ex(sets=sets))))
        val o=h.offer(d,0)!!
        assertEquals(listOf(PreviousSet("12.5","8"),PreviousSet(null,"0"),PreviousSet("0",null),PreviousSet(null,null)),o.source.rows)
        val filled=h.fill(d,o)
        assertEquals(str("13,25"),row(filled)["weight"]);assertEquals(str("8"),row(filled)["reps"])
        assertEquals(str(""),row(filled,1)["weight"]);assertEquals(str("0"),row(filled,1)["reps"])
        assertEquals(str("01:33"),row(filled,1)["rest"]);assertEquals(str("0"),row(filled,2)["weight"])
        assertEquals(str(""),row(filled,2)["reps"]);assertEquals(row(d,3),row(filled,3))
        assertEquals(d.without("exercises"),filled.without("exercises"))
        assertSame(filled,h.fill(filled,o))
    }
    @Test fun signedBodyweightExtraNeverUsesTotalOrPreviousBodyweight() {
        val d=draft(load="bodyweight",rows=4)
        val sets=listOf(set(number(-15.4),int(8),number(64.0)),set(null,int(0),number(79.0)),set(number(0.0),int(1000),number(79.0)),set(number(-500.0),int(1)))
        val h=history(document(exercises=listOf(ex(load="bodyweight",sets=sets))))
        val filled=h.fill(d,h.offer(d,0)!!)
        assertEquals(str("-15.4"),row(filled)["weight"])
        assertEquals(str(""),row(filled,1)["weight"])
        assertEquals(str("0"),row(filled,2)["weight"])
        assertEquals(str("-500"),row(filled,3)["weight"])
        assertEquals(str("79"),filled["bodyweight"])
    }
    @Test fun malformedConflictingOrOutOfRangeFieldsNeverOverwriteOrSynthesize() {
        val d=draft(rows=5)
        val sets=listOf(set(number(-0.1),int(-1)),set(text("NaN"),int(1001)),set(text("1e2"),text("8.0")),
            mapValue(obj("peso" to number(10.0),"weight" to number(11.0),"reps" to int(8),"repeticiones" to int(9))),
            set(number(500.01),number(8.0)))
        val h=history(document(exercises=listOf(ex(sets=sets))))
        val result=h.fill(d,h.offer(d,0)!!)
        (0..3).forEach{assertEquals(row(d,it),row(result,it))}
        assertEquals(str(""),row(result,4)["weight"]);assertEquals(str("8"),row(result,4)["reps"])
        val manual=Capture.editSet(Capture.editSet(d,0,4,"weight"," "),0,4,"reps","0")
        assertSame(manual,h.fill(manual,h.offer(manual,0)!!))
    }
    @Test fun staleGenerationCaptureVariantCountSourceAndSubmittedAreNoOps() {
        val d=draft();val doc=document();val h=history(doc);val o=h.offer(d,0)!!
        val changedSource=doc.copy(updateTime="2026-12-26T11:00:00Z")
        assertSame(d,history(doc,generation=3).fill(d,o));assertSame(d,history(changedSource).fill(d,o))
        assertSame(d,history(doc,document("new",older.plusSeconds(1))).fill(d,o))
        assertSame(d,history(doc,excluded=setOf(doc.id)).fill(d,o))
        for(changed in listOf(d.with("captureId" to str("other")),d.with("submitted" to JsonPrimitive(true)),
            Capture.editExercise(d,0){it.with("mode" to str("machine"))},draft(rows=2))) {
            assertSame(changed,h.fill(changed,o))
        }
    }
    @Test fun pendingAndConflictAreExcludedWhileCacheReusesUnchangedSnapshot() {
        val cache=PreviousHistoryCache();val d=draft();val old=document("old");val newer=document("new",older.plusSeconds(9))
        fun pending(kind:String,status:String,owner:String="A")=PendingOperation(1,owner,"operation",kind,"new",obj(),status,null)
        val first=cache.index("A",1,version,listOf(old,newer),emptyList(),1)
        assertSame(first,cache.index("A",1,version,listOf(old,newer),listOf(pending("routine.save","pending")),2))
        assertSame(first,cache.index("A",1,version,listOf(old,newer),listOf(pending("session.delete","conflict","B")),3))
        for((i,op) in listOf(pending("session.delete","pending"),pending("session.edit","conflict"),pending("session.edit","blocked")).withIndex()) {
            assertEquals("old",cache.index("A",1,PreviousHistoryVersion(),listOf(old,newer),listOf(op),(4+i).toLong()).offer(d,0)?.source?.document?.id)
        }
        assertNotSame(first,cache.index("A",3,version,listOf(old,newer),emptyList(),8))
    }

    @Test fun previousExactTwoDecimalLoadsNotRoundedAndOverprecisionRejected() {
        val d=draft(load="bodyweight",rows=6)
        val sets=listOf(set(number(13.25),int(8)),set(number(-12.55),int(0)),set(number(-0.01),int(1)),
            set(obj("doubleValue" to JsonPrimitive("1.325e1")),int(2)),set(number(12.555),int(3)),set(text("500.00"),int(4)))
        val h=history(document(exercises=listOf(ex(load="bodyweight",sets=sets))))
        val values=h.offer(d,0)!!.source.rows!!
        assertEquals(listOf("13.25","-12.55","-0.01","13.25",null,"500"),values.map{it.weight})
        val filled=h.fill(d,h.offer(d,0)!!)
        assertEquals(str("13.25"),row(filled,0)["weight"]);assertEquals(str("-12.55"),row(filled,1)["weight"])
        assertEquals(str("-0.01"),row(filled,2)["weight"]);assertEquals(str(""),row(filled,4)["weight"]);assertEquals(str("3"),row(filled,4)["reps"])
        val external=history(document(exercises=listOf(ex(sets=listOf(set(number(12.55),int(8)))))))
        assertEquals("12.55",external.offer(draft(),0)?.source?.rows?.single()?.weight)
    }
    @Test fun typeAliasesRequireExplicitCompatibleStrength() {
        val legacy=ex().without("tipoEjercicio")
        assertNotNull(history(document(exercises=listOf(legacy.with("type" to text("strength"))))).offer(draft(),0))
        assertNotNull(history(document(exercises=listOf(legacy.with("tipo" to text(" Strength "),"type" to text("strength"))))).offer(draft(),0))
        for(bad in listOf(legacy,legacy.with("type" to text("unknown")),legacy.with("type" to text("strength"),"tipo" to text("cardio")))) {
            assertNull(history(document(exercises=listOf(bad))).offer(draft(),0))
        }
    }
    @Test fun lateClearIsNotAnAdmissibleTargetAndReplacedEpochNeverAcceptsOffer() {
        val original=Capture.editSet(draft(),0,0,"weight","18")
        val doc=document();val h=history(doc);val displayed=h.offer(original,0)!!
        // Clear a field that was nonempty at tap while the action is queued.
        val cleared=Capture.editSet(original,0,0,"weight","")
        val result=h.fill(cleared,displayed)
        assertEquals(str(""),row(result)["weight"]);assertEquals(str("8"),row(result)["reps"])
        val newEpoch=PreviousHistory.build("A",1,PreviousHistoryVersion(),listOf(doc),emptySet())
        assertSame(cleared,newEpoch.fill(cleared,displayed))
    }
    @Test fun outOfOrderCacheRequestAndLogoutCannotReplaceLatestSnapshot() {
        val cache=PreviousHistoryCache();val newer=PreviousHistoryVersion();val old=document("old");val fresh=document("fresh")
        val current=cache.index("A",1,newer,listOf(fresh),emptyList(),10)
        cache.index("A",1,version,listOf(old),emptyList(),9)
        assertSame(current,cache.index("A",1,newer,listOf(fresh),emptyList(),11))
        cache.clear(12)
        val late=cache.index("A",1,version,listOf(old),emptyList(),9)
        assertNotSame(late,cache.index("A",1,version,listOf(old),emptyList(),13))
        assertNotSame(current,cache.index("A",3,newer,listOf(fresh),emptyList(),14))
    }

    @Test fun sameEpochCacheHitNeverTraversesHistoryOrPendingInputs() {
        val cache=PreviousHistoryCache();val doc=document()
        val first=cache.index("A",1,version,listOf(doc),emptyList(),1)
        val unvisitedDocuments=object:AbstractList<WireDocument>(){
            override val size:Int get()=error("Must not traverse confirmed history on the same epoch")
            override fun get(index:Int):WireDocument=error("Must not read a confirmed record")
        }
        val unvisitedPending=object:AbstractList<PendingOperation>(){
            override val size:Int get()=error("Must not traverse outbox on the same epoch")
            override fun get(index:Int):PendingOperation=error("Must not read a pending operation")
        }
        assertSame(first,cache.index("A",1,version,unvisitedDocuments,unvisitedPending,2))
        val next=PreviousHistoryVersion()
        val rebuilt=cache.index("A",1,next,listOf(doc),emptyList(),3)
        assertNotSame(first,rebuilt);assertSame(next,rebuilt.offer(draft(),0)?.version)
    }
}
