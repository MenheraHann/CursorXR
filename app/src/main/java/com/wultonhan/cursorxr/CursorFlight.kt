package com.wultonhan.cursorxr

import kotlin.math.*

private const val DIAGONAL = .70710678f
private const val TURN = 6.2831853f
private val vertical = Pt(0f,1f,0f)
private val noseAxis = Pt(-DIAGONAL,DIAGONAL,0f)
private val wingAxis = Pt(DIAGONAL,DIAGONAL,0f)
private val forward = Pt(0f,0f,1f)

private operator fun Pt.plus(p:Pt)=Pt(x+p.x,y+p.y,z+p.z)
private operator fun Pt.minus(p:Pt)=Pt(x-p.x,y-p.y,z-p.z)
private operator fun Pt.times(k:Float)=Pt(x*k,y*k,z*k)
private fun Pt.dot(p:Pt)=x*p.x+y*p.y+z*p.z
private fun Pt.length()=sqrt(dot(this))
private fun ease(t:Float):Float {
    val u=t.coerceIn(0f,1f)
    return u*u*(3-2*u)
}

/** Rotations in the stage's right-handed coordinate system. The mesh's nose points upper left. */
internal data class Attitude(val x:Float,val y:Float,val z:Float,val w:Float) {
    operator fun times(q:Attitude)=Attitude(
        w*q.x+x*q.w+y*q.z-z*q.y, w*q.y+y*q.w+z*q.x-x*q.z,
        w*q.z+z*q.w+x*q.y-y*q.x, w*q.w-x*q.x-y*q.y-z*q.z
    )
    fun rotate(p:Pt):Pt {
        val a=this*Attitude(p.x,p.y,p.z,0f)*Attitude(-x,-y,-z,w)
        return Pt(a.x,a.y,a.z)
    }
    // Limit the angular velocity when a new goal reverses the tangent mid-turn.
    fun turnTo(b:Attitude,dt:Float):Attitude {
        val dot=x*b.x+y*b.y+z*b.z+w*b.w
        val limit=5.0f*dt // half-angle in quaternion space, 10 rad/s in the scene
        if(abs(dot)>=cos(limit))return b
        if(limit==0f)return this
        val angle=acos(abs(dot))
        val d=sin(angle)
        val a=sin(angle-limit)/d
        val u=sin(limit)/d * if(dot<0f) -1f else 1f
        return Attitude(a*x+u*b.x,a*y+u*b.y,a*z+u*b.z,a*w+u*b.w)
    }
    fun toward(b:Attitude,t:Float):Attitude {
        val a=1f-t
        val u=if(x*b.x+y*b.y+z*b.z+w*b.w<0f) -t else t
        val i=a*x+u*b.x; val j=a*y+u*b.y; val k=a*z+u*b.z; val l=a*w+u*b.w
        val d=sqrt(i*i+j*j+k*k+l*l)
        return Attitude(i/d,j/d,k/d,l/d)
    }
}
private fun rotation(axis:Pt,angle:Float):Attitude {
    val h=sin(angle*.5f)
    return Attitude(axis.x*h,axis.y*h,axis.z*h,cos(angle*.5f))
}

internal data class FlightPose(val center:Pt,val attitude:Attitude)

/** Capture the flight plane on takeoff. Head motion must not drag the orbit through the room. */
internal class FlightFrame(normal:Pt) {
    private val yaw=atan2(normal.x,normal.z)
    private val pitch=-atan2(normal.y,hypot(normal.x,normal.z))
    val facing=rotation(vertical,yaw)*rotation(Pt(1f,0f,0f),pitch)
    val right=facing.rotate(Pt(1f,0f,0f))
    val up=facing.rotate(vertical)
    val front=facing.rotate(forward)
    val parked=facing*rotation(noseAxis,.25f)
    fun offset(x:Float,y:Float,z:Float) = right*x+up*y+front*z
    fun heading(velocity:Pt,bank:Float):Attitude {
        val x=velocity.dot(right)
        val y=velocity.dot(up)
        val z=velocity.dot(front)
        val angle=atan2(y,x)-TURN*.375f
        val climb=atan2(z,hypot(x,y)).coerceIn(-.96f,.96f)
        return facing*rotation(forward,angle)*rotation(wingAxis,climb)*rotation(noseAxis,bank)
    }
}

internal enum class Course { PARK, APPROACH, POINT, DRAG, CRUISE, LAP }

/** All paths are in metres. Only this visual pose moves. Speech and placement keep their own aim. */
internal class CursorFlight {
    var course=Course.PARK
        private set
    private var frame=FlightFrame(forward)
    private var pose=FlightPose(Pt(0f,0f,-1.25f),frame.parked)
    private var from=pose
    private var dock=pose.center
    private var heldInAir=false
    private var lift=stageOrigin
    private var previous=-1L
    private var started=0L
    private var nextTour=0L
    private var duration=1f
    private var span=0f
    private var rise=1f
    private var inward=0f
    private var lap=0
    private var hold=0

    fun reset(){previous=-1L}

    private fun launch(now:Long,mode:Course) {
        from=pose
        started=now
        course=mode
    }

    private fun route(now:Long,goal:Pt,viewer:Pt) {
        dock=goal
        heldInAir=false
        frame=FlightFrame(viewer-goal)
        val delta=goal-pose.center
        val distance=delta.length()
        lift=frame.offset(-delta.y*.16f, min(.145f,distance*.38f),min(.072f,distance*.18f))
        duration=(290f+distance*500f).coerceAtMost(1100f)
        launch(now,Course.APPROACH)
    }

