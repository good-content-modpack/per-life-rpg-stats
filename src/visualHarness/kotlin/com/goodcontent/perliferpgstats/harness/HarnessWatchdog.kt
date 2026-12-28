package com.goodcontent.perliferpgstats.harness

internal class HarnessWatchdog(private val now: () -> Long = System::nanoTime) {
    private var started = 0L
    private var allowance = 0L
    private var phase = "not armed"

    fun enter(label: String, seconds: Long) {
        require(seconds in 1..120)
        phase = label
        started = now()
        allowance = seconds * 1_000_000_000L
    }

    fun checkDeadline() {
        if (allowance != 0L && now() - started >= allowance)
            error("Visual harness timeout: $phase")
    }
}
