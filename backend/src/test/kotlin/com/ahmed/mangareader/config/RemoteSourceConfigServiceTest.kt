package com.ahmed.mangareader.config

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class RemoteSourceConfigServiceTest {
    private val bundled = SourcesConfig(1, listOf(
        SourceConfig("a", "A", listOf("https://a.example"), "madara"),
    ))
    private val remoteJson = """{"version":2,"sources":[{"id":"b","name":"B","domains":["https://b.example"],"engine":"madara"}]}"""

    @Test
    fun `remote refresh applies and caches`(@TempDir dir: File) = runTest {
        val cache = File(dir, "sources-cache.json")
        val svc = RemoteSourceConfigService(fetchRemote = { remoteJson }, cacheFile = cache, bundled = bundled)
        assertEquals("a", svc.active.sources[0].id) // bundled first
        assertTrue(svc.refresh())
        assertEquals("b", svc.active.sources[0].id)
        assertTrue(cache.exists())
        // A new service instance starts from the cache, not the bundle.
        val svc2 = RemoteSourceConfigService(fetchRemote = { throw RuntimeException("offline") }, cacheFile = cache, bundled = bundled)
        assertEquals("b", svc2.active.sources[0].id)
    }

    @Test
    fun `failed refresh keeps the previous config and records the error`(@TempDir dir: File) = runTest {
        val svc = RemoteSourceConfigService(
            fetchRemote = { throw java.io.IOException("no network") },
            cacheFile = File(dir, "c.json"), bundled = bundled,
        )
        assertFalse(svc.refresh())
        assertEquals("a", svc.active.sources[0].id)
        assertTrue(svc.lastRefreshError!!.contains("IOException"))
    }

    @Test
    fun `malformed remote config is rejected`(@TempDir dir: File) = runTest {
        val svc = RemoteSourceConfigService(
            fetchRemote = { """{"version":9,"sources":[{"id":"x","name":"X","domains":["http://insecure.example"],"engine":"madara"}]}""" },
            cacheFile = File(dir, "c.json"), bundled = bundled,
        )
        assertFalse(svc.refresh())
        assertEquals("a", svc.active.sources[0].id)
    }
}
