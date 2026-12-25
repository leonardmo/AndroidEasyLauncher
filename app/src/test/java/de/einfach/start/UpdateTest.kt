package de.einfach.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateTest {
    private fun release(tag: String, vararg files: Pair<String, String>) = """{"tag_name":"$tag","assets":[${
        files.joinToString(",") { """{"name":"${it.first}","browser_download_url":"${it.second}","size":92000000}""" }
    }]}"""

    private val ours = "https://github.com/a/b/releases/download/v70/einfach-start-70.apk"

    @Test fun `a higher number is a new version`() {
        assertEquals(Release(70, ours, 92_000_000), newerRelease(release("v70", "einfach-start-70.apk" to ours), 61, "a/b"))
    }

    @Test fun `the same or a lower number is not`() {
        assertNull(newerRelease(release("v70", "einfach-start-70.apk" to ours), 70, "a/b"))
        assertNull(newerRelease(release("v70", "einfach-start-70.apk" to ours), 71, "a/b"))
    }

    @Test fun `a tag that is no number is ignored`() {
        assertNull(newerRelease(release("test", "einfach-start-70.apk" to ours), 1, "a/b"))
        assertNull(newerRelease("{}", 1, "a/b"))
    }

    @Test fun `only an app file of this repository counts`() {
        assertNull(newerRelease(release("v70"), 1, "a/b"))
        assertNull(newerRelease(release("v70", "notes.txt" to ours), 1, "a/b"))
        assertNull(newerRelease(release("v70", "x.apk" to "https://example.com/a/b/releases/download/v70/x.apk"), 1, "a/b"))
        assertNull(newerRelease(release("v70", "x.apk" to "https://github.com/a/bad/releases/download/v70/x.apk"), 1, "a/b"))
        assertEquals(ours, newerRelease(release("v70", "notes.txt" to "https://example.com/n", "x.apk" to ours), 1, "a/b")?.url)
    }
}
