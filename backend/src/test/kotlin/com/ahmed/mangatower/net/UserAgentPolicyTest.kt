package com.ahmed.mangatower.net

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class UserAgentPolicyTest {

    private val deviceUa =
        "Mozilla/5.0 (Linux; Android 15; Infinix X6882) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    private val storedUa =
        "Mozilla/5.0 (Linux; Android 14; Infinix X6882) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

    @Test
    fun `fresh capture wins over stored`() {
        assertEquals(deviceUa, UserAgentPolicy.choose(deviceUa, storedUa))
    }

    @Test
    fun `stored is used when capture is missing or implausible`() {
        assertEquals(storedUa, UserAgentPolicy.choose(null, storedUa))
        assertEquals(storedUa, UserAgentPolicy.choose("", storedUa))
        assertEquals(storedUa, UserAgentPolicy.choose("curl/8.0", storedUa))
    }

    @Test
    fun `constant fallback when nothing plausible exists`() {
        assertEquals(MangaHttpClient.DEFAULT_UA, UserAgentPolicy.choose(null, null))
        assertEquals(MangaHttpClient.DEFAULT_UA, UserAgentPolicy.choose("x", "y"))
    }

    @Test
    fun `plausibility rules`() {
        assertTrue(UserAgentPolicy.isPlausible(deviceUa))
        assertFalse(UserAgentPolicy.isPlausible(null))
        assertFalse(UserAgentPolicy.isPlausible("Mozilla/5.0")) // too short / incomplete
        assertFalse(UserAgentPolicy.isPlausible("AppleWebKit/537.36 only"))
    }

    @Test
    fun `store persists updates and rejects implausible ones`(@TempDir dir: File) {
        val file = File(dir, "user-agent.txt")
        val store = UserAgentStore(file)
        assertEquals(MangaHttpClient.DEFAULT_UA, store.current())

        assertTrue(store.update(deviceUa))
        assertEquals(deviceUa, store.current())
        assertEquals(deviceUa, file.readText())

        // A fresh store over the same file restores the captured UA.
        assertEquals(deviceUa, UserAgentStore(file).current())

        // Implausible updates never poison the store; no-op updates report false.
        assertFalse(store.update("not a ua"))
        assertFalse(store.update(deviceUa))
        assertEquals(deviceUa, store.current())
    }
}
