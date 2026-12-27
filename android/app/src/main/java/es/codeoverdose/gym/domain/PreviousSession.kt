package es.codeoverdose.gym.domain

import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.*
import java.math.BigDecimal
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

/** A stricter key than chart aggregation: no accent or punctuation loss;
 * unknown or inconsistent aliases never guess. */
/** Opaque, in-process identity; never persisted or reused (including a
 * new DB instance). Identity equality prevents counter wrap/restart ABA. */
class PreviousHistoryVersion
data class PreviousSlots(val weight:Boolean,val reps:Boolean)
data class PreviousVariant(val name:String,val mode:String,val load:String)
data class PreviousSet(val weight:String?,val reps:String?) {
    val hasValue get()=weight!=null || reps!=null
}
data class PreviousSource(val document:WireDocument,val instant:Instant,val rows:List<PreviousSet>?)
data class PreviousOffer(val owner:String,val generation:Long,val version:PreviousHistoryVersion,val capture:String,val started:Instant,
    val exercise:Int,val variant:PreviousVariant,val setCount:Int,val source:PreviousSource,val blankSlots:List<PreviousSlots>) {
    fun canFill(row:JsonObject,index:Int):Boolean = source.rows?.getOrNull(index)?.let {
        val slots=blankSlots.getOrNull(index)
        (slots?.weight==true && row["weight"]==str("") && it.weight!=null) ||
            (slots?.reps==true && row["reps"]==str("") && it.reps!=null)
    } == true
}

