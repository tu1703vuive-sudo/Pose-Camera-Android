package vn.posecamera.nativeapp

import kotlin.math.*
data class Joint(val x: Float, val y: Float, val confidence: Float = 1f)
object PoseMath {
    val edges = listOf(11 to 12, 11 to 13, 13 to 15, 12 to 14, 14 to 16, 11 to 23, 12 to 24, 23 to 24, 23 to 25, 25 to 27, 24 to 26, 26 to 28, 27 to 31, 28 to 32)
    private val mirrorPairs = listOf(1 to 4, 2 to 5, 3 to 6, 7 to 8, 9 to 10, 11 to 12, 13 to 14, 15 to 16, 17 to 18, 19 to 20, 21 to 22, 23 to 24, 25 to 26, 27 to 28, 29 to 30, 31 to 32)
    fun mirror(p: List<Joint>): List<Joint> { val r = p.map { it.copy(x = 1f - it.x) }.toMutableList(); if(r.size >= 33) mirrorPairs.forEach { (a,b) -> val tmp = r[a]; r[a] = r[b]; r[b] = tmp }; return r }
    fun good(p: Joint) = p.confidence >= .55f && p.x.isFinite() && p.y.isFinite()
    fun score(ref: List<Joint>, live: List<Joint>): Int? {
        if (ref.size < 33 || live.size < 33) return null
        if (listOf(11,12,23,24).any { !good(ref[it]) || !good(live[it]) }) return null
        var sum = 0.0; var count = 0; var arms = 0; var legs = 0
        for ((a,b) in edges) {
            if (!good(ref[a]) || !good(ref[b]) || !good(live[a]) || !good(live[b])) continue
            val rx = (ref[b].x-ref[a].x).toDouble(); val ry = (ref[b].y-ref[a].y).toDouble()
            val lx = (live[b].x-live[a].x).toDouble(); val ly = (live[b].y-live[a].y).toDouble()
            val norm = hypot(rx,ry)*hypot(lx,ly); if (norm < 1e-6) continue
            val angle = acos(((rx*lx+ry*ly)/norm).coerceIn(-1.0,1.0))
            sum += (1.0-angle/(PI/2)).coerceIn(0.0,1.0); count++
            if(a in 13..16 || b in 13..16) arms++
            if(a in 25..32 || b in 25..32) legs++
        }
        if(count < 8 || arms < 2 || legs < 2) return null
        return (100*sum/count).roundToInt().coerceIn(0,100)
    }
}
