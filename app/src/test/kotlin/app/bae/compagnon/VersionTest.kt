package app.bae.compagnon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {
    @Test fun plusRecente() {
        for ((a, b) in listOf("1.5.3" to "1.5.2", "1.5.2.1" to "1.5.2", "1.5.3" to "1.5.2.4", "1.10.0" to "1.9.9", "2.0" to "1.5.2", "v1.6.0" to "1.5.2"))
            assertTrue("$a > $b", Version.isNewer(a, b))
    }

    @Test fun pasPlusRecente() {
        for ((a, b) in listOf("1.5.2" to "1.5.2", "v1.5.2" to "1.5.2", "1.5.2.0" to "1.5.2", "1.3.0" to "1.5.2", "1.5.2" to "1.5.2.1", "" to "1.5.2", "beta" to "1.5.2"))
            assertFalse("$a > $b", Version.isNewer(a, b))
    }

    @Test fun delais() {
        val h = 3600_000L
        assertTrue(Version.due(0, 100 * h, h))
        assertFalse(Version.due(100 * h, 100 * h, h))
        assertFalse(Version.due(100 * h, 101 * h - 1, h))
        assertTrue(Version.due(100 * h, 101 * h, h))
        assertTrue("horloge reculée", Version.due(100 * h, 50 * h, h))
    }

    @Test fun etiquettes() {
        assertEquals("1.5.2", Version.clean("v1.5.2"))
        assertNull(Version.clean("v1.5.2-beta"))
        assertNull(Version.clean("99999999999.1"))
    }
}
