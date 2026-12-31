package es.codeoverdose.gym.domain

import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the user last did in the exact same exercise variant. Read-only: it
 * comes from confirmed sessions and never changes a draft by itself. */
data class PreviousExercise(val sessionId:String,val instant:Instant?,val name:String?,val mode:String?,val load:String?,val fields:JsonObject) {
    fun matches(exercise:JsonObject)=name==exercise["name"].contentOrNull() && mode==exercise["mode"].contentOrNull() && load==exercise["load"].contentOrNull()

    /** "28 dic: 60 kg × 10, 8 · 55 kg × 8", or null without any set value. */
    fun summary(language:String,today:LocalDate=LocalDate.now(),zone:ZoneId=ZoneId.systemDefault()):String? {
        val groups=mutableListOf<Pair<String?,MutableList<String>>>()
        fields["sets"].values().map{it.fields()}.forEach { set ->
            val kilos=(set["peso"].scalar() ?: set["weight"].scalar())?.replace(',','.')?.toBigDecimalOrNull()?.takeIf{it.signum()!=0}
            val reps=(set["reps"].scalar() ?: set["repeticiones"].scalar())?.trim()?.takeIf{it.isNotEmpty()}
            if(kilos==null && reps==null)return@forEach
            val weight=kilos?.stripTrailingZeros()?.toPlainString()?.let{if(load=="bodyweight" && kilos.signum()>0)"+$it" else it}
                ?.let{if(language=="es")it.replace('.',',') else it}
            if(groups.lastOrNull()?.first!=weight || groups.isEmpty())groups.add(weight to mutableListOf())
            groups.last().second.add(reps ?: "—")
        }
        if(groups.isEmpty())return null
        val sets=groups.joinToString(" · "){(weight,reps)->if(weight==null)reps.joinToString(", ")+" reps" else "$weight kg × ${reps.joinToString(", ")}"}
        val day=instant?.atZone(zone)?.toLocalDate() ?: return sets
        val date=day.format(DateTimeFormatter.ofPattern(if(day.year==today.year)"d MMM" else "d MMM yyyy",Locale.forLanguageTag(language)))
        return "$date: $sets"
    }
}

/** Newest first, as the confirmed history is already ordered. */
fun previousExercise(confirmed:List<WireDocument>,exercise:JsonObject):PreviousExercise? {
    val name=exercise["name"].contentOrNull();val mode=exercise["mode"].contentOrNull();val load=exercise["load"].contentOrNull()
    return confirmed.firstNotNullOfOrNull { session -> session.fields["ejercicios"].values().map{it.fields()}.firstOrNull {
        it.string("nombreEjercicio")==name && it.string("modoEjecucion","two_hand")==mode && loadType(it)==load
    }?.let{PreviousExercise(session.id,sessionInstant(session),name,mode,load,it)} }
}
