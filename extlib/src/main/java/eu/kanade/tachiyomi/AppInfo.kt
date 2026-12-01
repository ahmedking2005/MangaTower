package eu.kanade.tachiyomi

/**
 * Host application info exposed to extensions (extensions-lib 1.6).
 * The host app sets [hostVersionCode]/[hostVersionName] at startup;
 * extensions may use them for User-Agent decoration only.
 */
object AppInfo {

    @Volatile
    var hostVersionCode: Int = 0

    @Volatile
    var hostVersionName: String = ""

    fun getVersionCode(): Int = hostVersionCode

    fun getVersionName(): String = hostVersionName
}
