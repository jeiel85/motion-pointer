package com.jeiel85.motionpointer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class MarkerDetectorTest {
    private val width = 640
    private val height = 480

    private fun imageWithMarkers(count: Int): ByteArray {
        val luma = ByteArray(width * height) { 30.toByte() } // 어두운 화면
        val destinations = MarkerLayout.destinations()
        val size = (MarkerLayout.SIZE * height).toInt()
        for (center in destinations.take(count)) {
            val cx = (center.x * width).toInt()
            val cy = (center.y * height).toInt()
            for (y in cy - size / 2..cy + size / 2) {
                for (x in cx - size / 2..cx + size / 2) {
                    if (x in 0 until width && y in 0 until height) luma[y * width + x] = 255.toByte()
                }
            }
        }
        return luma
    }

    @Test
    fun finds_four_markers_in_clockwise_order() {
        val markers = MarkerDetector().detect(imageWithMarkers(4), width, height, width)
            ?: throw AssertionError("마커를 찾지 못했습니다")

        val expected = MarkerLayout.destinations()
        assertEquals(4, markers.size)
        for (i in markers.indices) {
            assertTrue("marker $i x=${markers[i].x}", abs(markers[i].x - expected[i].x * width) < 4)
            assertTrue("marker $i y=${markers[i].y}", abs(markers[i].y - expected[i].y * height) < 4)
        }
    }

    /** 마커 배치를 이미지 가운데 기준으로 [scale]배 줄이고 [degrees]만큼 돌려(폰 roll) 그린다. */
    private fun rotatedMarkers(degrees: Double, scale: Double = 0.6): Pair<ByteArray, List<Point2>> {
        val luma = ByteArray(width * height) { 30.toByte() }
        val radians = Math.toRadians(degrees)
        val size = (MarkerLayout.SIZE * height).toInt()
        val centers = MarkerLayout.destinations().map { d ->
            val x = (d.x - 0.5) * width * scale
            val y = (d.y - 0.5) * height * scale
            Point2(
                width / 2 + x * cos(radians) - y * sin(radians),
                height / 2 + x * sin(radians) + y * cos(radians),
            )
        }
        for (center in centers) {
            for (y in center.y.toInt() - size / 2..center.y.toInt() + size / 2) {
                for (x in center.x.toInt() - size / 2..center.x.toInt() + size / 2) {
                    if (x in 0 until width && y in 0 until height) luma[y * width + x] = 255.toByte()
                }
            }
        }
        return luma to centers
    }

    @Test
    fun rolled_phone_keeps_corner_correspondence() {
        for (degrees in listOf(-30.0, -20.0, 20.0, 30.0)) {
            val (luma, expected) = rotatedMarkers(degrees)
            val markers = MarkerDetector().detect(luma, width, height, width)
                ?: throw AssertionError("${degrees}° 기울였을 때 마커를 찾지 못했습니다")
            for (i in markers.indices) {
                assertTrue("${degrees}° marker $i x=${markers[i].x}", abs(markers[i].x - expected[i].x) < 4)
                assertTrue("${degrees}° marker $i y=${markers[i].y}", abs(markers[i].y - expected[i].y) < 4)
            }
        }
    }

    @Test
    fun corner_order_does_not_depend_on_input_order() {
        val corners = listOf(Point2(10.0, 10.0), Point2(100.0, 20.0), Point2(90.0, 90.0), Point2(5.0, 80.0))
        for (shuffled in listOf(corners.reversed(), listOf(corners[2], corners[0], corners[3], corners[1]))) {
            assertEquals(corners, MarkerDetector.orderCorners(shuffled))
        }
    }

    @Test
    fun clustered_points_are_not_a_screen() {
        val tiny = listOf(Point2(300.0, 200.0), Point2(330.0, 200.0), Point2(330.0, 230.0), Point2(300.0, 230.0))
        assertFalse(MarkerDetector.isPlausibleQuad(tiny, height))
    }

    @Test
    fun fewer_than_four_markers_is_tracking_loss() {
        assertNull(MarkerDetector().detect(imageWithMarkers(3), width, height, width))
    }

    @Test
    fun blank_screen_is_tracking_loss() {
        val blank = ByteArray(width * height) { 30.toByte() }
        assertNull(MarkerDetector().detect(blank, width, height, width))
    }
}
