package es.codeoverdose.gym.ui

import es.codeoverdose.gym.timer.RestAction
import es.codeoverdose.gym.timer.RestOperation
import es.codeoverdose.gym.timer.RestState
import es.codeoverdose.gym.timer.RestTarget
import kotlin.math.abs
import kotlin.math.ceil

/** Unclipped actual layout bounds, not accessibility-clipped node bounds.
 * Kept primitive so an old layout can never move after an owner switch. */
internal data class RestAnchorRect(val left:Float,val top:Float,val right:Float,val bottom:Float) {
    val width get()=right-left
    val height get()=bottom-top
    fun valid()=listOf(left,top,right,bottom).all{it.isFinite()} && width>0 && height>0
    fun inside(other:RestAnchorRect)=valid() && other.valid() && left>=other.left && right<=other.right && top>=other.top && bottom<=other.bottom
}
internal data class RestAnchorFrame(val row:RestAnchorRect,val list:RestAnchorRect,val index:Int,val offset:Int)
/** A fresh actual size callback, tagged by its rendered rest generation.
 * Instance identity deliberately distinguishes a resize back to the same size. */
internal class RestAnchorPinMeasurement(val generation:String,val height:Int)
internal enum class RestAnchorPinReadiness { WAITING,READY,INVALIDATED }
internal fun restAnchorPinReadiness(expectedGeneration:String,samePending:Boolean,sameEpoch:Boolean,
    measured:RestAnchorPinMeasurement?):RestAnchorPinReadiness = when {
    !samePending || !sameEpoch->RestAnchorPinReadiness.INVALIDATED
    measured==null || measured.generation!=expectedGeneration || measured.height<=0->RestAnchorPinReadiness.WAITING
    else->RestAnchorPinReadiness.READY
}
internal fun sameRestAnchorPin(expected:RestAnchorPinMeasurement,published:RestAnchorPinMeasurement?)=
    expected===published && expected.height>0

internal fun sameRestAnchorTarget(target:RestTarget,rest:RestState?,owner:String?,ownerGeneration:Long?,capture:String?):Boolean =
    rest!=null && owner==target.owner && ownerGeneration==target.ownerGeneration && capture==target.capture &&
        rest.owner==target.owner && rest.capture==target.capture && rest.exercise==target.exercise && rest.set==target.set

/** Only a successful explicitly admitted first START can arm a correction.
 * A previously scheduled or restored generation is not an eligible event. */
internal fun acceptedRestAnchorGeneration(action:RestAction,accepted:Boolean,rest:RestState?,owner:String?,ownerGeneration:Long?,capture:String?):String? =
    rest?.let{value->value.generation.takeIf{it.isNotBlank() && value.running && !value.notified && value.accumulated==0L && accepted &&
        action.operation==RestOperation.START && action.observed==null && sameRestAnchorTarget(action.target,value,owner,ownerGeneration,capture)}}

/** Minimal positive physical-pixel compensation only when the newly inserted
 * pin is proven to be the reason the previously fully visible row now clips
 * below the same list. Never seek a row or scroll an already visible one. */
internal fun restAnchorScroll(before:RestAnchorFrame,after:RestAnchorFrame,pinHeight:Int,marginPx:Int,
    reject:((RestAnchorTraceReason)->Unit)?=null):Float? {
    fun none(reason:RestAnchorTraceReason):Float? { reject?.invoke(reason);return null }
    if(pinHeight<=0 || marginPx<=0)return none(RestAnchorTraceReason.INVALID_PIN_MARGIN)
    if(before.index!=after.index || before.offset!=after.offset)return none(RestAnchorTraceReason.LIST_POSITION_CHANGED)
    if(before.index<0 || before.offset<0 || !before.row.inside(before.list))return none(RestAnchorTraceReason.INVALID_BEFORE)
    if(!after.row.valid() || !after.list.valid())return none(RestAnchorTraceReason.INVALID_AFTER)
    fun close(a:Float,b:Float)=abs(a-b)<=1f
    val displacement=after.list.top-before.list.top
    if(!close(before.list.left,after.list.left) || !close(before.list.right,after.list.right) || !close(before.list.bottom,after.list.bottom))
        return none(RestAnchorTraceReason.LIST_WIDTH_BOTTOM_CHANGED)
    if(!close(displacement,pinHeight.toFloat()) || !close(before.list.height-after.list.height,pinHeight.toFloat()))
        return none(RestAnchorTraceReason.PIN_DISPLACEMENT_CHANGED)
    if(!close(before.row.left,after.row.left) || !close(before.row.right,after.row.right))
        return none(RestAnchorTraceReason.ROW_WIDTH_CHANGED)
    if(after.row.left<after.list.left || after.row.right>after.list.right || after.row.top<after.list.top)
        return none(RestAnchorTraceReason.ROW_OUTSIDE)
    val rowDisplacement=after.row.top-before.row.top
    if(!close(rowDisplacement,displacement))return none(RestAnchorTraceReason.ROW_DISPLACEMENT_CHANGED)
    if(after.row.bottom<=after.list.bottom)return none(RestAnchorTraceReason.ALREADY_VISIBLE)
    if(after.row.height>after.list.height-2*marginPx)return none(RestAnchorTraceReason.ROW_TOO_TALL)
    val requested=ceil(after.row.bottom-after.list.bottom+marginPx).toFloat()
    val growth=maxOf(0f,after.row.height-before.row.height)
    if(requested<=0f || requested>rowDisplacement+growth+marginPx+1f ||
        after.row.top-requested<after.list.top+marginPx-1f)return none(RestAnchorTraceReason.UNSAFE_CORRECTION)
    return requested
}
