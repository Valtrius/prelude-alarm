package com.preludealarm.android.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateCheckTest {
    private fun release(version: String) = Release(version, "https://github.com/notes", "https://github.com/apk", 42, "ab12")

    @Test
    fun `a skipped version stays available but is no longer offered`() {
        val check = UpdateCheck(latest = release("999.0.0"), skippedVersion = "999.0.0")
        assertEquals(release("999.0.0"), check.available)
        assertNull(check.offered)
    }

    @Test
    fun `offers the version that follows a skipped one`() {
        val check = UpdateCheck(latest = release("999.0.1"), skippedVersion = "999.0.0")
        assertEquals(release("999.0.1"), check.offered)
    }

    @Test
    fun `does not offer an older version`() {
        assertNull(UpdateCheck(latest = release("0.0.0")).offered)
    }
}
