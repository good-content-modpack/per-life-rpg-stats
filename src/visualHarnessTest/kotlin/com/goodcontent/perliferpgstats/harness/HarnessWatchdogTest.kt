package com.goodcontent.perliferpgstats.harness

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class HarnessWatchdogTest {
    @Test fun startupTimesOutEvenWhenAnOverlayNeverBecomesReady() {
        var timestamp = 12L
        val watchdog = HarnessWatchdog { timestamp }
        watchdog.enter("startup waiting for overlay", 60)
        timestamp += 59_999_999_999L
        assertDoesNotThrow(watchdog::checkDeadline)
        timestamp++
        assertTrue(assertThrows(IllegalStateException::class.java, watchdog::checkDeadline).message!!.contains("startup waiting for overlay"))
    }

    @Test fun captureGetsASeparateDeadlineAndDiagnosesTheMissingCallback() {
        var timestamp = 0L
        val watchdog = HarnessWatchdog { timestamp }
        watchdog.enter("case rendering", 30)
        timestamp = 29_000_000_000L
        watchdog.enter("screenshot callback for draft-gui3", 30)
        timestamp += 25_000_000_000L
        assertDoesNotThrow(watchdog::checkDeadline)
        timestamp += 5_000_000_000L
        assertTrue(assertThrows(IllegalStateException::class.java, watchdog::checkDeadline).message!!.contains("draft-gui3"))
    }
}