    private fun tour(now:Long,viewer:Pt,manual:Boolean,look:LookPose?) {
        frame=FlightFrame(viewer-pose.center)
        val range=(viewer-pose.center).length()
        span=min(if(manual) .405f else .205f, ((range-.48f)*.95f).coerceAtLeast(0f))
        if(span<.045f){nextTour=now+2000;return}
        // From a high object the top of a full lap can leave the forward view. Use the
        // takeoff envelope once, keeping the horizontal and depth excursion unchanged.
        val anchor=pose.center-viewer
        val clearance=.51f*hypot(anchor.x,anchor.z)-anchor.y-.09f
        rise=(clearance/(span*1.46f)).coerceIn(.23f,1f)
        // Bank inward from off-axis objects. Capture heading only at takeoff. Turning
        // to follow the arrow must not make the rest of the loop move with the head.
        val local=ViewAxes.capture(look)?.local(pose.center) ?:anchor
        val side=if(local.z<-.1f)local.x/-local.z else 0f
        inward=if(manual)-sign(side)*((abs(side)-.06f)*2.2f).coerceIn(0f,.46f) else 0f
        duration=if(manual) 4160f else 4750f
        dock=pose.center
        launch(now,if(manual) Course.LAP else Course.CRUISE)
    }

    // Integrate a trapezoidal speed profile. Each end starts/finishes at zero velocity.
    private fun lapPose(t:Float):FlightPose {
        val ramp=.16f
        val s=when {
            t<ramp -> t*t/(2*ramp)
            t>1-ramp -> 1-ramp-(1-t)*(1-t)/(2*ramp)
            else -> t-ramp*.5f
        }
        val a=TURN*s/(1-ramp)
        val c=cos(a); val h=sin(a)
        val offset=frame.offset(-h+inward*(1-c),rise*(.55f*(1-c)+.11f*sin(2*a)),.46f*h+.13f*(1-c)-.10f*sin(2*a))
        val tangent=frame.offset(-c+inward*h,rise*(.55f*h+.22f*cos(2*a)),.46f*c+.13f*h-.2f*cos(2*a))
        val bank=.56f+.31f*sin(a+.3f)
        val turn=frame.heading(tangent,bank)
        val orientation=from.attitude.toward(turn,ease(t/.13f)).toward(frame.parked,ease((t-.86f)/.14f))
        return FlightPose(dock+offset*span,orientation)
    }

    private fun approachPose(t:Float):FlightPose {
        val s=ease(t)
        val delta=dock-from.center
        val bow=4*s*(1-s)
        val center=from.center+delta*s+lift*bow
        val heading=frame.heading(delta+lift*(4-8*s),if(delta.dot(frame.right)>0f) -.65f else .65f)
        val turn=ease(delta.length()/.25f)*ease(t/.32f)*ease((1-t)/.39f)
        return FlightPose(center,from.attitude.toward(frame.parked,s).toward(heading,turn))
    }

    fun step(now:Long,viewer:Pt,target:Pt,point:Pt?,dragging:Boolean,edit:Boolean,
             enabled:Boolean,busy:Boolean,cruising:Boolean,lapRequest:Int,holdRequest:Int,
             size:Float,aimShift:Float,look:LookPose?=null):FlightPose {
        val initial=previous<0
        val dt=if(initial) 0f else (now-previous).coerceIn(0,100)*.001f
        previous=now
        val requested=!initial && lapRequest!=lap
        val stop=!initial && holdRequest!=hold
        lap=lapRequest
        hold=holdRequest
        val goal=point ?: target
        val local=FlightFrame(viewer-goal)
        val pad=DART_OFFSET*size+if(point==null) 0f else aimShift
        val parked=goal+local.offset(pad,-pad,0f)
        if(initial) {
            heldInAir=false
            pose=FlightPose(parked,local.parked)
            dock=parked
            launch(now,Course.PARK)
            nextTour=now+1250
        }
        if(!enabled || busy)nextTour=now+2000
        when {
            point!=null || dragging -> {
                val follow=if(point!=null) Course.POINT else Course.DRAG
                if(course!=follow)launch(now,follow)
                val gain=1f-exp(-dt*if(point!=null) 24f else 20f)
                pose=FlightPose(pose.center+(parked-pose.center)*gain,pose.attitude.turnTo(pose.attitude.toward(local.parked,gain),dt))
                return pose
            }
            stop -> {
                heldInAir=true
                dock=pose.center
                launch(now,Course.PARK)
            }
            edit || course==Course.POINT || course==Course.DRAG -> route(now,parked,viewer)
            requested && enabled -> {
                if(course!=Course.PARK)heldInAir=true
                tour(now,viewer,true,look)
            }
            course==Course.CRUISE && (busy || !enabled || !cruising) -> route(now,dock,viewer)
            course==Course.LAP && !enabled -> route(now,dock,viewer)
            course==Course.PARK && cruising && enabled && !busy && now>=nextTour -> tour(now,viewer,false,look)
        }
        val t=((now-started)/duration).coerceIn(0f,1f)
        val previousAttitude=pose.attitude
        pose=when(course) {
            Course.APPROACH -> approachPose(t)
            Course.CRUISE,Course.LAP -> lapPose(t)
            else -> {
                val parkedFrame=if(heldInAir) FlightFrame(viewer-dock) else local
                val k=1-exp(-dt*10f)
                FlightPose(dock,pose.attitude.toward(parkedFrame.parked,k))
            }
        }
        if(t>=1f && course!=Course.PARK) {
            pose=FlightPose(dock,if(heldInAir) frame.parked else local.parked)
            launch(now,Course.PARK)
            nextTour=now+2800
        }
        if(!initial)pose=pose.copy(attitude=previousAttitude.turnTo(pose.attitude,dt))
        return pose
    }
}
