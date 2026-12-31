package es.codeoverdose.gym

import androidx.compose.runtime.mutableStateOf
import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.JsonObject

data class RoutineExerciseForm(val raw:JsonObject=obj(),val name:String="",val type:String="strength",val sets:String="3",val reps:String="",val duration:String="",val notes:String="",val mode:String="two_hand",val load:String="external")

/** ViewModel-owned forms survive Activity recreation without putting entire
 * Firestore documents into Android's size-limited saved-instance Bundle. */
class EditorState {
    var owner:String?=null
    val screen=mutableStateOf("home")
    val selection=mutableStateOf<WireDocument?>(null)
    val sessionVisible=mutableStateOf(false)
    val quickVisible=mutableStateOf(false)
    val changes=mutableStateOf<Map<String,JsonObject>>(emptyMap())
    val routineName=mutableStateOf("")
    val routineRows=mutableStateOf(listOf(RoutineExerciseForm()))
    private var routineOpened:Pair<String,List<RoutineExerciseForm>> = "" to listOf(RoutineExerciseForm())
    /** True only when leaving now would lose something the user changed. */
    fun routineChanged()=(routineName.value to routineRows.value)!=routineOpened
    fun clear(){screen.value="home";selection.value=null;sessionVisible.value=false;quickVisible.value=false;changes.value=emptyMap();routineName.value="";routineRows.value=listOf(RoutineExerciseForm());routineOpened=routineName.value to routineRows.value}
    fun routine(document:WireDocument?) {
        selection.value=document;sessionVisible.value=false
        routineName.value=document?.fields?.string("name").orEmpty()
        routineRows.value=document?.fields?.get("exercises").values().map { value ->
            val f=value.fields();RoutineExerciseForm(f,f.string("name"),f.string("type","strength"),f.string("sets","3"),f.string("reps"),f.string("duration"),f.string("notes"),f.string("executionMode","two_hand"),f.string("loadType","external"))
        }.ifEmpty{listOf(RoutineExerciseForm())}
        routineOpened=routineName.value to routineRows.value
    }
    fun session(document:WireDocument){selection.value=document;changes.value=emptyMap();sessionVisible.value=true}
}
