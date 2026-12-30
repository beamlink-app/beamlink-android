package com.getbeamlink

data class ViewportPoint(val x: Float, val y: Float)

data class ViewportTransform(
    val viewportWidth: Float,
    val viewportHeight: Float,
    val remoteWidth: Float,
    val remoteHeight: Float,
    val baseWidth: Float,
    val baseHeight: Float,
    val renderedWidth: Float,
    val renderedHeight: Float,
    val zoom: Float,
    val panX: Float,
    val panY: Float,
)

data class ViewportPointerState(
    val transform: ViewportTransform,
    val pointer: ViewportPoint,
)

object ViewportMapper {
    private const val MIN_ZOOM = 0.5f
    private const val EDGE_MARGIN_RATIO = 0.18f

    fun transform(
        viewportWidth: Float,
        viewportHeight: Float,
        remoteWidth: Float,
        remoteHeight: Float,
        zoom: Float,
        panX: Float,
        panY: Float,
    ): ViewportTransform {
        val safeViewportWidth = viewportWidth.coerceAtLeast(1f)
        val safeViewportHeight = viewportHeight.coerceAtLeast(1f)
        val safeRemoteWidth = remoteWidth.coerceAtLeast(1f)
        val safeRemoteHeight = remoteHeight.coerceAtLeast(1f)
        // Unbounded on purpose: must match ControlScreen.baseSurfaceScale (also uncapped).
        // Capping here shrinks renderedWidth/Height below the drawn surface, so
        // viewportToNormalized over-scales and taps land bottom-right of the target.
        val baseScale = minOf(
            safeViewportWidth / safeRemoteWidth,
            safeViewportHeight / safeRemoteHeight,
        )
        val baseWidth = safeRemoteWidth * baseScale
        val baseHeight = safeRemoteHeight * baseScale
        val safeZoom = zoom.coerceAtLeast(MIN_ZOOM)
        val renderedWidth = baseWidth * safeZoom
        val renderedHeight = baseHeight * safeZoom
        val clampedPan = clampPan(
            panX = panX,
            panY = panY,
            viewportWidth = safeViewportWidth,
            viewportHeight = safeViewportHeight,
            renderedWidth = renderedWidth,
            renderedHeight = renderedHeight,
        )
        return ViewportTransform(
            viewportWidth = safeViewportWidth,
            viewportHeight = safeViewportHeight,
            remoteWidth = safeRemoteWidth,
            remoteHeight = safeRemoteHeight,
            baseWidth = baseWidth,
            baseHeight = baseHeight,
            renderedWidth = renderedWidth,
            renderedHeight = renderedHeight,
            zoom = safeZoom,
            panX = clampedPan.x,
            panY = clampedPan.y,
        )
    }

    fun state(transform: ViewportTransform, pointerX: Float, pointerY: Float): ViewportPointerState =
        ViewportPointerState(
            transform = transform,
            pointer = clampViewportPointToRenderedSurface(transform, pointerX, pointerY),
        )

    fun viewportToNormalized(transform: ViewportTransform, x: Float, y: Float): ViewportPoint =
        ViewportPoint(
            x = ((x - transform.panX) / transform.renderedWidth.coerceAtLeast(1f)).coerceIn(0f, 1f),
            y = ((y - transform.panY) / transform.renderedHeight.coerceAtLeast(1f)).coerceIn(0f, 1f),
        )

    fun normalizedToViewport(transform: ViewportTransform, x: Float, y: Float): ViewportPoint =
        clampViewportPointToRenderedSurface(
            transform = transform,
            x = transform.panX + x.coerceIn(0f, 1f) * transform.renderedWidth,
            y = transform.panY + y.coerceIn(0f, 1f) * transform.renderedHeight,
        )

    fun applyPan(state: ViewportPointerState, dx: Float, dy: Float): ViewportPointerState {
        val current = state.transform
        if (current.zoom <= 1f) {
            return ViewportPointerState(
                transform = current,
                pointer = clampViewportPointToRenderedSurface(current, state.pointer.x, state.pointer.y),
            )
        }
        val nextTransform = state.transform.withPan(
            panX = state.transform.panX + dx,
            panY = state.transform.panY + dy,
        )
        return ViewportPointerState(
            transform = nextTransform,
            pointer = clampViewportPointToRenderedSurface(nextTransform, state.pointer.x, state.pointer.y),
        )
    }

