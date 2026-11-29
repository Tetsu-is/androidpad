package io.github.androidpad

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.random.Random

private const val ParticleLifetimeNanos = 333_500_000L
private const val MaxRainbowParticles = 240
private const val NanosPerFrameAt60Hz = 1_000_000_000.0 / 60.0

@Composable
internal fun rememberRainbowTrail(): RainbowTrail {
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    return remember(density, scope) { RainbowTrail(density, scope) }
}

internal class RainbowTrail(
    private val density: Float,
    private val scope: CoroutineScope,
) {
    private data class Particle(
        val origin: Offset,
        val velocityX: Float,
        val velocityY: Float,
        val radius: Float,
        val hue: Float,
        val createdAtNanos: Long,
    )

    private data class TrailPointer(val position: Offset, val hue: Float)
    private val particles = ArrayList<Particle>()
    private val pointers = mutableMapOf<Int, TrailPointer>()
    private var frameRevision by mutableStateOf(0L)
    private var hue = 0f
    private var elapsedNanos = 0L
    private var previousFrameNanos: Long? = null
    private var animationJob: Job? = null

    fun emit(pointerId: Int, position: Offset) {
        if (pointers[pointerId]?.position == position) return

        hue = (hue + 2.5f) % 360f
        val jitter = 3f * density
        repeat(2) {
            particles += Particle(
                origin = position + Offset(
                    x = (Random.nextFloat() * 2f - 1f) * jitter,
                    y = (Random.nextFloat() * 2f - 1f) * jitter,
                ),
                velocityX = (Random.nextFloat() * 1.4f - 0.7f) * density,
                velocityY = (Random.nextFloat() * 1.4f - 0.7f - 0.3f) * density,
                radius = (4f + Random.nextFloat() * 6f) * density,
                hue = hue,
                createdAtNanos = elapsedNanos,
            )
        }
        if (particles.size > MaxRainbowParticles) {
            particles.subList(0, particles.size - MaxRainbowParticles).clear()
        }
        pointers[pointerId] = TrailPointer(position, hue)
        invalidate()
        startAnimationIfNeeded()
    }

    fun hidePointer(pointerId: Int) {
        if (pointers.remove(pointerId) != null) invalidate()
    }

    fun hideAllPointers() {
        if (pointers.isEmpty()) return
        pointers.clear()
        invalidate()
    }

    internal fun draw(scope: DrawScope) {
        frameRevision
        particles.forEach { particle ->
            val ageNanos = (elapsedNanos - particle.createdAtNanos).coerceAtLeast(0L)
            val life = (1f - ageNanos.toFloat() / ParticleLifetimeNanos).coerceIn(0f, 1f)
            val frames = (ageNanos / NanosPerFrameAt60Hz).toFloat()
            val gravity = 0.01f * density
            val position = Offset(
                x = particle.origin.x + particle.velocityX * frames,
                y = particle.origin.y + particle.velocityY * frames + 0.5f * gravity * frames * frames,
            )
            scope.drawCircle(
                color = Color.hsl(particle.hue, 0.95f, 0.65f, life),
                radius = particle.radius * life,
                center = position,
            )
        }
        pointers.values.forEach { pointer ->
            scope.drawCircle(
                color = Color.hsl(pointer.hue, 0.95f, 0.75f, 0.9f),
                radius = 5f * density,
                center = pointer.position,
            )
        }
    }

    private fun startAnimationIfNeeded() {
        if (animationJob?.isActive == true) return
        animationJob = scope.launch {
            while (particles.isNotEmpty()) {
                val frameNanos = withFrameNanos { it }
                val previous = previousFrameNanos
                if (previous != null && frameNanos >= previous) {
                    elapsedNanos += frameNanos - previous
                }
                previousFrameNanos = frameNanos
                particles.removeAll { elapsedNanos - it.createdAtNanos >= ParticleLifetimeNanos }
                invalidate()
            }
            animationJob = null
            previousFrameNanos = null
        }
    }

    private fun invalidate() {
        frameRevision += 1L
    }
}

@Composable
internal fun RainbowTrailOverlay(trail: RainbowTrail, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        trail.draw(this)
    }
}
