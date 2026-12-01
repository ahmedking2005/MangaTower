package com.ahmed.mangatower.search

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Fix 1 (v1.4.3): opening a work from a specific source's browse or
 * in-source search makes THAT source the work's primary (pinned) source;
 * entry from unified search / general contexts never pins.
 */
class DefaultSourcePolicyTest {

    // ------------------------------------------------------------ entry pinning
    @Test
    fun `source-context entry pins the entry source when no pin exists`() {
        assertEquals(
            "teamx",
            DefaultSourcePolicy.pinToPersistOnEntry("teamx", fromSourceContext = true, currentPin = null),
        )
        assertEquals(
            "teamx",
            DefaultSourcePolicy.pinAfterEntry("teamx", fromSourceContext = true, currentPin = null),
        )
    }

    @Test
    fun `source-context entry overwrites an older pin`() {
        // Ahmed's rule: the source you came in through is the primary one now.
        assertEquals(
            "azora",
            DefaultSourcePolicy.pinToPersistOnEntry("azora", fromSourceContext = true, currentPin = "teamx"),
        )
        assertEquals(
            "azora",
            DefaultSourcePolicy.pinAfterEntry("azora", fromSourceContext = true, currentPin = "teamx"),
        )
    }

    @Test
    fun `source-context entry with the same pin writes nothing`() {
        assertNull(
            DefaultSourcePolicy.pinToPersistOnEntry("teamx", fromSourceContext = true, currentPin = "teamx"),
        )
        assertEquals(
            "teamx",
            DefaultSourcePolicy.pinAfterEntry("teamx", fromSourceContext = true, currentPin = "teamx"),
        )
    }

    @Test
    fun `unified search entry never pins`() {
        assertNull(
            DefaultSourcePolicy.pinToPersistOnEntry("teamx", fromSourceContext = false, currentPin = null),
        )
        assertNull(
            DefaultSourcePolicy.pinAfterEntry("teamx", fromSourceContext = false, currentPin = null),
        )
    }

    @Test
    fun `general entry keeps an existing pin untouched`() {
        // Favourites / History / Latest pass a stored binding's source id but
        // are NOT source context: the saved pin must survive unchanged.
        assertNull(
            DefaultSourcePolicy.pinToPersistOnEntry("azora", fromSourceContext = false, currentPin = "teamx"),
        )
        assertEquals(
            "teamx",
            DefaultSourcePolicy.pinAfterEntry("azora", fromSourceContext = false, currentPin = "teamx"),
        )
    }

    @Test
    fun `source-context entry without a source id never pins`() {
        assertNull(DefaultSourcePolicy.pinToPersistOnEntry(null, fromSourceContext = true, currentPin = null))
        assertNull(DefaultSourcePolicy.pinToPersistOnEntry("  ", fromSourceContext = true, currentPin = null))
        assertEquals(
            "teamx",
            DefaultSourcePolicy.pinAfterEntry(null, fromSourceContext = true, currentPin = "teamx"),
        )
    }

    // ------------------------------------------------------------ precedence
    @Test
    fun `manual pick beats stored pin and global preference`() {
        assertEquals(
            "dilar",
            DefaultSourcePolicy.effectivePinnedSourceId("dilar", perWorkPin = "teamx", globalPreference = "azora"),
        )
    }

    @Test
    fun `stored pin beats global preference`() {
        assertEquals(
            "teamx",
            DefaultSourcePolicy.effectivePinnedSourceId(null, perWorkPin = "teamx", globalPreference = "azora"),
        )
    }

    @Test
    fun `global preference is the last fallback before no pin`() {
        assertEquals(
            "azora",
            DefaultSourcePolicy.effectivePinnedSourceId(null, perWorkPin = null, globalPreference = "azora"),
        )
        assertNull(DefaultSourcePolicy.effectivePinnedSourceId(null, null, null))
    }
}
