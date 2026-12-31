package es.codeoverdose.gym.domain

import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun load(set:JsonObject)=(set["peso"].scalar() ?: set["weight"].scalar())?.replace(',','.')?.toBigDecimalOrNull()
/** Both clients store a repetition count left blank as zero. */
private fun repetitions(set:JsonObject)=(set["reps"].scalar() ?: set["repeticiones"].scalar())?.trim()?.takeIf{it.isNotEmpty() && it.toLongOrNull()!=0L}
private fun hasValues(set:JsonObject)=repetitions(set)!=null || load(set)?.let{it.signum()!=0}==true

/** What the user last did in the exact same exercise variant. Read-only: it
 * comes from saved sessions and never changes a draft by itself. */
data class PreviousExercise(val sessionId:String,val instant:Instant?,val name:String?,val mode:String?,val load:String?,val fields:JsonObject) {
    fun matches(exercise:JsonObject)=name==exercise["name"].contentOrNull() && mode==exercise["mode"].contentOrNull() && load==exercise["load"].contentOrNull()

    /** "28 dic: 60 kg × 10, 8 · 55 kg × 8", or null without any set value. */
    fun summary(language:String,today:LocalDate=LocalDate.now(),zone:ZoneId=ZoneId.systemDefault()):String? {
        val groups=mutableListOf<Pair<String?,MutableList<String>>>()
        fields["sets"].values().map{it.fields()}.filter(::hasValues).forEach { set ->
            val kilos=load(set)?.takeIf{it.signum()!=0}
            val weight=kilos?.stripTrailingZeros()?.toPlainString()?.let{if(load=="bodyweight" && kilos.signum()>0)"+$it" else it}
                ?.let{if(language=="es")it.replace('.',',') else it}
            if(groups.isEmpty() || groups.last().first!=weight)groups.add(weight to mutableListOf())
            groups.last().second.add(repetitions(set) ?: "—")
        }
        if(groups.isEmpty())return null
        val sets=groups.joinToString(" · "){(weight,reps)->if(weight==null)reps.joinToString(", ")+" reps" else "$weight kg × ${reps.joinToString(", ")}"}
        val day=instant?.atZone(zone)?.toLocalDate() ?: return sets
        val date=day.format(DateTimeFormatter.ofPattern(if(day.year==today.year)"d MMM" else "d MMM yyyy",Locale.forLanguageTag(language)))
        return "$date: $sets"
    }
}

/** Sessions arrive newest first. One that only holds a note is skipped, as is
 * the open workout itself once saved ([capture]), and a routine that repeats a
 * variant looks at the same repetition of it. */
fun previousExercise(sessions:List<WireDocument>,exercises:List<JsonObject>,index:Int,capture:String?=null):PreviousExercise? {
    val exercise=exercises.getOrNull(index) ?: return null
    val name=exercise["name"].contentOrNull();val mode=exercise["mode"].contentOrNull();val load=exercise["load"].contentOrNull()
    val repeated=exercises.take(index).count{it["name"].contentOrNull()==name && it["mode"].contentOrNull()==mode && it["load"].contentOrNull()==load}
    return sessions.filterNot{it.id==capture}.firstNotNullOfOrNull { session -> session.fields["ejercicios"].values().map{it.fields()}.filter {
        it.string("nombreEjercicio")==name && it.string("modoEjecucion","two_hand")==mode && loadType(it)==load
    }.getOrNull(repeated)?.takeIf{fields->fields["sets"].values().any{hasValues(it.fields())}}
        ?.let{PreviousExercise(session.id,sessionInstant(session),name,mode,load,it)} }
}
