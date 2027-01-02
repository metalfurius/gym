package es.codeoverdose.gym.ui

/** Optional, ephemeral observation of the viewport correction. The ordinary
 * application does not implement this sink. Only fixed enums, numeric layout
 * facts and booleans cross this boundary, never account/capture/row IDs, text,
 * window objects, token, exception, clock or database content. */
interface RestAnchorTraceSink {
    fun beginRestAnchorTrace()
    fun recordRestAnchorTrace(event:RestAnchorTraceEvent)
    fun endRestAnchorTrace():RestAnchorTraceSnapshot
}
enum class RestAnchorTracePoint {
    CAPTURE,CAPTURE_SCOPE,CAPTURE_WINDOW,CAPTURE_FRAME,
    ADMIT,ADMIT_SCOPE,ADMIT_WINDOW,ADMIT_FRAME,ARM,ARM_SCOPE,
    EFFECT,EFFECT_SCOPE,EFFECT_WINDOW,PIN_HEIGHT,AFTER_FRAME,AFTER_FRAME_SCOPE,AFTER_FRAME_WINDOW,
    CORRECTION,SCROLL,SCROLL_SCOPE,SCROLL_WINDOW,SCROLL_FRAME,INVALIDATION
}
enum class RestAnchorTraceReason {
    OK,WRONG_OPERATION,OBSERVED_REST,EXISTING_REST,LIST_SCROLLING,
    AUTH_SCOPE,VM_OWNER,VM_GENERATION,VM_CAPTURE,SCREEN,
    NOT_RESUMED,VIEW_DETACHED,VIEW_HIDDEN,WINDOW_UNFOCUSED,WINDOW_EMPTY,
    FOCUS_OBSERVER_INVALID,TOKEN_MISSING,INSETS_MISSING,IME_VISIBLE,WINDOW_CHANGED,
    COORDINATES_MISSING,COORDINATES_DETACHED,COORDINATES_INVALID,VIEWPORT_SIZE_MISMATCH,
    BOUNDS_NOT_FULL,TARGET_TOO_SMALL,NO_CANDIDATE,TARGET_CHANGED,FRAME_CHANGED,
    ACTION_REJECTED,NEW_GENERATION_MISSING,ARMED,NO_ARM,ACTIVE_GENERATION_CHANGED,
    REST_ABSENT,REST_TARGET_CHANGED,REST_GENERATION_CHANGED,REST_PAUSED,
    REST_NOTIFIED,REST_ACCUMULATED,REST_EXPIRED,PIN_NOT_MEASURED,PIN_MEASURED,
    STALE_EFFECT_KEY,PIN_WAIT_STARTED,PIN_WAIT_TIMED_OUT,PIN_WAIT_CANCELLED,PIN_INVALIDATED,
    PIN_MEASUREMENT_CHANGED,ARM_REPLACED,CONSUMED_HINT,FRAME_RESUMED,FRAME_CANCELLED,SCROLL_CANCELLED,SCROLL_CONSUMED,
    LIFECYCLE_PAUSE,LIFECYCLE_STOP,LIFECYCLE_DESTROY,FOCUS_LOST,VIEW_ATTACHED,DISPOSED,
    INVALID_PIN_MARGIN,LIST_POSITION_CHANGED,INVALID_BEFORE,INVALID_AFTER,
    LIST_WIDTH_BOTTOM_CHANGED,PIN_DISPLACEMENT_CHANGED,ROW_WIDTH_CHANGED,
    ROW_OUTSIDE,ROW_DISPLACEMENT_CHANGED,ALREADY_VISIBLE,ROW_TOO_TALL,UNSAFE_CORRECTION
}
enum class RestAnchorTracePart { ROW,LIST }
data class RestAnchorTraceRect(val left:Float,val top:Float,val right:Float,val bottom:Float)
data class RestAnchorTraceFrame(val row:RestAnchorTraceRect,val list:RestAnchorTraceRect,val index:Int?,val offset:Int?)
data class RestAnchorTraceWindow(val x:Int,val y:Int,val width:Int,val height:Int,val orientation:Int,val density:Int,val fontScale:Float,
    val insetLeft:Int,val insetTop:Int,val insetRight:Int,val insetBottom:Int)
data class RestAnchorTraceEvent(
    val point:RestAnchorTracePoint,val reason:RestAnchorTraceReason,
    val part:RestAnchorTracePart?=null,val knownList:RestAnchorTraceRect?=null,
    val frame:RestAnchorTraceFrame?=null,val previousFrame:RestAnchorTraceFrame?=null,
    val window:RestAnchorTraceWindow?=null,val viewportWidth:Int?=null,val viewportHeight:Int?=null,
    val sameView:Boolean?=null,val sameToken:Boolean?=null,val sameEpoch:Boolean?=null,
    val accepted:Boolean?=null,val newGeneration:Boolean?=null,
    val pinHeight:Int?=null,val marginPx:Int?=null,val minimumTargetPx:Float?=null,
    val requestedPx:Float?=null,val consumedPx:Float?=null,
    val samePinGeneration:Boolean?=null,val sameEffectGeneration:Boolean?=null
)
data class RestAnchorTraceSnapshot(val events:List<RestAnchorTraceEvent>,val omitted:Int)
internal fun RestAnchorRect.traceRect()=RestAnchorTraceRect(left,top,right,bottom)
internal fun RestAnchorFrame.traceFrame()=RestAnchorTraceFrame(row.traceRect(),list.traceRect(),index,offset)
