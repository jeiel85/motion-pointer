package com.jeiel85.motionpointer

import com.jeiel85.motionpointer.TrackingLossTimer.Event
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackingLossTimerTest {
    private val ms = 1_000_000L

    @Test
    fun searching_until_first_detection_is_not_a_loss() {
        val timer = TrackingLossTimer(250 * ms)
        assertEquals(Event.NONE, timer.onFrame(false, 0))
        assertEquals(Event.NONE, timer.onFrame(false, 2_000 * ms))
        assertEquals(Event.FOUND, timer.onFrame(true, 2_033 * ms))
        assertEquals(Event.NONE, timer.onFrame(true, 2_066 * ms))
    }

    @Test
    fun loss_is_decided_by_elapsed_time_not_frame_count() {
        // 15fps: 프레임 간격 66ms. 4번 놓쳐도 264ms가 지나야 손실이다.
        val slow = TrackingLossTimer(250 * ms)
        slow.onFrame(true, 0)
        assertEquals(Event.NONE, slow.onFrame(false, 66 * ms))
        assertEquals(Event.NONE, slow.onFrame(false, 132 * ms))
        assertEquals(Event.NONE, slow.onFrame(false, 198 * ms))
        assertEquals(Event.LOST, slow.onFrame(false, 264 * ms))

        // 30fps: 7번 놓쳐야(231ms) 아직 손실이 아니고, 8번째(264ms)에 손실.
        val fast = TrackingLossTimer(250 * ms)
        fast.onFrame(true, 0)
        for (frame in 1..7) assertEquals(Event.NONE, fast.onFrame(false, frame * 33 * ms))
        assertEquals(Event.LOST, fast.onFrame(false, 8 * 33 * ms))
    }

    @Test
    fun loss_and_recovery_are_reported_once() {
        val timer = TrackingLossTimer(250 * ms)
        timer.onFrame(true, 0)
        assertEquals(Event.LOST, timer.onFrame(false, 300 * ms))
        assertEquals(Event.NONE, timer.onFrame(false, 333 * ms))
        assertEquals(Event.NONE, timer.onFrame(false, 900 * ms))
        assertEquals(Event.FOUND, timer.onFrame(true, 933 * ms))
        assertEquals(Event.NONE, timer.onFrame(true, 966 * ms))
    }

    @Test
    fun a_detection_resets_the_timeout() {
        val timer = TrackingLossTimer(250 * ms)
        timer.onFrame(true, 0)
        timer.onFrame(false, 200 * ms)
        timer.onFrame(true, 240 * ms)
        assertEquals(Event.NONE, timer.onFrame(false, 400 * ms))
        assertEquals(Event.LOST, timer.onFrame(false, 490 * ms))
    }
}
