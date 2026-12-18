package com.wultonhan.cursorxr

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class CursorFlightTest {
    private val flight=CursorFlight()
    private var goal=center
    private var lap=0
    private var hold=0
    private var viewer=stageOrigin
    private var cruising=true
    private fun frame(t:Long, point:Pt?=null, drag:Boolean=false, edit:Boolean=false,
                      enabled:Boolean=true,busy:Boolean=false) =
        flight.step(t,viewer,goal,point,drag,edit,enabled,busy,cruising,lap,hold,1f,0f)

    private fun nose(pose:FlightPose):Pt {
        val v=pose.attitude.rotate(Pt(-DART_OFFSET,DART_OFFSET,0f))
        return Pt(pose.center.x+v.x,pose.center.y+v.y,pose.center.z+v.z)
    }
    private fun gap(a:Attitude,b:Attitude):Float {
        val dot=abs(a.x*b.x+a.y*b.y+a.z*b.z+a.w*b.w)
        return 2f*acos(dot.coerceIn(0f,1f))
    }

    @Test fun highDepartureKeepsVisibleHeadroomAndDepthWhileBanking(){
        goal=Pt(-.33f,.405f,-1.32f)
        val rest=frame(0)
        lap++
        val samples=(20L..4280L step 10L).map{frame(it)}
        assertTrue(samples.maxOf{(it.center.y+.063f)/-it.center.z}<.57f)
        assertTrue(samples.maxOf{it.center.x}-samples.minOf{it.center.x}>.67f)
        assertTrue(samples.maxOf{it.center.z}-samples.minOf{it.center.z}>.16f)
        assertEquals(0f,ptDistance(rest.center,samples.last().center),.00001f)
    }
    @Test fun theFlightDoesNotChaseAHeadTurnOrRunOffTheSideOfTheView(){
        goal=Pt(-.305f,.329f,-1.35f)
        val first=LookPose(viewer,Pt(0f,0f,-1f),false)
        val turned=first.copy(direction=Pt(1f,0f,0f))
        fun fly(s:CursorFlight,t:Long,p:LookPose)=s.step(t,viewer,goal,null,false,false,true,false,
            false,if(t<10)0 else 1,0,1f,0f,p)
        val twin=CursorFlight()
        for(t in 0L..4200L step 10L) {
            val a=fly(flight,t,first)
            val b=fly(twin,t,if(t>10L)turned else first)
            assertEquals(a,b)
            assertTrue((abs(a.center.x)+.064f)/-a.center.z<.67f)
        }
    }

    @Test fun unattendedFlightBanksChangesDepthAndComesHome() {
        val rest=frame(0)
        assertEquals(0f,ptDistance(nose(rest),goal),.00001f)
        val samples=(0L..6250L step 10).map{frame(it)}
        assertTrue(samples.maxOf{it.center.x}-samples.minOf{it.center.x}>.39f)
        assertTrue(samples.maxOf{it.center.y}-samples.minOf{it.center.y}>.18f)
        assertTrue(samples.maxOf{it.center.z}-samples.minOf{it.center.z}>.16f)
        assertTrue(samples.minOf{it.attitude.rotate(Pt(0f,0f,1f)).z}<.75f)
        samples.zipWithNext().forEach { (a,b) ->
            assertTrue(ptDistance(a.center,b.center)<.008f)
            assertTrue("angular step = "+gap(a.attitude,b.attitude),gap(a.attitude,b.attitude)<.15f)
        }
        assertEquals(Course.PARK,flight.course)
        assertEquals(0f,ptDistance(rest.center,samples.last().center),.00001f)
    }

    @Test fun oneShotKeepsItsAnchorAndHonorsDisabledCruise() {
        cruising=false
        val start=frame(0)
        lap++
        frame(50)
        val left=frame(1300)
        assertTrue(left.center.x<start.center.x-.36f)
        assertTrue(left.center.z>start.center.z+.14f)
        viewer=Pt(.42f,.1f,.16f)
        val right=frame(3000)
        assertTrue(right.center.x>start.center.x+.32f)
        assertTrue(right.center.z<start.center.z-.05f)
        val end=frame(4210)
        assertEquals(Course.PARK,flight.course)
        assertEquals(0f,ptDistance(start.center,end.center),.00001f)
        assertEquals(end.center,frame(13000).center)
    }

    @Test fun trackingAndDraggingPreemptTheLoopWithoutLosingThePoint() {
        frame(0);frame(1300);frame(2000)
        val point=Pt(-.36f,.15f,-1.65f)
        for(t in 2010L..2410L step 10)frame(t,point)
        assertEquals(Course.POINT,flight.course)
        assertTrue(ptDistance(nose(frame(2420,point)),point)<.001f)
        goal=Pt(.45f,.25f,-1f)
        for(t in 2430L..3020L step 10)frame(t,drag=true,edit=true)
        assertEquals(Course.DRAG,flight.course)
        assertTrue(ptDistance(nose(frame(3030,drag=true)),goal)<.001f)
    }

    @Test fun aNewTaskCancelsCruiseAndSettlesAtItsOwnLocation() {
        frame(0);frame(1300);val previous=frame(2000)
        goal=Pt(.44f,.18f,-1.2f)
        val first=frame(2010,edit=true)
        assertEquals(previous.center,first.center)
        var old=first
        for(t in 2020L..3200L step 10) {
            val current=frame(t)
            assertTrue(ptDistance(current.center,old.center)<.028f)
            assertTrue("change at $t is "+gap(current.attitude,old.attitude),gap(current.attitude,old.attitude)<.35f)
            old=current
        }
        assertEquals(Course.PARK,flight.course)
        assertEquals(0f,ptDistance(goal,nose(old)),.001f)
    }

    @Test fun stopCanInterruptALapAndResumeDoesNotReplayIt() {
        frame(0);lap++;frame(50)
        val here=frame(1200)
        hold++;cruising=false
        assertEquals(here.center,frame(1210).center)
        assertEquals(here.center,frame(9600).center)
        flight.reset()
        frame(12100)
        assertEquals(Course.PARK,flight.course)
        cruising=true
        frame(15500,enabled=false)
        assertEquals(Course.PARK,flight.course)
        frame(18100,busy=true)
        assertEquals(Course.PARK,flight.course)
    }

    @Test fun tooCloseToTheHeadSkipsAutonomousPasses() {
        goal=Pt(.15f,0f,-.22f)
        val first=frame(0)
        assertEquals(first.center,frame(3000).center)
        assertEquals(Course.PARK,flight.course)
    }

    @Test fun noseTracksTheThreeDimensionalTangentInTheBends() {
        frame(0)
        lap++
        frame(50)
        val samples=(60L..4180L step 10).map{frame(it)}
        for(i in 64..350) {
            val a=samples[i-1].center
            val b=samples[i+1].center
            val unit=samples[i].attitude.rotate(Pt(-.70710678f,.70710678f,0f))
            val dot=(unit.x*(b.x-a.x)+unit.y*(b.y-a.y)+unit.z*(b.z-a.z))/ptDistance(a,b)
            assertTrue("tangent $dot at $i",dot>.995f)
        }
    }

    @Test fun interruptAtDifferentPointsOnTheCourseWithoutSnappingAround() {
        for(k in 0..11) {
            for(i in 0..7) {
                flight.reset()
                goal=center
                frame(0);frame(1300)
                val start=1300L+k*390
                var old=frame(start)
                val a=i*PI.toFloat()/4
                goal=Pt(.45f*cos(a),.45f*sin(a),-1.04f)
                for(ms in 0L..900L step 10) {
                    val next=frame(start+ms,edit=ms==0L)
                    val angle=gap(old.attitude,next.attitude)
                    assertTrue("interruption $k / $i / $ms has $angle rad step",angle<.105f)
                    old=next
                }
            }
        }
    }
}
