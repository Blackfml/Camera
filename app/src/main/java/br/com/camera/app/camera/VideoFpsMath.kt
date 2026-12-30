package br.com.camera.app.camera

import kotlin.math.abs

/** Pure FPS policy for the currently selected logical/physical camera. */
internal object VideoFpsMath {
    fun supportedFps(ranges: List<IntRange>): List<Int> {
        val out = mutableListOf<Int>()
        if (ranges.any { it.first <= 24 && it.last >= 24 }) out.add(24)
        if (ranges.any { it.first <= 30 && it.last >= 30 }) out.add(30)
        if (ranges.any { it.first == 60 && it.last == 60 }) out.add(60)
        if (out.isEmpty()) out.add(30)
        return out.sorted()
    }

    fun selectRange(ranges: List<IntRange>, fps: Int): IntRange? {
        if (fps >= 60) return ranges.firstOrNull { it.first == 60 && it.last == 60 }
        val containing = ranges.filter { it.first <= fps && it.last >= fps }
        if (containing.isNotEmpty()) {
            return containing.minWithOrNull(
                compareBy<IntRange> { if (it.first == fps && it.last == fps) 0 else 1 }
                    .thenBy { abs(it.last - fps) * 10 + (it.last - it.first) }
            )
        }
        return ranges.filter { it.last >= fps }.minByOrNull { it.last - fps }
    }
}
