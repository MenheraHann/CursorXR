package com.wultonhan.cursorxr

import kotlin.math.*

/** The frame is fixed in the room. It follows neither the gaze nor the edited mesh. */
internal data class Workshop(val point:Pt, val yaw:Float, val start:Aim, val side:Int) {
    companion object {
        fun place(look:LookPose?, selected:Item?):Workshop {
            val axes=ViewAxes.capture(look)
            val origin=look?.origin ?:stageOrigin
            val local=selected?.let {axes?.local(it.pos) ?: it.pos}
            val side=if(local!=null && local.x>.12f) -1 else 1
            fun position(x:Float,y:Float,z:Float):Pt {
                val p=axes?.offset(origin,x,z) ?: Pt(origin.x+x,origin.y,origin.z+z)
                return p.copy(y=origin.y+y)
            }
            val point=position(.384f*side,-.018f,-1.29f)
            val aim=Aim(position(-.367f*side,-.205f,-1.47f),input="studio",viewer=origin,view=axes)
            // Apply the tilt in local space to avoid wrapping through the room at +/- pi.
            val tilt=atan2(-.384f*side,1.29f)*.75f
            return Workshop(point,(axes?.yaw ?:0f)+tilt,aim,side)
        }
    }

    /** Lay out the first three at the same depth, clear of both the panel and each other.
     * Existing placements stay put. Allow more rows when the foreground is occupied. */
    fun creation(objects:List<Item>,kind:Kind,customWidth:Float?=null):Aim {
        val p=start.point
        val width=customWidth ?: when(kind){ Kind.ROCKET->.235f;Kind.WINDMILL->.32f;else->.29f }
        for(i in 0..6)for(column in listOf(0,-1,1)){
            val dz=-i*.46f
            val dx=side*(column*(if(column>0).329f else .346f)-.075f*i)
            val q=start.view?.offset(p,dx,dz) ?:p.copy(x=p.x+dx,z=p.z+dz)
            if(objects.none {
                hypot(q.x-it.pos.x,q.z-it.pos.z)<(width+it.size)*.53f &&
                    it.pos.y+height(it)>q.y && it.pos.y<q.y+.47f
            })return start.copy(point=q)
        }
        return start
    }

    val caption:Pt get() {
        val viewer=start.viewer
        return (start.view?.offset(viewer,0f,-1.24f) ?:viewer.copy(z=viewer.z-1.24f))
            .copy(y=viewer.y-.507f)
    }
}
