package com.mxlfall.pandora

import kotlin.math.abs

/** Keep the close gesture separate from image zoom and horizontal navigation. */
internal object PandoraImageGestures {
    fun canStartDismiss(dx: Float, dy: Float, threshold: Float, zoomed: Boolean): Boolean =
        !zoomed && dx.isFinite() && dy.isFinite() && dy < -threshold && -dy > abs(dx) * 1.5f

    fun shouldDismiss(dy: Float, threshold: Float, zoomed: Boolean): Boolean =
        !zoomed && dy.isFinite() && dy < -threshold

    fun dismissTranslation(dy: Float): Float = dy.coerceAtMost(0f)
}
