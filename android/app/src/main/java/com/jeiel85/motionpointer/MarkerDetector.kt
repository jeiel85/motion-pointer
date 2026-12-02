package com.jeiel85.motionpointer

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** PC가 주 모니터에 띄우는 마커의 위치. 양쪽에서 같은 값을 써야 한다. */
object MarkerLayout {
    const val INSET = 0.06
    const val SIZE = 0.05

    /** 마커 중심이 가리키는 정규화 화면 좌표. 순서는 좌상·우상·우하·좌하. */
    fun destinations(): List<Point2> = listOf(
        Point2(INSET, INSET),
        Point2(1 - INSET, INSET),
        Point2(1 - INSET, 1 - INSET),
        Point2(INSET, 1 - INSET),
    )
}

/**
 * 카메라 Y 평면에서 밝은 네모 마커 4개를 찾는다.
 *
 * 조명이 좋은 실내에서 흰 마커를 안정적으로 잡기 위한 단순 임계값 + 연결 요소 방식이다.
 * 화면 자체가 밝아서 생기는 가짜 후보를 걸러내려고 네 개가 직사각형을 이루어야 성공으로 본다.
 */
class MarkerDetector {
    fun detect(luma: ByteArray, width: Int, height: Int, rowStride: Int): List<Point2>? {
        if (width <= 0 || height <= 0) return null
        val step = 2
        val sampleWidth = width / step
        val sampleHeight = height / step
        if (sampleWidth < 8 || sampleHeight < 8) return null

        val visited = BooleanArray(sampleWidth * sampleHeight)
        val stack = IntArray(sampleWidth * sampleHeight)
        val candidates = mutableListOf<Marker>()

        for (index in 0 until visited.size) {
            if (visited[index]) continue
            val x = index % sampleWidth
            val y = index / sampleWidth
            val offset = (y * step) * rowStride + x * step
            if (offset >= luma.size || (luma[offset].toInt() and 0xFF) < BRIGHTNESS_THRESHOLD) {
                visited[index] = true
                continue
            }

            var top = 0
            var count = 0
            var sumX = 0L
            var sumY = 0L
            var minX = x
            var maxX = x
            var minY = y
            var maxY = y
            stack[top++] = index
            visited[index] = true
            while (top > 0) {
                val current = stack[--top]
                val cx = current % sampleWidth
                val cy = current / sampleWidth
                count++
                sumX += cx
                sumY += cy
                if (cx < minX) minX = cx
                if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy
                if (cy > maxY) maxY = cy

                val neighbours = intArrayOf(
                    if (cx > 0) current - 1 else -1,
                    if (cx < sampleWidth - 1) current + 1 else -1,
                    if (cy > 0) current - sampleWidth else -1,
                    if (cy < sampleHeight - 1) current + sampleWidth else -1,
                )
                for (neighbour in neighbours) {
                    if (neighbour < 0 || visited[neighbour]) continue
                    val nx = neighbour % sampleWidth
                    val ny = neighbour / sampleWidth
                    val pixel = (ny * step) * rowStride + nx * step
                    if (pixel < luma.size && (luma[pixel].toInt() and 0xFF) >= BRIGHTNESS_THRESHOLD) {
                        visited[neighbour] = true
                        stack[top++] = neighbour
                    }
                }
            }

            val boxWidth = (maxX - minX + 1).toDouble()
            val boxHeight = (maxY - minY + 1).toDouble()
            val aspect = boxWidth / boxHeight
            if (count in MIN_AREA..MAX_AREA && aspect in 0.6..1.6) {
                candidates += Marker(
                    center = Point2(sumX.toDouble() / count * step, sumY.toDouble() / count * step),
                    area = count,
                )
            }
        }

        if (candidates.size != 4) return null
        val largest = candidates.sortedByDescending { it.area }
        if (largest[0].area > largest[3].area * 4) return null // 크기가 제각각이면 마커가 아니다

        val corners = orderCorners(largest.map { it.center })
        if (!isPlausibleQuad(corners, minOf(width, height))) return null
        return corners
    }

    private data class Marker(val center: Point2, val area: Int)

    companion object {
        private const val BRIGHTNESS_THRESHOLD = 200
        private const val MIN_AREA = 12
        private const val MAX_AREA = 4000

        /** 마커 사이 변의 최소 길이(이미지 짧은 변 대비). 너무 작으면 멀리 있는 다른 밝은 물체일 가능성이 크다. */
        private const val MIN_SIDE_FRACTION = 0.25

        /** 이미지 좌표(y 아래)에서 좌상 방향의 각도. */
        private val TOP_LEFT_ANGLE = atan2(-1.0, -1.0)

        /**
         * 네 점을 좌상·우상·우하·좌하(시계 방향) 순서로 놓는다.
         * 무게중심 기준 각도로 정렬하므로, y 좌표로 위·아래 줄을 나누는 방식과 달리 폰을 기울여(roll)
         * 위 두 마커의 높이가 달라져도 대응이 뒤바뀌지 않는다. 마커 네 개는 모양이 같아서 45° 넘게 돌리면
         * 어느 쪽이 위인지 구분할 수 없으므로, 좌상 방향(-135°)에 가장 가까운 점을 좌상으로 본다.
         */
        internal fun orderCorners(points: List<Point2>): List<Point2> {
            require(points.size == 4)
            val cx = points.sumOf { it.x } / 4
            val cy = points.sumOf { it.y } / 4
            val byAngle = points.sortedBy { atan2(it.y - cy, it.x - cx) }
            val start = byAngle.indices.minBy { index ->
                val point = byAngle[index]
                angleDistance(atan2(point.y - cy, point.x - cx), TOP_LEFT_ANGLE)
            }
            return List(4) { byAngle[(start + it) % 4] }
        }

        /** 볼록한 사각형이고 각 변이 충분히 긴지. 화면을 비스듬히 봐도(원근) 통과하고, 꼬인 배치나 뭉친 점은 거른다. */
        internal fun isPlausibleQuad(corners: List<Point2>, shortSide: Int): Boolean {
            val minSide = shortSide * MIN_SIDE_FRACTION
            var sign = 0
            for (i in 0 until 4) {
                val a = corners[i]
                val b = corners[(i + 1) % 4]
                val c = corners[(i + 2) % 4]
                if (hypot(b.x - a.x, b.y - a.y) < minSide) return false
                val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
                val current = if (cross > 0) 1 else if (cross < 0) -1 else 0
                if (current == 0 || (sign != 0 && current != sign)) return false
                sign = current
            }
            return true
        }

        private fun angleDistance(a: Double, b: Double): Double {
            val difference = abs(a - b) % (2 * PI)
            return if (difference > PI) 2 * PI - difference else difference
        }
    }
}
