package es.codeoverdose.gym.data

import es.codeoverdose.gym.domain.PreviousHistory
import es.codeoverdose.gym.domain.PreviousOffer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject

/** Only mutation path for a previous-session offer. The immutable displayed
 * index is valid iff its opaque version still matches the current DB.
 * No whole-history read, sorting, parsing, cloud call or timer lock here.
 * Returns null without writing on stale/already-filled actions; cancellation
 * is propagated before any pending write. */
suspend fun fillPreviousDraft(auth:AuthStore,database:GymDatabase,history:PreviousHistory,
    displayed:PreviousOffer):JsonObject? {
    val context=currentCoroutineContext();context.ensureActive()
    val scope=runCatching{auth.scope()}.getOrNull() ?: return null
    if(scope.uid!=displayed.owner || scope.generation!=displayed.generation ||
        history.owner!=scope.uid || history.generation!=scope.generation || history.version!==displayed.version)return null
    return try {
        auth.withScope(scope) {
            context.ensureActive()
            database.atomic {
                context.ensureActive()
                if(database.previousReferenceVersion(scope.uid)!==displayed.version)return@atomic null
                val current=database.draft(scope.uid) ?: return@atomic null
                val next=history.fill(current,displayed)
                if(next==current)return@atomic null
                context.ensureActive()
                database.saveDraft(scope.uid,next)
                next
            }
        }
    }catch(_:OwnerChanged){null}
}
