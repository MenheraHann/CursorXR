package com.wultonhan.cursorxr

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class PatTest {
    private val center=Pt(0f,0f,-.56f)
    private val viewer=Pt(0f,0f,0f)
    private fun hand(x:Float,side:String="left",which:String="tip",y:Float=0f):HandSample {
        val p=center.copy(x=x,y=y)
        return HandSample(side,p.takeIf{which=="tip"},false,p.takeIf{which=="palm"},p.takeIf{which=="middle"})
    }
    private fun PatSensor.frame(t:Long,h:HandSample?,allow:Boolean=true,c:Pt=this@PatTest.center):Pat?{
        locate(c,t)
        return sample(t,listOfNotNull(h),allow)
    }
    @Test fun hitDoesNotRequireAnEndpointInsideOrEvenAVisibleIndexFinger() {
        for(joint in listOf("tip","palm","middle"))for(sign in listOf(1f,-1f)){
            val sensor=PatSensor()
            assertNull(sensor.frame(0L,hand(-.09f*sign,which=joint)))
            val event=sensor.frame(48L,hand(.09f*sign,which=joint))!!
            assertEquals(sign,event.direction.x,.0001f)
            assertTrue(event.strength in .4f..1.1f)
            assertTrue(event.physical)
            assertEquals(1,sensor.total)
        }
    }
    @Test fun jitterStaleFramesTeleportsAndStationaryCrossingsAreIgnored(){
        val s=PatSensor()
        assertNull(s.click(12,viewer))
        for(i in 0..10)assertNull(s.frame(i*34L,hand(if(i%2==0)-.059f else -.057f)))
        for(i in 0..4)assertNull(s.frame(500+i*34L,hand(-.08f),c=center.copy(x=-.011f*i)))
        s.reset()
        for((n,h) in listOf(0L to hand(-.09f),34L to hand(.045f,"right"),68L to null,102L to hand(-.09f),
            306L to hand(.08f),340L to hand(-.15f),374L to hand(.149f),408L to hand(Float.NaN),
            442L to hand(-.10f),476L to hand(.02f,y=.21f))){
            assertNull("time $n",s.frame(n,h))
        }
        s.reset()
        assertNull(s.frame(1L,hand(-.1f)))
        assertNull(s.frame(34L,hand(-.01f),false))
        assertNull(s.frame(67L,hand(.11f)))
        assertNull(s.frame(102L,hand(0f),c=center.copy(x=.09f)))
        assertNull(s.sample(500L,listOf(hand(.08f)),true))
        assertNull(s.click(501,viewer))
        s.locate(center.copy(x=Float.NaN),520)
        assertNull(s.center)
        assertEquals(0,s.total)
    }

    @Test fun cooldownReleaseAndPointerDeduplication(){
        val s=PatSensor()
        s.frame(0L,hand(-.105f))
        assertNotNull(s.frame(34L,hand(-.012f)))
        for(i in 2L..18L)assertNull(s.frame(i*34,hand(if(i%2==0L)-.09f else -.022f)))
        assertNull(s.click(615L,viewer))
        assertNull(s.frame(646L,hand(.169f)))
        assertNull(s.frame(680L,hand(.104f)))
        val b=s.frame(714L,hand(.01f))!!
        assertEquals(1,b.pitch)
        assertEquals(-1f,b.direction.x,.0001f)
        assertEquals(2,s.total)
        s.locate(center,1470L)
        val click=s.click(1471L,viewer)!!
        assertFalse(click.physical)
        assertEquals(2,click.pitch)
        assertNull(s.click(1500L,viewer))
        s.locate(center,1800L)
        assertEquals(0,s.click(1800L,viewer)!!.pitch)
        s.reset()
        assertNull(s.last)
        assertNull(s.click(1805,viewer))
    }

    @Test fun bankAndDeflectionMatchDirectionThenConvergeToTheFlightPath(){
        val start=FlightPose(center,Attitude(0f,0f,0f,1f))
        for(sign in listOf(1f,-1f)){
            val pat=Pat(1000L,Pt(sign,0f,0f),1.1f,1,true)
            assertEquals(start,pat.bounce(start,viewer,1000))
            val moved=pat.bounce(start,viewer,1100)
            assertTrue((moved.center.x-center.x)*sign>.04)
            assertTrue(moved.center.y>0 && moved.center.z<center.z)
            assertTrue(moved.attitude.z*sign<0)
            for(ms in 0L..1000L step 5L){
                val pose=pat.bounce(start,viewer,1000+ms)
                assertTrue(ptDistance(pose.center,start.center)<.17f)
                with(pose.attitude){assertEquals(1f,x*x+y*y+z*z+w*w,.0001f)}
            }
            assertEquals(start,pat.bounce(start,viewer,1810))
            assertEquals(start,pat.bounce(start,viewer,2000))
        }
    }
}
