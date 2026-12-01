package com.ahmed.mangatower.ext

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExtensionActivationTest {

    private fun bundled(pkg: String, vc: Int) = BundledExtension(
        packageName = pkg,
        versionCode = vc,
        assetFileName = "ext/$pkg.jar",
        sources = listOf(ExtensionSourceMeta("42", pkg, "ar", "https://example.test")),
    )

    @Test
    fun `bundled only resolves every bundled extension in declaration order`() {
        val active = ExtensionActivation.resolve(listOf(bundled("pkg.b", 2), bundled("pkg.a", 1)))
        assertEquals(listOf("pkg.b", "pkg.a"), active.map { it.packageName })
        assertTrue(active.all { it.origin == ExtensionOrigin.BUNDLED })
        assertEquals("ext/pkg.b.jar", active[0].fileName)
        assertEquals("42", active[0].sources.single().id)
    }

    @Test
    fun `strictly newer override wins over the bundled copy`() {
        val active = ExtensionActivation.resolve(
            bundled = listOf(bundled("pkg.a", 106001)),
            overrides = mapOf("pkg.a" to StoredOverride(106002, "updates/pkg-a.jar")),
        )
        val a = active.single()
        assertEquals(ExtensionOrigin.OVERRIDE, a.origin)
        assertEquals(106002, a.versionCode)
        assertEquals("updates/pkg-a.jar", a.fileName)
    }

    @Test
    fun `older or equal override is ignored`() {
        val older = ExtensionActivation.resolve(
            bundled = listOf(bundled("pkg.a", 106005)),
            overrides = mapOf("pkg.a" to StoredOverride(106002, "updates/pkg-a.jar")),
        ).single()
        assertEquals(ExtensionOrigin.BUNDLED, older.origin)
        assertEquals(106005, older.versionCode)

        val equal = ExtensionActivation.resolve(
            bundled = listOf(bundled("pkg.a", 106005)),
            overrides = mapOf("pkg.a" to StoredOverride(106005, "updates/pkg-a.jar")),
        ).single()
        assertEquals(ExtensionOrigin.BUNDLED, equal.origin)
    }

    @Test
    fun `disabled packages are excluded even with a newer override`() {
        val active = ExtensionActivation.resolve(
            bundled = listOf(bundled("pkg.a", 1), bundled("pkg.b", 1)),
            overrides = mapOf("pkg.a" to StoredOverride(99, "updates/pkg-a.jar")),
            disabled = setOf("pkg.a"),
        )
        assertEquals(listOf("pkg.b"), active.map { it.packageName })
    }

    @Test
    fun `override for a package that is not bundled is ignored`() {
        val active = ExtensionActivation.resolve(
            bundled = listOf(bundled("pkg.a", 1)),
            overrides = mapOf("pkg.ghost" to StoredOverride(99, "updates/ghost.jar")),
        )
        assertEquals(listOf("pkg.a"), active.map { it.packageName })
    }
}
