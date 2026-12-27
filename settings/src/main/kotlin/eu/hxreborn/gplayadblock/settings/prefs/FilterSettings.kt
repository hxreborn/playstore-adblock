package eu.hxreborn.gplayadblock.settings.prefs

enum class FilterCategory {
    CONTENT,
    ACCOUNT_MENU,
    MANAGE_APPS,
    NAVIGATION,
    PLAY_STORE_UPDATES,
}

enum class MinimumRatings(
    val count: Int,
) {
    TEN(10),
    FIFTY(50),
    ONE_HUNDRED(100),
    FIVE_HUNDRED(500),
    ONE_THOUSAND(1_000),
}

enum class StartTab {
    UNCHANGED,
    GAMES,
    APPS,
    SEARCH,
    BOOKS,
    YOU,
}

/** Identifies a Play Store shelf by what the server sends for it. */
sealed interface ShelfMatch {
    /** A shelf of the given cluster type. */
    data class Cluster(
        val case: Int,
    ) : ShelfMatch

    /** A shelf whose server-log bytes contain any of the given ASCII markers. */
    data class ServerLog(
        val markers: Set<String>,
    ) : ShelfMatch {
        constructor(vararg markers: String) : this(markers.toSet())
    }
}

enum class FilterSwitch(
    val key: String,
    val category: FilterCategory,
    val hiddenTab: StartTab? = null,
    val shelf: ShelfMatch? = null,
) {
    HIDE_LIVE_OPS("hide_live_ops", FilterCategory.CONTENT),
    HIDE_PRE_REGISTRATION_GAMES("hide_pre_registration_games", FilterCategory.CONTENT),
    HIDE_SEARCH_PROMOTIONS("hide_search_promotions", FilterCategory.CONTENT),
    SORT_SEARCH_RESULTS("sort_search_results", FilterCategory.CONTENT),
    HIDE_SHORTS_AND_DRAMAS(
        "hide_shorts_and_dramas",
        FilterCategory.CONTENT,
        shelf = ShelfMatch.Cluster(216),
    ),
    HIDE_DEVICE_DEALS(
        "hide_device_deals",
        FilterCategory.CONTENT,
        // The home page serves the shelf as hardware_shop_cluster_<campaign>.
        shelf = ShelfMatch.ServerLog("hardware_shop_deals_cluster", "hardware_shop_cluster"),
    ),
    HIDE_WEBCOMIC_PREVIEWS(
        "hide_webcomic_previews",
        FilterCategory.CONTENT,
        shelf = ShelfMatch.ServerLog("COMIC_PRE_READ_WEBTOON"),
    ),
    HIDE_MANGA_PREVIEWS(
        "hide_manga_previews",
        FilterCategory.CONTENT,
        shelf = ShelfMatch.ServerLog("COMIC_PRE_READ_MANGA"),
    ),
    HIDE_MOVIES_AND_TV(
        "hide_movies_and_tv",
        FilterCategory.CONTENT,
        shelf = ShelfMatch.ServerLog("media_and_entertainment_engagement_content_cluster"),
    ),
    HIDE_SPORTS_SHELVES(
        "hide_sports_shelves",
        FilterCategory.CONTENT,
        shelf = ShelfMatch.ServerLog("apps_sports_cluster_"),
    ),
    HIDE_CONTENT_FROM_APPS(
        "hide_content_from_apps",
        FilterCategory.CONTENT,
        shelf = ShelfMatch.Cluster(145),
    ),
    SUPPRESS_NOTIFICATION_BADGE("suppress_notification_badge", FilterCategory.ACCOUNT_MENU),
    HIDE_HELP("hide_help", FilterCategory.ACCOUNT_MENU),
    HIDE_PERSONALIZATION("hide_personalization", FilterCategory.ACCOUNT_MENU),
    HIDE_PLAY_POINTS_REMINDER("hide_play_points_reminder", FilterCategory.ACCOUNT_MENU),
    HIDE_NOTIFICATIONS("hide_notifications", FilterCategory.ACCOUNT_MENU),
    HIDE_PAYMENTS_AND_SUBSCRIPTIONS("hide_payments_and_subscriptions", FilterCategory.ACCOUNT_MENU),
    HIDE_EXPERIMENTAL_FEATURES("hide_experimental_features", FilterCategory.ACCOUNT_MENU),
    HIDE_LIBRARY("hide_library", FilterCategory.ACCOUNT_MENU),
    HIDE_PLAY_PASS("hide_play_pass", FilterCategory.ACCOUNT_MENU),
    HIDE_AI_PLAN("hide_ai_plan", FilterCategory.ACCOUNT_MENU),
    HIDE_PLAY_PROTECT("hide_play_protect", FilterCategory.MANAGE_APPS),
    HIDE_DEVICE_SYNC("hide_device_sync", FilterCategory.MANAGE_APPS),
    HIDE_RATINGS_AND_REVIEWS("hide_ratings_and_reviews", FilterCategory.MANAGE_APPS),
    HIDE_CONTRIBUTIONS("hide_contributions", FilterCategory.MANAGE_APPS),
    HIDE_AUTO_UPDATE_CARD("hide_auto_update_card", FilterCategory.MANAGE_APPS),
    HIDE_GAMES_TAB("hide_games_tab", FilterCategory.NAVIGATION, StartTab.GAMES),
    HIDE_APPS_TAB("hide_apps_tab", FilterCategory.NAVIGATION, StartTab.APPS),
    HIDE_BOOKS_TAB("hide_books_tab", FilterCategory.NAVIGATION, StartTab.BOOKS),
    HIDE_YOU_TAB("hide_you_tab", FilterCategory.NAVIGATION, StartTab.YOU),
    MINIMAL_SEARCH_HOME("minimal_search_home", FilterCategory.NAVIGATION),
    BLOCK_STORE_SELF_UPDATES("block_store_self_updates", FilterCategory.PLAY_STORE_UPDATES),
}

data class FilterSettings(
    val enabled: Set<FilterSwitch> = emptySet(),
    val startTab: StartTab = StartTab.UNCHANGED,
    val minimumRatings: MinimumRatings = MinimumRatings.ONE_HUNDRED,
) {
    fun isOn(filter: FilterSwitch): Boolean = filter in enabled

    fun hiddenTabs(): Set<StartTab> = enabled.mapNotNullTo(mutableSetOf(), FilterSwitch::hiddenTab)

    fun with(
        filter: FilterSwitch,
        on: Boolean,
    ): FilterSettings {
        val switched = if (on) enabled + filter else enabled - filter
        val keptStartTab = if (on && filter.hiddenTab == startTab) StartTab.UNCHANGED else startTab
        return copy(enabled = switched, startTab = keptStartTab)
    }

    fun withStartTab(tab: StartTab): FilterSettings =
        if (tab in hiddenTabs()) this else copy(startTab = tab)

    fun changesStreamContent(other: FilterSettings): Boolean =
        FilterSwitch.entries.any { filter ->
            filter.category == FilterCategory.CONTENT &&
                filter != FilterSwitch.SORT_SEARCH_RESULTS &&
                isOn(filter) != other.isOn(filter)
        }
}
