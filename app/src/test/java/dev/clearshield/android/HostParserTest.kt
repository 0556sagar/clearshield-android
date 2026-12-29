package dev.clearshield.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HostParserTest {
    @Test fun parsesHostsAndPlainDomainLists() {
        val parsed = HostParser.parse(
            """
            # comment
            0.0.0.0 ads.example.com tracker.example.net
            127.0.0.1 pixel.example.org
            ||not-a-host-rule^
            cdn.example.com
            localhost
            """.trimIndent()
        )
        assertEquals(setOf("ads.example.com", "tracker.example.net", "pixel.example.org", "cdn.example.com"), parsed)
    }

    @Test fun rejectsUnsafeOrInvalidHostnames() {
        assertNull(HostParser.normalize("localhost"))
        assertNull(HostParser.normalize("-bad.example"))
        assertNull(HostParser.normalize("https://ads.example"))
        assertEquals("ads.example", HostParser.normalize("ADS.EXAMPLE."))
    }
}
