package io.github.androidpad

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val LensRiseMillis = 120L
private const val LensReleaseMillis = 300L
private const val LensSwipeTrailMillis = 300L
private const val MaximumTrailSamples = 48

@Composable
internal fun rememberTouchLensGrid(): TouchLensGrid {
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    return remember(density, scope) { TouchLensGrid(density, scope) }
}

@Composable
internal fun TouchLensGridOverlay(grid: TouchLensGrid, modifier: Modifier) {
    Canvas(modifier = modifier) { grid.draw(this) }
}

internal class TouchLensGrid(
    density: Float,
    private val scope: CoroutineScope,
) {
    private data class TrailSample(val position: Offset, val time: Long)

    private class Lens(val origin: Offset, val startedAt: Long) {
        var position = origin
        var swiped = false
        var carriedDistance = 0f
        var releaseAt: Long? = null
        val trail = ArrayList<TrailSample>()
        val releaseDuration: Long
            get() = if (swiped) LensSwipeTrailMillis else LensReleaseMillis
    }

    private val active = mutableMapOf<Int, Lens>()
    private val released = ArrayList<Lens>()
    private val swipeThreshold = 6f * density
    private val sampleSpacing = 18f * density
    private val path = Path()
    private val revision = mutableLongStateOf(0L)
    private var animation: Job? = null

    private val reducedMotion: Boolean
        get() = scope.coroutineContext[MotionDurationScale]?.scaleFactor == 0f

    fun start(id: Int, position: Offset, time: Long) {
        active[id] = Lens(position, time)
        invalidate()
    }

    fun move(id: Int, position: Offset, time: Long) {
        val lens = active[id] ?: return
        if (lens.position == position) return
        moveLens(lens, position, time)
        invalidate()
    }

    fun end(id: Int, position: Offset, time: Long) {
        val lens = active.remove(id) ?: return
        moveLens(lens, position, time)
        lens.releaseAt = if (lens.swiped) time else maxOf(time, lens.startedAt + LensRiseMillis)
        if (!reducedMotion) released.add(lens)
        invalidate()
    }

    fun clear() {
        active.clear()
        released.clear()
        animation?.cancel()
        animation = null
        revision.longValue++
    }

    private fun moveLens(lens: Lens, position: Offset, time: Long) {
        if (!lens.swiped && (position - lens.origin).getDistance() >= swipeThreshold) {
            lens.swiped = true
            if (!reducedMotion) lens.trail.add(TrailSample(lens.origin, time))
        }
        val delta = position - lens.position
        val distance = delta.getDistance()
        if (lens.swiped && distance > 0f && !reducedMotion) {
            val total = lens.carriedDistance + distance
            val samples = (total / sampleSpacing).toInt()
            for (sample in maxOf(1, samples - MaximumTrailSamples + 1)..samples) {
                val fraction = (sample * sampleSpacing - lens.carriedDistance) / distance
                lens.trail.add(TrailSample(lens.position + delta * fraction, time))
            }
            lens.carriedDistance = total % sampleSpacing
            if (lens.trail.size > MaximumTrailSamples) {
                lens.trail.subList(0, lens.trail.size - MaximumTrailSamples).clear()
            }
        }
        lens.position = position
    }

    fun draw(scope: DrawScope) = with(scope) {
        revision.longValue
        val now = SystemClock.uptimeMillis()
        val still = reducedMotion
        val groups = ArrayList<List<LensGridSpot>>(active.size + released.size)
        val highlights = ArrayList<LensGridSpot>(active.size + released.size)
        for (lens in active.values + released) {
            val spots = ArrayList<LensGridSpot>(lens.trail.size + 1)
            if (!still) {
                for (sample in lens.trail) {
                    val strength = 0.72f * fade(now - sample.time, LensSwipeTrailMillis)
                    if (strength > 0f) spots.add(LensGridSpot(sample.position, strength))
                }
            }
            val releaseAt = lens.releaseAt
            val riseUntil = minOf(now, releaseAt ?: now)
            val rise = if (still) 1f else ((riseUntil - lens.startedAt).toFloat() / LensRiseMillis).coerceIn(0f, 1f)
            val remaining = if (releaseAt == null) 1f else fade(now - releaseAt, lens.releaseDuration)
            val strength = 0.95f * rise * (2f - rise) * remaining
            if (strength > 0f && (!still || releaseAt == null)) {
                val spot = LensGridSpot(lens.position, strength)
                spots.add(spot)
                highlights.add(spot)
            }
            if (spots.isNotEmpty()) groups.add(spots)
        }
        drawTouchGrid(groups, highlights, path)
    }

    private fun invalidate() {
        revision.longValue++
        if (reducedMotion || animation?.isActive == true) return
        animation = scope.launch {
            do {
                val now = withFrameNanos { SystemClock.uptimeMillis() }
                for (lens in active.values + released) {
                    lens.trail.removeAll { now - it.time >= LensSwipeTrailMillis }
                }
                released.removeAll { now - checkNotNull(it.releaseAt) >= it.releaseDuration && it.trail.isEmpty() }
                revision.longValue++
            } while (released.isNotEmpty() || active.values.any {
                it.trail.isNotEmpty() || now - it.startedAt < LensRiseMillis
            })
            animation = null
        }
    }

    private fun fade(age: Long, duration: Long): Float {
        val progress = (age.toFloat() / duration).coerceIn(0f, 1f)
        return 1f - progress * progress * (3f - 2f * progress)
    }
}
