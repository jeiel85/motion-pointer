package com.jeiel85.motionpointer

import com.jeiel85.motionpointer.DeliveryMonitor.Change
import org.junit.Assert.assertEquals
import org.junit.Test

class DeliveryMonitorTest {
    @Test
    fun occasional_failures_are_not_reported() {
        val monitor = DeliveryMonitor(threshold = 3)
        assertEquals(Change.NONE, monitor.record(false))
        assertEquals(Change.NONE, monitor.record(false))
        assertEquals(Change.NONE, monitor.record(true))
        assertEquals(Change.NONE, monitor.record(false))
        assertEquals(Change.NONE, monitor.record(false))
    }

    @Test
    fun sustained_failure_and_recovery_are_reported_once_each() {
        val monitor = DeliveryMonitor(threshold = 3)
        monitor.record(false)
        monitor.record(false)
        assertEquals(Change.FAILING, monitor.record(false))
        assertEquals(Change.NONE, monitor.record(false))
        assertEquals(Change.RECOVERED, monitor.record(true))
        assertEquals(Change.NONE, monitor.record(true))
    }
}
