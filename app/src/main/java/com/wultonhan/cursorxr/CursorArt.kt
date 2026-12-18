package com.wultonhan.cursorxr

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Vector4

internal class CursorArt(
    val root:Entity, private val pivot:Entity, private val tint:Material,
    private val rim:UnlitMaterial, private val streak:EdgeSweep, private var glint:Entity?,
    private val wave:Entity, private val fade:UnlitMaterial
) {
    private var lastTint = -1
    private var lastMode:CursorMode? = null
    fun render(motion:CursorMotion,scale:Float=1f,pat:Float=1f) {
        val responding=pat<1f
        val flash=if(responding) kotlin.math.sin((pat*.5f+.5f)*kotlin.math.PI.toFloat()) else 0f
        val rgb=if(responding) blend(motion.tint,blend(0xa1fff5,0xe4abff,(pat*2.6f).coerceAtMost(1f)),flash)
            else motion.tint
        if (rgb != lastTint) {
            if(tint is ShaderGraphMaterial) {
                val r=linear(rgb shr 16)
                val g=linear((rgb shr 8) and 255)
                val b=linear(rgb and 255)
                val strength=((maxOf(r,g,b)-minOf(r,g,b)-.14f)*1.5f+.06f).coerceIn(.06f,1f)
                tint.setParameter("accent",Vector4(r,g,b,strength))
            } else (tint as UnlitMaterial).setBaseColor(color(rgb,alpha=.72f))
            lastTint = motion.tint
        }
        val bounce=if(responding) 1f-.165f*kotlin.math.cos(pat*16f)*kotlin.math.exp(-pat*6f) else 1f
        pivot.scale(motion.size*scale*bounce)
        if (lastMode != motion.mode) {
            val silver = when(motion.mode) {
                CursorMode.LISTEN -> 0xffffff
                CursorMode.THINK -> 0xb8a2ff
                CursorMode.ACT -> 0xffefbc
                CursorMode.MUTED -> 0xc7ccda
                CursorMode.ALERT -> 0xffb49a
            }
            rim.setBaseColor(color(silver,alpha=if(tint is ShaderGraphMaterial).56f else .78f))
            glint?.enabled = motion.mode == CursorMode.THINK
            lastMode = motion.mode
        }
        if (motion.mode == CursorMode.THINK) {
            if (glint != null && !runCatching { streak.draw(motion.sweep) }.getOrDefault(false)) {
                glint?.enabled=false
                glint=null
            }
            if (glint == null) {
                val t=.5f+.5f*kotlin.math.sin(motion.sweep * 6.283185f)
                rim.setBaseColor(color(blend(0x825fff,0xffffff,t)))
            }
        }
        val act = responding || motion.mode == CursorMode.ACT && motion.wave < 1f
        if (wave.selfEnabled != act) wave.enabled = act
        if (act) {
            val t=if(responding)pat else motion.wave
            wave.scale(DART_WIDTH * (1f+(if(responding).64f else .44f)*t*(2-t)))
            fade.setBaseColor(color(if(responding)0xa2fff9 else 0xffd78d,alpha=(1-t)*(1-t)))
        }
    }
}
