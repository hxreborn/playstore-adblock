package eu.hxreborn.gplayadblock.hook

/**
 * Tells links that only open a store tab from links that open a page on top of it.
 *
 * A link to an app opens its details as a sheet, so the tab underneath has to wait for the sheet
 * (see [ExternalRecovery]). A link to the store root opens no sheet: nothing would ever trigger
 * the recovery, and a hidden tab would stay on screen without its navigation bar. Such a link
 * has to behave like a launcher launch.
 */
internal object StoreLink {
    private val TAB_ROOT_PATHS = setOf("/store", "/store/apps", "/store/games", "/store/books")

    fun opensTabRoot(
        scheme: String?,
        host: String?,
        path: String?,
        hasQuery: Boolean,
    ): Boolean =
        !hasQuery &&
            (
                scheme.equals(
                    "https",
                    ignoreCase = true,
                ) || scheme.equals("http", ignoreCase = true)
            ) &&
            host.equals("play.google.com", ignoreCase = true) &&
            path?.trimEnd('/') in TAB_ROOT_PATHS
}
