package com.mxlfall.pandora

import kotlin.math.abs

/** Keep the close gesture separate from image zoom and horizontal navigation. */
internal object PandoraImageGestures {
    fun canStartDismiss(dx: Float, dy: Float, threshold: Float, zoomed: Boolean): Boolean =
        !zoomed && dx.isFinite() && dy.isFinite() &&
            threshold.isFinite() && threshold >= 0f &&
            dy < -threshold && -dy > abs(dx) * 1.5f

    fun shouldDismiss(dy: Float, threshold: Float, zoomed: Boolean): Boolean =
        !zoomed && dy.isFinite() && threshold.isFinite() &&
            threshold >= 0f && dy < -threshold

    fun dismissTranslation(dy: Float): Float =
        if (dy.isFinite()) dy.coerceAtMost(0f) else 0f
}