/** Immutable, owner-scoped index of the locally confirmed snapshot. */
class PreviousHistory private constructor(val owner:String,val generation:Long,val version:PreviousHistoryVersion,
    private val byVariant:Map<PreviousVariant,List<PreviousSource>>) {
    fun offer(draft:JsonObject,index:Int):PreviousOffer? {
        if(draft["userId"]!=str(owner) || draft["submitted"]!=JsonPrimitive(false))return null
        val capture=plainString(draft["captureId"])?.takeIf{it.isNotBlank()} ?: return null
        val started=(draft["startedAt"] as? JsonPrimitive)?.takeUnless{it.isString}?.longOrNull?.takeIf{it>0}
            ?.let(Instant::ofEpochMilli) ?: return null
        val exercises=draft["exercises"] as? JsonArray ?: return null
        val ex=exercises.getOrNull(index) as? JsonObject ?: return null
        val variant=draftVariant(ex) ?: return null
        if(exercises.count{draftVariant(it.objectOrEmpty())==variant}!=1)return null
        val rows=ex["sets"] as? JsonArray ?: return null
        val source=byVariant[variant]?.firstOrNull{it.instant<started && it.document.id!=capture} ?: return null
        // Duplicated matching exercises in the latest eligible session are
        // ambiguous: never copy the first or silently fall back to older data.
        if(source.rows==null)return null
        val slots=rows.map{row->PreviousSlots(row.objectOrEmpty()["weight"]==str(""),row.objectOrEmpty()["reps"]==str(""))}
        return PreviousOffer(owner,generation,version,capture,started,index,variant,rows.size,source,slots)
    }
    /** Revalidate against current local draft/history; only strictly empty
     * strings may change even if another edit/rest measurement just arrived. */
    fun fill(draft:JsonObject,displayed:PreviousOffer):JsonObject {
        val latest=offer(draft,displayed.exercise) ?: return draft
        // A late edit may fill a previously blank field or clear a field
        // which was not blank at tap. Intersect the two sets of empty slots;
        // only the original intended targets are eligible.
        if(latest.copy(blankSlots=displayed.blankSlots)!=displayed || displayed.blankSlots.size!=latest.setCount)return draft
        return Capture.editExercise(draft,displayed.exercise) { exercise ->
            val original=exercise.getValue("sets").jsonArray
            val rows=original.mapIndexed { index,value ->
                val row=value as? JsonObject ?: return@mapIndexed value
                val prior=displayed.source.rows?.getOrNull(index) ?: return@mapIndexed value
                var next=row
                val intended=displayed.blankSlots[index]
                if(intended.weight && row["weight"]==str("") && prior.weight!=null)next=next.with("weight" to str(prior.weight))
                if(intended.reps && row["reps"]==str("") && prior.reps!=null)next=next.with("reps" to str(prior.reps))
                next
            }
            if(rows==original)exercise else exercise.with("sets" to JsonArray(rows))
        }.let{if(it==draft)draft else it}
    }

    companion object {
        private val modes=setOf("one_hand","two_hand","machine","pulley","other")
        private val loads=setOf("external","bodyweight")
        private val spaces=Regex("[\\s\\p{Z}]+")
        private val typeKeys=listOf("tipoEjercicio","type","tipo")
        private val nameKeys=listOf("nombreEjercicio","name","ejercicio")
        private val modeKeys=listOf("modoEjecucion","executionMode","execution_mode","modo")
        private val loadKeys=listOf("tipoCarga","loadType","load_type","tipo_carga")
        private fun norm(value:String)=value.replace(spaces," ").trim().lowercase(Locale.ROOT)
        private fun plainString(value:JsonElement?)=(value as? JsonPrimitive)?.takeIf{it.isString}?.content
        private fun wireString(value:JsonElement?)=plainString((value as? JsonObject)?.takeIf{it.keys==setOf("stringValue")}?.get("stringValue"))
        private fun present(fields:JsonObject,keys:List<String>)=keys.mapNotNull{fields[it]?.takeUnless{v->v==nil()}}
        private fun <T> alias(values:List<JsonElement>,parse:(JsonElement)->T?):T? {
            if(values.isEmpty())return null
            val parsed=values.map{parse(it) ?: return null}
            return parsed.distinct().singleOrNull()
        }
        private fun known(values:List<JsonElement>,allowed:Set<String>,legacyDefault:String?=null):String? =
            if(values.isEmpty())legacyDefault else alias(values){wireString(it)?.let(::norm)?.takeIf(allowed::contains)}
        private fun draftVariant(ex:JsonObject):PreviousVariant? {
            if(plainString(ex["type"])!="strength")return null
            val name=plainString(ex["name"])?.let(::norm)?.takeIf{it.isNotBlank()} ?: return null
            val mode=plainString(ex["mode"])?.let(::norm)?.takeIf(modes::contains) ?: return null
            val load=plainString(ex["load"])?.let(::norm)?.takeIf(loads::contains) ?: return null
            return PreviousVariant(name,mode,load)
        }
        private fun storedVariant(ex:JsonObject):PreviousVariant? {
            if(known(present(ex,typeKeys),setOf("strength"))!="strength")return null
            val name=alias(present(ex,nameKeys)){wireString(it)?.let(::norm)?.takeIf{n->n.isNotBlank()}} ?: return null
            // Explicit web defaults ONLY when every alias is absent/null.
            // A supplied unknown/contradictory alias never uses a default.
            val mode=known(present(ex,modeKeys),modes,"two_hand") ?: return null
            val load=known(present(ex,loadKeys),loads,"external") ?: return null
            return PreviousVariant(name,mode,load)
        }
        private fun storedNumber(value:JsonElement,reps:Boolean,signed:Boolean):BigDecimal? {
            val field=value as? JsonObject ?: return null
            val key=field.keys.singleOrNull() ?: return null
            val raw=(field[key] as? JsonPrimitive)?.takeUnless{it==JsonNull} ?: return null
            val source=raw.content
            when(key) {
                "stringValue" -> {
                    if(!raw.isString)return null
                    val format=if(reps)Regex("\\d+") else Regex((if(signed)"[+-]?" else "")+"(?:\\d+(?:[.,]\\d+)?|[.,]\\d+)")
                    if(!format.matches(source))return null
                }
                "integerValue" -> if(!raw.isString || !Regex("-?(?:0|[1-9]\\d*)").matches(source))return null
                "doubleValue" -> if(!Regex("-?(?:0|[1-9]\\d*)(?:\\.\\d+)?(?:[eE][+-]?\\d+)?").matches(source))return null
                else -> return null
            }
            val number=source.replace(',','.').toBigDecimalOrNull() ?: return null
            val min=if(signed && !reps)-500 else 0
            if(number<BigDecimal(min) || number>BigDecimal(if(reps)1000 else 500))return null
            if(number.signum()!=0 && number.toDouble()==0.0)return null
            val normalized=number.stripTrailingZeros()
            // Native capture accepts exact two decimal places (zero/whole
            // reps). Never round an actual historical load into a new value.
            if(normalized.scale()>(if(reps)0 else 2))return null
            return normalized
        }
        private fun previousSet(row:JsonElement,variant:PreviousVariant):PreviousSet {
            val fields=row.fields()
            val weight=alias(present(fields,listOf("peso","weight"))){storedNumber(it,false,variant.load=="bodyweight")}
                ?.toPlainString()
            val reps=alias(present(fields,listOf("reps","repeticiones"))){storedNumber(it,true,false)}?.toPlainString()
            return PreviousSet(weight,reps)
        }
        private fun date(document:WireDocument):Instant? {
            val raw=present(document.fields,listOf("fecha","fechaIso","date")).firstOrNull() as? JsonObject ?: return null
            val key=raw.keys.singleOrNull()?.takeIf{it=="timestampValue" || it=="stringValue"} ?: return null
            val value=plainString(raw[key]) ?: return null
            // Real calendar timestamp with offset; invalid leading alias
            // must not silently borrow another date.
            return runCatching{OffsetDateTime.parse(value).takeIf{it.year in 1..9999}?.toInstant()}.getOrNull()
        }
        private fun owned(document:WireDocument,owner:String):Boolean {
            val path=document.name.split('/')
            if(path.size!=9 || path[0]!="projects" || path[1].isBlank() || path[2]!="databases" || path[3].isBlank() ||
                path[4]!="documents" || path[5]!="users" || path[6]!=owner || path[7]!="sesiones_entrenamiento" || path[8].isBlank())return false
            return document.projectedOperationId==null && (document.fields["userId"]==null || wireString(document.fields["userId"])==owner)
        }
        fun build(owner:String,generation:Long,version:PreviousHistoryVersion,confirmed:List<WireDocument>,excluded:Set<String>):PreviousHistory {
            val index=mutableMapOf<PreviousVariant,MutableList<PreviousSource>>()
            confirmed.filter{it.id !in excluded && owned(it,owner)}.groupBy{it.id}.values.filter{it.size==1}.forEach { documents ->
                val document=documents.single()
                val instant=date(document) ?: return@forEach
                val matches=document.fields["ejercicios"].values().mapNotNull { value ->
                    val fields=value.fields(); storedVariant(fields)?.let{it to fields}
                }.groupBy({it.first},{it.second})
                matches.forEach { (variant,exercises) ->
                    val rows=exercises.singleOrNull()?.get("sets")?.values()?.map{previousSet(it,variant)}
                    index.getOrPut(variant){mutableListOf()}.add(PreviousSource(document,instant,rows))
                }
            }
            return PreviousHistory(owner,generation,version,index.mapValues{(_,sources)->
                sources.sortedWith(compareByDescending<PreviousSource>{it.instant}.thenBy{it.document.id})
            })
        }
        fun excluded(owner:String,pending:List<PendingOperation>)=pending.filter{it.owner==owner && it.kind.startsWith("session.") && it.status!="dismissed"}.map{it.entity}.toSet()
    }
}

