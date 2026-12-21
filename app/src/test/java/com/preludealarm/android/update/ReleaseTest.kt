package com.preludealarm.android.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    @Test
    fun `reads the APK of a GitHub release`() {
        val release = Release.parse(
            """
            {"tag_name": "1.2.0", "html_url": "https://github.com/notes", "draft": false, "assets": [
              {"name": "mapping.txt", "browser_download_url": "https://github.com/mapping", "size": 1, "digest": "sha256:00"},
              {"name": "prelude-alarm-1.2.0.apk", "browser_download_url": "https://github.com/apk", "size": 42, "digest": "sha256:ab12"}
            ]}
            """,
        )
        assertEquals(Release("1.2.0", "https://github.com/notes", "https://github.com/apk", 42, "ab12"), release)
    }

    @Test
    fun `rejects a release without an APK or its digest`() {
        fun release(assets: String) = """{"tag_name": "1.2.0", "html_url": "https://github.com/notes", "assets": [$assets]}"""
        assertThrows(NoSuchElementException::class.java) { Release.parse(release("")) }
        assertThrows(IllegalArgumentException::class.java) {
            Release.parse(release("""{"name": "a.apk", "browser_download_url": "https://github.com/apk", "size": 42, "digest": null}"""))
        }
    }

    @Test
    fun `finds the newest usable release of a list`() {
        fun release(version: String, digest: String = "\"sha256:ab12\"") =
            """{"tag_name": "$version", "html_url": "https://github.com/notes", "assets": [
              {"name": "a.apk", "browser_download_url": "https://github.com/apk", "size": 42, "digest": $digest}
            ]}"""
        fun newest(vararg releases: String) = Release.parseNewest(releases.joinToString(",", "[", "]")).version

        assertEquals("1.3.0-rc2", newest(release("1.2.1"), release("1.3.0-rc2"), release("1.3.0-rc1"), release("1.2.0")))
        assertEquals("1.3.0", newest(release("1.3.0-rc2"), release("1.3.0")))
        assertEquals("1.2.0", newest(release("nightly"), release("1.3.0", digest = "null"), release("1.2.0")))
        assertThrows(NoSuchElementException::class.java) { newest() }
    }

    @Test
    fun `compares versions by number`() {
        assertTrue(isNewer("0.10.0", "0.9.9"))
        assertTrue(isNewer("1.0.0", "0.10.0"))
        assertFalse(isNewer("0.9.9", "0.10.0"))
        assertFalse(isNewer("1.2.3", "1.2.3"))
    }

    @Test
    fun `a stable version replaces its pre-releases only`() {
        assertTrue(isNewer("1.2.3", "1.2.3-rc1"))
        assertFalse(isNewer("1.2.3-rc1", "1.2.3"))
        assertFalse(isNewer("1.2.3", "1.2.4-rc1"))
    }

    @Test
    fun `compares pre-releases by number`() {
        assertTrue(isNewer("1.2.3-rc2", "1.2.3-rc1"))
        assertTrue(isNewer("1.2.3-rc10", "1.2.3-rc2"))
        assertTrue(isNewer("1.2.3-rc1", "1.2.3-beta2"))
        assertTrue(isNewer("1.2.4-rc1", "1.2.3"))
        assertFalse(isNewer("1.2.3-rc1", "1.2.3-rc1"))
    }
}
