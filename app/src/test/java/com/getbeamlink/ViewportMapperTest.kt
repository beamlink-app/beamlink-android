package com.getbeamlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewportMapperTest {
    @Test
    fun aspectFitSurfaceUsesTopLeftOriginWhenSmallerThanViewport() {
        val mapper = mapper()
        val transform = transform(
            mapper = mapper,
            viewportWidth = 1_200f,
            viewportHeight = 1_818f,
            remoteWidth = 1_280f,
            remoteHeight = 720f,
            zoom = 1f,
            panX = 0f,
            panY = 0f,
        )
        val pan = transform.floatProperty("panX") to transform.floatProperty("panY")
        val normalized = invokeOffset(mapper, "viewportToNormalized", transform, 600f, 337.5f)

        assertEquals("aspect-fit viewer must start at viewport left edge", 0f, pan.first, 0.001f)
        assertEquals("aspect-fit viewer must start at viewport top edge, not vertical center", 0f, pan.second, 0.001f)
        assertEquals("visible center x should map to host center x", 0.5f, normalized.first, 0.001f)
        assertEquals("visible center y should map to host center y from top-left origin", 0.5f, normalized.second, 0.001f)
    }

    @Test
    fun viewportPointRoundTripsThroughNormalizedHostPointWhenZoomedAndPanned() {
        val mapper = mapper()
        val transform = transform(
            mapper = mapper,
            viewportWidth = 1_200f,
            viewportHeight = 1_818f,
            remoteWidth = 1_280f,
            remoteHeight = 720f,
            zoom = 2f,
            panX = -540f,
            panY = 234f,
        )

        val normalized = invokeOffset(mapper, "viewportToNormalized", transform, 730.41797f, 865.5273f)
        assertEquals("normalized x should account for pan and rendered zoom width", 0.52934f, normalized.first, 0.001f)
        assertEquals("normalized y should use top-left pan when rendered height is shorter than viewport", 0.64113f, normalized.second, 0.001f)

        val roundTrip = invokeOffset(mapper, "normalizedToViewport", transform, normalized.first, normalized.second)
        assertEquals("round-trip viewport x", 730.41797f, roundTrip.first, 0.001f)
        assertEquals("round-trip viewport y", 865.5273f, roundTrip.second, 0.001f)
    }

    @Test
    fun pannedZoomedTapUsesInverseDisplayTransformForHostCoordinate() {
        val mapper = mapper()
        val transform = transform(
            mapper = mapper,
            viewportWidth = 1_200f,
            viewportHeight = 1_818f,
            remoteWidth = 1_280f,
            remoteHeight = 720f,
            zoom = 3f,
            panX = -400f,
            panY = -150f,
        )

        val normalized = invokeOffset(mapper, "viewportToNormalized", transform, 680f, 660f)

        assertEquals("panned click x must invert graphicsLayer translation and scale", 0.3f, normalized.first, 0.001f)
        assertEquals("panned click y must invert graphicsLayer translation and scale", 0.4f, normalized.second, 0.001f)
    }

    @Test
    fun allMonitorViewportCanZoomToNativeRemotePixels() {
        val mapper = mapper()
        val transform = transform(
            mapper = mapper,
            viewportWidth = 1_200f,
            viewportHeight = 1_818f,
            remoteWidth = 3_840f,
            remoteHeight = 1_080f,
            zoom = 10f,
            panX = 0f,
            panY = 0f,
        )

        assertEquals("zoom must not stop at native remote pixels", 10f, transform.floatProperty("zoom"), 0.001f)
        assertEquals("rendered width should keep growing with requested zoom", 12_000f, transform.floatProperty("renderedWidth"), 0.001f)
    }

    @Test
    fun allMonitorViewportHasNoUpperZoomLimit() {
        val transform = ViewportMapper.transform(
            viewportWidth = 1_200f,
            viewportHeight = 1_818f,
            remoteWidth = 1_280f,
            remoteHeight = 360f,
            zoom = 42f,
            panX = 0f,
            panY = 0f,
        )

        assertEquals("zoom must not be upper-clamped", 42f, transform.zoom, 0.001f)
        assertEquals("rendered width should keep growing with requested zoom", 50_400f, transform.renderedWidth, 0.001f)
    }

    @Test
    fun pointerCanMoveInsideZoomedRenderedImageBeyondBaseSurfaceBounds() {
        val mapper = mapper()
        val transform = transform(
            mapper = mapper,
            viewportWidth = 1_200f,
            viewportHeight = 1_818f,
            remoteWidth = 1_280f,
            remoteHeight = 720f,
            zoom = 2f,
            panX = -540f,
            panY = 234f,
        )

        val state = state(mapper, transform, pointerX = 1_050f, pointerY = 900f)
        val moved = invokeState(mapper, "movePointerBy", state, dx = 120f, dy = 0f)
        val pointer = statePointer(moved)

        assertTrue(
            "zoomed pointer should be allowed past the unzoomed base width when that rendered image area is visible",
            pointer.first > 1_100f,
        )
        assertTrue("pointer must still be clamped to visible viewport width", pointer.first <= 1_200f)
    }

    @Test
    fun smallPointerDragNearCenterDoesNotPanViewport() {
        val mapper = mapper()
        val transform = transform(
            mapper = mapper,
            viewportWidth = 1_200f,
            viewportHeight = 1_818f,
            remoteWidth = 1_280f,
            remoteHeight = 720f,
            zoom = 2f,
            panX = -540f,
            panY = 234f,
        )

        val state = state(mapper, transform, pointerX = 600f, pointerY = 900f)
        val moved = invokeState(mapper, "movePointerBy", state, dx = 40f, dy = -20f)
        val pan = statePan(moved)

        assertEquals("small center pointer drag must not change pan x", -540f, pan.first, 0.001f)
        assertEquals("small center pointer drag must keep top-left pan y when rendered height is shorter than viewport", 0f, pan.second, 0.001f)
    }

    @Test
    fun pointerEdgePanDoesNotAccelerateBeyondPointerStep() {
        val mapper = mapper()
        val transform = transform(
            mapper = mapper,
            viewportWidth = 1_200f,
            viewportHeight = 1_818f,
            remoteWidth = 1_280f,
            remoteHeight = 720f,
            zoom = 2f,
            panX = -540f,
            panY = 234f,
        )

        val state = state(mapper, transform, pointerX = 1_175f, pointerY = 900f)
        val moved = invokeState(mapper, "movePointerBy", state, dx = 60f, dy = 0f)
        val pan = statePan(moved)

        assertEquals(
            "edge pan must not accelerate beyond the actual pointer input step",
            60f,
            -540f - pan.first,
            0.001f,
        )
    }

    @Test
    fun pointerPushingIntoZoomedEdgePansExactlyByThePointerStep() {
        val mapper = mapper()
        val transform = transform(
            mapper = mapper,
            viewportWidth = 1_200f,
            viewportHeight = 1_818f,
            remoteWidth = 1_280f,
            remoteHeight = 720f,
            zoom = 2f,
            panX = -540f,
            panY = 234f,
        )

        val edgeStartX = 1_200f - 1_200f * 0.18f + 1f
        val state = state(mapper, transform, pointerX = edgeStartX, pointerY = 900f)
        val moved = invokeState(mapper, "movePointerBy", state, dx = 8f, dy = 0f)
        val pan = statePan(moved)

        assertEquals(
            "zoomed edge jog should pan exactly by the jog step, without extra edge-distance acceleration",
            8f,
            -540f - pan.first,
            0.001f,
        )
    }

    @Test
    fun pointerEdgePanDoesNotAccelerateWhenPushingLeft() {
        val mapper = mapper()
        val transform = transform(
            mapper = mapper,
            viewportWidth = 1_200f,
            viewportHeight = 1_818f,
            remoteWidth = 1_280f,
            remoteHeight = 720f,
            zoom = 2f,
            panX = -540f,
            panY = 234f,
        )

        val state = state(mapper, transform, pointerX = 24f, pointerY = 900f)
        val moved = invokeState(mapper, "movePointerBy", state, dx = -60f, dy = 0f)
        val pan = statePan(moved)

        assertEquals(
            "left edge pan must not accelerate beyond the actual pointer input step",
            60f,
            pan.first - -540f,
            0.001f,
        )
    }

    @Test
    fun pointerEdgePanDoesNotAccelerateWhenPushingDownOrUp() {
        val mapper = mapper()
        val transform = transform(
            mapper = mapper,
            viewportWidth = 1_200f,
            viewportHeight = 800f,
            remoteWidth = 1_280f,
            remoteHeight = 720f,
            zoom = 2f,
            panX = -540f,
            panY = -250f,
        )

        val downState = state(mapper, transform, pointerX = 600f, pointerY = 770f)
        val downMoved = invokeState(mapper, "movePointerBy", downState, dx = 0f, dy = 45f)
        val downPan = statePan(downMoved)
        assertEquals(
            "bottom edge pan must not accelerate beyond the actual pointer input step",
            45f,
            -250f - downPan.second,
            0.001f,
        )

        val upState = state(mapper, transform, pointerX = 600f, pointerY = 30f)
        val upMoved = invokeState(mapper, "movePointerBy", upState, dx = 0f, dy = -45f)
        val upPan = statePan(upMoved)
        assertEquals(
            "top edge pan must not accelerate beyond the actual pointer input step",
            45f,
            upPan.second - -250f,
            0.001f,
        )
    }

    @Test
    fun pointerEdgePanClampsAtPanBoundsWithoutOvershoot() {
        val mapper = mapper()
        val rightTransform = transform(
            mapper = mapper,
            viewportWidth = 1_200f,
            viewportHeight = 1_818f,
            remoteWidth = 1_280f,
            remoteHeight = 720f,
            zoom = 2f,
            panX = -1_190f,
            panY = 234f,
        )
        val rightState = state(mapper, rightTransform, pointerX = 1_175f, pointerY = 900f)
        val rightMoved = invokeState(mapper, "movePointerBy", rightState, dx = 60f, dy = 0f)
        val rightPan = statePan(rightMoved)
        assertEquals("right edge pan must clamp at min pan", -1_200f, rightPan.first, 0.001f)

        val leftTransform = transform(
            mapper = mapper,
            viewportWidth = 1_200f,
            viewportHeight = 1_818f,
            remoteWidth = 1_280f,
            remoteHeight = 720f,
            zoom = 2f,
            panX = -10f,
            panY = 234f,
        )
        val leftState = state(mapper, leftTransform, pointerX = 24f, pointerY = 900f)
        val leftMoved = invokeState(mapper, "movePointerBy", leftState, dx = -60f, dy = 0f)
        val leftPan = statePan(leftMoved)
        assertEquals("left edge pan must clamp at max pan", 0f, leftPan.first, 0.001f)
    }

    private fun mapper(): Any {
        val clazz = Class.forName(
            "com.getbeamlink.ViewportMapper",
            false,
            javaClass.classLoader,
        )
        return clazz.getField("INSTANCE").get(null)
    }

    private fun transform(
        mapper: Any,
        viewportWidth: Float,
        viewportHeight: Float,
        remoteWidth: Float,
        remoteHeight: Float,
        zoom: Float,
        panX: Float,
        panY: Float,
    ): Any = mapper.javaClass.getMethod(
        "transform",
        Float::class.javaPrimitiveType,
        Float::class.javaPrimitiveType,
        Float::class.javaPrimitiveType,
        Float::class.javaPrimitiveType,
        Float::class.javaPrimitiveType,
        Float::class.javaPrimitiveType,
        Float::class.javaPrimitiveType,
    ).invoke(mapper, viewportWidth, viewportHeight, remoteWidth, remoteHeight, zoom, panX, panY)

    private fun state(mapper: Any, transform: Any, pointerX: Float, pointerY: Float): Any =
        mapper.javaClass.getMethod(
            "state",
            transform.javaClass,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
        ).invoke(mapper, transform, pointerX, pointerY)

    private fun invokeOffset(mapper: Any, method: String, transform: Any, x: Float, y: Float): Pair<Float, Float> {
        val result = mapper.javaClass.getMethod(
            method,
            transform.javaClass,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
        ).invoke(mapper, transform, x, y)
        return result.floatProperty("x") to result.floatProperty("y")
    }

    private fun invokeState(mapper: Any, method: String, state: Any, dx: Float, dy: Float): Any =
        mapper.javaClass.getMethod(
            method,
            state.javaClass,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
        ).invoke(mapper, state, dx, dy)

    private fun statePointer(state: Any): Pair<Float, Float> {
        val pointer = state.javaClass.getMethod("getPointer").invoke(state)
        return pointer.floatProperty("x") to pointer.floatProperty("y")
    }

    private fun statePan(state: Any): Pair<Float, Float> {
        val transform = state.javaClass.getMethod("getTransform").invoke(state)
        return transform.floatProperty("panX") to transform.floatProperty("panY")
    }

    private fun Any.floatProperty(name: String): Float {
        val capitalized = name.replaceFirstChar { it.uppercaseChar() }
        return javaClass.getMethod("get$capitalized").invoke(this) as Float
    }
}