/** Non-persistent, one owner/generation entry. Draft/keystroke/timer changes
 * reuse it; a changed confirmed snapshot or ineligible-ID set rebuilds it. */
class PreviousHistoryCache {
    private data class Key(val owner:String,val generation:Long,val version:PreviousHistoryVersion)
    private data class Cached(val request:Long=Long.MIN_VALUE,val desired:Key?=null,
        val entry:Pair<Key,PreviousHistory>?=null)
    private val published=AtomicReference(Cached())
    private val buildLock=Any()
    fun index(owner:String,generation:Long,version:PreviousHistoryVersion,confirmed:List<WireDocument>,
        pending:List<PendingOperation>,request:Long):PreviousHistory {
        // The DB monitor captured these inputs together with this opaque
        // identity. A cache hit never traverses the history or pending list.
        val key=Key(owner,generation,version)
        published.updateAndGet{if(request>=it.request)it.copy(request=request,desired=key) else it}
        return synchronized(buildLock) {
            published.get().entry?.takeIf{it.first==key}?.let{return@synchronized it.second}
            val built=PreviousHistory.build(owner,generation,version,confirmed,PreviousHistory.excluded(owner,pending))
            // Serialize builds on IO, but clear() never waits for a build
            // (logout runs on Main). A late build can publish only if its
            // exact snapshot is still the latest requested one.
            published.updateAndGet{if(it.desired==key)it.copy(entry=key to built) else it}
            built
        }
    }
    fun clear(request:Long){published.updateAndGet{Cached(maxOf(it.request,request))}}
}
