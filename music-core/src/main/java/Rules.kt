package com.oraik.vinylz

import kotlin.math.max
import kotlin.math.min

data class Candidate(val pkg: String, val playing: Boolean, val paused: Boolean, val updated: Long)

object Rules {
    fun choose(list: List<Candidate>, preferred: String): Int? =
        list.indices.maxWithOrNull(compareBy(
            { list[it].playing }, { list[it].paused }, { list[it].pkg == preferred }, { list[it].updated }
        ))

    fun position(base: Long, stamp: Long, now: Long, speed: Float, playing: Boolean, duration: Long): Long {
        val elapsed = if (playing && stamp > 0) max(0L, now - stamp) else 0L
        val current = base + (elapsed * speed).toLong()
        return current.coerceIn(0L, if (duration > 0) duration else Long.MAX_VALUE)
    }

    fun scale(natural: Float, fill: Float, magnification: Float): Float =
        min(fill * 1.35f, natural * magnification.coerceIn(.75f,1.7f))

    fun validMask(foreground: Int, mid: Int, total: Int) =
        total > 0 && foreground.toFloat() / total in 0.025f..0.86f && mid < total * .35

    fun tap(dx: Float, dy: Float, slop: Int, millis: Long) =
        dx * dx + dy * dy <= slop * slop && millis in 0..450
}
