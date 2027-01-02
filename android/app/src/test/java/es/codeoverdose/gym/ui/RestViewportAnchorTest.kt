package es.codeoverdose.gym.ui

import es.codeoverdose.gym.timer.RestAction
import es.codeoverdose.gym.timer.RestFence
import es.codeoverdose.gym.timer.RestOperation
import es.codeoverdose.gym.timer.RestState
import es.codeoverdose.gym.timer.RestTarget
import org.junit.Assert.*
import org.junit.Test

class RestViewportAnchorTest {
    private val before=RestAnchorFrame(RestAnchorRect(34f,481f,286f,592f),RestAnchorRect(0f,80f,320f,616f),3,124)
    // Actual 320dp/150% displacement from the installed synthetic journey.
    // The underlying action's full height was 111; accessibility clipped its
    // post-start reported bottom at 640, hence use the actual unclipped 720.
    private val after=before.copy(row=RestAnchorRect(34f,609f,286f,720f),list=RestAnchorRect(0f,208f,320f,616f))
    @Test fun `compact previously visible row needs only minimal overflow plus margin`() {
        assertEquals(108f,restAnchorScroll(before,after,128,4)!!,0f)
        assertTrue(restAnchorScroll(before,after,128,4)!!<128f)
        val grew=after.copy(row=after.row.copy(bottom=725f))
        assertEquals(113f,restAnchorScroll(before,grew,128,4)!!,0f)
    }
    @Test fun `already visible interior row never moves when the pin appears`() {
        val interiorBefore=before.copy(row=RestAnchorRect(34f,201f,286f,312f))
        val interiorAfter=after.copy(row=RestAnchorRect(34f,329f,286f,440f))
        var reason:RestAnchorTraceReason?=null
        assertNull(restAnchorScroll(interiorBefore,interiorAfter,128,4){reason=it})
        assertEquals(RestAnchorTraceReason.ALREADY_VISIBLE,reason)
        val normal=RestAnchorFrame(RestAnchorRect(90f,900f,990f,1047f),RestAnchorRect(0f,100f,1080f,1856f),1,220)
        val normalAfter=normal.copy(row=normal.row.copy(top=1060f,bottom=1207f),list=normal.list.copy(top=260f))
        assertNull(restAnchorScroll(normal,normalAfter,160,11))
    }
    @Test fun `no correction for initially clipped or unrelated movement configuration or user scroll`() {
        assertNull(restAnchorScroll(before.copy(row=before.row.copy(bottom=640f)),after,128,4))
        var reason:RestAnchorTraceReason?=null
        assertNull(restAnchorScroll(before,after.copy(index=4),128,4){reason=it})
        assertEquals(RestAnchorTraceReason.LIST_POSITION_CHANGED,reason)
        assertNull(restAnchorScroll(before,after.copy(offset=125),128,4))
        assertNull(restAnchorScroll(before,after.copy(list=after.list.copy(right=319f-4)),128,4))
        assertNull(restAnchorScroll(before,after.copy(list=after.list.copy(bottom=590f)),128,4))
        assertNull(restAnchorScroll(before,after.copy(row=after.row.copy(top=620f,bottom=731f)),128,4))
        assertNull(restAnchorScroll(before,after.copy(row=after.row.copy(bottom=1100f)),128,4))
        assertNull(restAnchorScroll(before,after,0,4))
        assertNull(restAnchorScroll(before,after,100,4))
        assertNull(restAnchorScroll(before,after,128,0))
    }
    @Test fun `one request waits for its actual pin and rejects stale invalidated or replaced measurement`() {
        val generation="new"
        val old=RestAnchorPinMeasurement("old",128)
        val measured=RestAnchorPinMeasurement(generation,128)
        assertEquals(RestAnchorPinReadiness.WAITING,restAnchorPinReadiness(generation,true,true,null))
        assertEquals(RestAnchorPinReadiness.WAITING,restAnchorPinReadiness(generation,true,true,old))
        assertEquals(RestAnchorPinReadiness.WAITING,restAnchorPinReadiness(generation,true,true,RestAnchorPinMeasurement(generation,0)))
        assertEquals(RestAnchorPinReadiness.READY,restAnchorPinReadiness(generation,true,true,measured))
        assertEquals(RestAnchorPinReadiness.INVALIDATED,restAnchorPinReadiness(generation,false,true,measured))
        assertEquals(RestAnchorPinReadiness.INVALIDATED,restAnchorPinReadiness(generation,true,false,measured))
        assertTrue(sameRestAnchorPin(measured,measured))
        assertFalse(sameRestAnchorPin(measured,old))
        assertFalse(sameRestAnchorPin(measured,RestAnchorPinMeasurement(generation,128)))
        assertFalse(sameRestAnchorPin(measured,RestAnchorPinMeasurement(generation,129)))
        assertFalse(sameRestAnchorPin(measured,null))
    }
    @Test fun `only successful explicit first start arms the exact fresh scoped rest`() {
        val target=RestTarget("owner",4,"capture",0,1)
        val action=RestAction(target,null,RestOperation.START)
        val fresh=RestState("owner","capture",0,1,"fresh",12,1000,50000,0,true,false,9,true)
        fun generation(a:RestAction=action,ok:Boolean=true,r:RestState?=fresh,owner:String?="owner",epoch:Long?=4,capture:String?="capture")=
            acceptedRestAnchorGeneration(a,ok,r,owner,epoch,capture)
        assertEquals("fresh",generation())
        assertEquals("fresh",generation(a=action.copy(duration=12,firstDefault=true)))
        assertNull(generation(ok=false))
        assertNull(generation(r=null))
        assertNull(generation(r=fresh.copy(owner="other")))
        assertNull(generation(r=fresh.copy(capture="other")))
        assertNull(generation(r=fresh.copy(set=2)))
        assertNull(generation(r=fresh.copy(exercise=1)))
        assertNull(generation(owner="other"));assertNull(generation(epoch=5));assertNull(generation(capture="other"))
        assertNull(generation(r=fresh.copy(running=false)));assertNull(generation(r=fresh.copy(notified=true)));assertNull(generation(r=fresh.copy(accumulated=1)))
        assertNull(generation(a=action.copy(observed=RestFence("existing",true,false))))
        for(op in RestOperation.entries.filter{it!=RestOperation.START})assertNull(generation(a=action.copy(operation=op)))
    }
}
