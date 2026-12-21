package com.preludealarm.android.update

/** Measures the speed of a transfer over successive windows, so it follows changes yet stays readable. */
class SpeedMeter(private val nanoTime: () -> Long = System::nanoTime) {
    private var windowStart = nanoTime()
    private var receivedAtStart = 0L
    private var bytesPerSecond: Long? = null

    /** Takes the total [received] so far and returns the last measured speed, null during the first window. */
    fun measure(received: Long): Long? {
        val elapsed = nanoTime() - windowStart
        if (elapsed >= WINDOW) {
            bytesPerSecond = (received - receivedAtStart) * SECOND / elapsed
            windowStart += elapsed
            receivedAtStart = received
        }
        return bytesPerSecond
    }

    private companion object {
        const val SECOND = 1_000_000_000L
        const val WINDOW = SECOND / 2
    }
}