    fun applyZoom(state: ViewportPointerState, focusX: Float, focusY: Float, zoomDelta: Float): ViewportPointerState {
        val current = state.transform
        val nextZoom = (current.zoom * zoomDelta).coerceAtLeast(MIN_ZOOM)
        val focusSurfaceX = (focusX - current.panX) / current.zoom.coerceAtLeast(0.001f)
        val focusSurfaceY = (focusY - current.panY) / current.zoom.coerceAtLeast(0.001f)
        val next = transform(
            viewportWidth = current.viewportWidth,
            viewportHeight = current.viewportHeight,
            remoteWidth = current.remoteWidth,
            remoteHeight = current.remoteHeight,
            zoom = nextZoom,
            panX = focusX - focusSurfaceX * nextZoom,
            panY = focusY - focusSurfaceY * nextZoom,
        )
        return ViewportPointerState(
            transform = next,
            pointer = clampViewportPointToRenderedSurface(next, state.pointer.x, state.pointer.y),
        )
    }

    fun movePointerBy(state: ViewportPointerState, dx: Float, dy: Float): ViewportPointerState {
        val current = state.transform
        val targetPointer = ViewportPoint(
            x = state.pointer.x + dx,
            y = state.pointer.y + dy,
        )
        var nextPanX = current.panX
        var nextPanY = current.panY

        if (current.zoom > 1f) {
            val marginX = current.viewportWidth * EDGE_MARGIN_RATIO
            val marginY = current.viewportHeight * EDGE_MARGIN_RATIO
            val minPanX = (current.viewportWidth - current.renderedWidth).coerceAtMost(0f)
            val maxPanX = 0f
            val minPanY = (current.viewportHeight - current.renderedHeight).coerceAtMost(0f)
            val maxPanY = 0f

            if (targetPointer.x > current.viewportWidth - marginX && nextPanX > minPanX) {
                val wanted = dx.coerceAtLeast(0f)
                nextPanX -= minOf(wanted, nextPanX - minPanX)
            } else if (targetPointer.x < marginX && nextPanX < maxPanX) {
                val wanted = (-dx).coerceAtLeast(0f)
                nextPanX += minOf(wanted, maxPanX - nextPanX)
            }

            if (targetPointer.y > current.viewportHeight - marginY && nextPanY > minPanY) {
                val wanted = dy.coerceAtLeast(0f)
                nextPanY -= minOf(wanted, nextPanY - minPanY)
            } else if (targetPointer.y < marginY && nextPanY < maxPanY) {
                val wanted = (-dy).coerceAtLeast(0f)
                nextPanY += minOf(wanted, maxPanY - nextPanY)
            }
        }

        val nextTransform = current.withPan(nextPanX, nextPanY)
        return ViewportPointerState(
            transform = nextTransform,
            pointer = clampViewportPointToRenderedSurface(nextTransform, targetPointer.x, targetPointer.y),
        )
    }

    fun clampViewportPointToRenderedSurface(transform: ViewportTransform, x: Float, y: Float): ViewportPoint {
        val left = maxOf(0f, transform.panX)
        val top = maxOf(0f, transform.panY)
        val right = minOf(transform.viewportWidth, transform.panX + transform.renderedWidth).coerceAtLeast(left)
        val bottom = minOf(transform.viewportHeight, transform.panY + transform.renderedHeight).coerceAtLeast(top)
        if (right <= left || bottom <= top) {
            return ViewportPoint(transform.viewportWidth / 2f, transform.viewportHeight / 2f)
        }
        return ViewportPoint(
            x = x.coerceIn(left, right),
            y = y.coerceIn(top, bottom),
        )
    }

    private fun ViewportTransform.withPan(panX: Float, panY: Float): ViewportTransform {
        val clamped = clampPan(
            panX = panX,
            panY = panY,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            renderedWidth = renderedWidth,
            renderedHeight = renderedHeight,
        )
        return copy(panX = clamped.x, panY = clamped.y)
    }

    private fun clampPan(
        panX: Float,
        panY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        renderedWidth: Float,
        renderedHeight: Float,
    ): ViewportPoint {
        fun clampAxis(nextValue: Float, viewportSize: Float, renderedSize: Float): Float {
            if (renderedSize <= viewportSize) return 0f
            return nextValue.coerceIn(viewportSize - renderedSize, 0f)
        }
        return ViewportPoint(
            x = clampAxis(panX, viewportWidth, renderedWidth),
            y = clampAxis(panY, viewportHeight, renderedHeight),
        )
    }

}
