package com.wultonhan.cursorxr

import kotlin.math.sqrt

/** Same reference frame as hands, room triangles and scene objects, in metres. */
internal data class LookPose(val origin: Pt, val direction: Pt, val eyes: Boolean)

/** The frame stays fixed as the wearer sits, stands or walks. Reset only on recenter. */
internal class LookFrame(initialHeight: Float = 1.45f) {
    var height = initialHeight
        private set
    private var fixed = false

    fun pose(position: Pt, forward: Pt, eyes: Boolean): LookPose? {
        if (!position.x.isFinite() || !position.y.isFinite() || !position.z.isFinite() ||
            position == Pt(0f, 0f, 0f)) return null
        val (x, y, z) = forward
        val length = sqrt(x*x + y*y + z*z)
        if (length !in .9f..1.1f) return null
        if (!fixed && position.y in .6f..2.35f) {
            height = position.y
            fixed = true
        }
        return LookPose(position.copy(y = position.y - height), Pt(x/length, y/length, z/length), eyes)
    }
}

internal fun freshLook(
    now: Long, head: LookPose?, headMs: Long, eye: LookPose?, eyeMs: Long, authorized: Boolean
): LookPose? {
    if (authorized && eye?.eyes == true && now - eyeMs in 0L..120L) return eye
    return head?.takeIf { !it.eyes && now - headMs in 0L..120L }
}
