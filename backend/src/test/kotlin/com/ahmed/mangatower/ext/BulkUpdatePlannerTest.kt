package com.ahmed.mangatower.ext

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BulkUpdatePlannerTest {

    private fun entry(packageName: String, versionCode: Int, warning: ContentWarning = ContentWarning.SAFE) =
        ExtensionEntry(
            packageName = packageName,
            name = packageName.substringAfterLast('.'),
            versionCode = versionCode,
            versionName = "1.6.$versionCode",
            extensionLib = "1.6",
            contentWarning = warning,
            apkUrl = "https://example.test/$packageName.apk",
            jarUrl = "https://example.test/$packageName.jar",
            iconUrl = null,
            sources = listOf(ExtensionSourceMeta("1", "S", "ar", "https://example.test")),
        )

    private fun indexOf(vararg entries: ExtensionEntry) = ExtensionIndex("key", entries.toList())

    @Test
    fun `all outdated installed extensions land in ONE batch`() {
        val index = indexOf(entry("pkg.a", 106002), entry("pkg.b", 106005), entry("pkg.c", 106001))
        val installed = listOf(
            InstalledExtension("pkg.a", 106001),
            InstalledExtension("pkg.b", 106000),
            InstalledExtension("pkg.c", 106000),
        )
        val batch = BulkUpdatePlanner.plan(installed, index)
        assertTrue(batch.hasUpdates)
        assertEquals(3, batch.count)
        assertEquals(setOf("pkg.a", "pkg.b", "pkg.c"), batch.updates.map { it.packageName }.toSet())
        val a = batch.updates.first { it.packageName == "pkg.a" }
        assertEquals(106002, a.targetVersionCode)
        assertEquals("https://example.test/pkg.a.apk", a.apkUrl)
    }

    @Test
    fun `none outdated gives an empty batch`() {
        val index = indexOf(entry("pkg.a", 106002))
        val batch = BulkUpdatePlanner.plan(listOf(InstalledExtension("pkg.a", 106002)), index)
        assertFalse(batch.hasUpdates)
        assertEquals(0, batch.count)
        assertTrue(batch.updates.isEmpty())
    }

    @Test
    fun `installed newer than index is not downgraded into the batch`() {
        val index = indexOf(entry("pkg.a", 106002))
        val batch = BulkUpdatePlanner.plan(listOf(InstalledExtension("pkg.a", 106010)), index)
        assertTrue(batch.updates.isEmpty())
    }

    @Test
    fun `installed package missing from the index is ignored`() {
        val index = indexOf(entry("pkg.a", 106002))
        val batch = BulkUpdatePlanner.plan(
            listOf(InstalledExtension("pkg.ghost", 1), InstalledExtension("pkg.a", 106002)),
            index,
        )
        assertTrue(batch.updates.isEmpty())
    }

    @Test
    fun `entries outside the safe arabic pool never join the batch`() {
        val index = indexOf(
            entry("pkg.nsfw", 106009, ContentWarning.NSFW),
            entry("pkg.mixed", 106009, ContentWarning.MIXED),
        )
        val batch = BulkUpdatePlanner.plan(
            listOf(InstalledExtension("pkg.nsfw", 1), InstalledExtension("pkg.mixed", 1)),
            index,
        )
        assertTrue(batch.updates.isEmpty())
    }
}
