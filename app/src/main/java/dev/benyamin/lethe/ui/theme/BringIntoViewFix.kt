package dev.benyamin.lethe.ui.theme

import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import kotlin.math.abs

/**
 * Wraps the platform spec so distances below one pixel count as satisfied.
 *
 * The Leanback platform installs a pivot-based spec whose target can fall between
 * pixels; a focused field in a scrollable never stops animating as a result
 * (b/568935367, fixed upstream after Compose foundation 1.12). Returning zero for
 * sub-pixel distances ends the animation; phone behaviour is unchanged.
 */
@Composable
internal fun ProvideSubPixelSafeBringIntoView(content: @Composable () -> Unit) {
    val platformSpec = LocalBringIntoViewSpec.current
    val spec = remember(platformSpec) { SubPixelSafeBringIntoViewSpec(platformSpec) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

private class SubPixelSafeBringIntoViewSpec(
    private val delegate: BringIntoViewSpec,
) : BringIntoViewSpec {

    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float {
        val distance = delegate.calculateScrollDistance(offset, size, containerSize)
        return if (abs(distance) < 1f) 0f else distance
    }
}
