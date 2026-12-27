package eu.hxreborn.gplayadblock.full

import eu.hxreborn.gplayadblock.settings.prefs.FilterSettings
import eu.hxreborn.gplayadblock.settings.prefs.FilterSwitch
import eu.hxreborn.gplayadblock.settings.prefs.StartTab

enum class OptionalGroup(
    val label: String,
) {
    ACCOUNT_MENU("account-menu"),
    AI_PLAN("ai-plan"),
    MANAGE_APPS("manage-apps"),
    PERSISTENT_NAV("persistent-nav"),
    SELF_UPDATE("self-update"),
    AUTO_UPDATE_CARD("auto-update-card"),
    SEARCH_ORDER("search-order"),
    SEARCH_ROOT("search-root"),
    SEARCH_SORT_CHIP("search-sort-chip"),
    INSTALL_SESSION_QUEUE("install-session-queue"),
    ;

    companion object {
        fun requiredBy(
            settings: FilterSettings,
            searchSortAvailable: Boolean = true,
        ): Set<OptionalGroup> =
            buildSet {
                add(INSTALL_SESSION_QUEUE)
                settings.enabled.forEach { filter ->
                    when (filter) {
                        FilterSwitch.HIDE_LIVE_OPS,
                        FilterSwitch.HIDE_PRE_REGISTRATION_GAMES,
                        FilterSwitch.HIDE_SEARCH_PROMOTIONS,
                        FilterSwitch.HIDE_SHORTS_AND_DRAMAS,
                        FilterSwitch.HIDE_DEVICE_DEALS,
                        FilterSwitch.HIDE_WEBCOMIC_PREVIEWS,
                        FilterSwitch.HIDE_MANGA_PREVIEWS,
                        FilterSwitch.HIDE_MOVIES_AND_TV,
                        FilterSwitch.HIDE_SPORTS_SHELVES,
                        FilterSwitch.HIDE_CONTENT_FROM_APPS,
                        -> {
                            return@forEach
                        }

                        FilterSwitch.SORT_SEARCH_RESULTS -> {
                            if (searchSortAvailable) {
                                add(SEARCH_ORDER)
                                add(SEARCH_ROOT)
                                add(SEARCH_SORT_CHIP)
                            }
                        }

                        FilterSwitch.SUPPRESS_NOTIFICATION_BADGE,
                        FilterSwitch.HIDE_HELP,
                        FilterSwitch.HIDE_PERSONALIZATION,
                        FilterSwitch.HIDE_PLAY_POINTS_REMINDER,
                        FilterSwitch.HIDE_NOTIFICATIONS,
                        FilterSwitch.HIDE_PAYMENTS_AND_SUBSCRIPTIONS,
                        FilterSwitch.HIDE_EXPERIMENTAL_FEATURES,
                        FilterSwitch.HIDE_LIBRARY,
                        FilterSwitch.HIDE_PLAY_PASS,
                        -> {
                            add(ACCOUNT_MENU)
                        }

                        FilterSwitch.HIDE_AI_PLAN -> {
                            add(AI_PLAN)
                        }

                        FilterSwitch.HIDE_PLAY_PROTECT -> {
                            add(ACCOUNT_MENU)
                            add(MANAGE_APPS)
                        }

                        FilterSwitch.HIDE_DEVICE_SYNC,
                        FilterSwitch.HIDE_RATINGS_AND_REVIEWS,
                        FilterSwitch.HIDE_CONTRIBUTIONS,
                        -> {
                            add(MANAGE_APPS)
                        }

                        FilterSwitch.HIDE_GAMES_TAB,
                        FilterSwitch.HIDE_APPS_TAB,
                        FilterSwitch.HIDE_BOOKS_TAB,
                        FilterSwitch.HIDE_YOU_TAB,
                        -> {
                            add(PERSISTENT_NAV)
                        }

                        FilterSwitch.MINIMAL_SEARCH_HOME -> {
                            add(MANAGE_APPS)
                            add(PERSISTENT_NAV)
                        }

                        FilterSwitch.BLOCK_STORE_SELF_UPDATES -> {
                            add(SELF_UPDATE)
                        }

                        FilterSwitch.HIDE_AUTO_UPDATE_CARD -> {
                            add(AUTO_UPDATE_CARD)
                        }
                    }
                }
                if (settings.startTab != StartTab.UNCHANGED) add(PERSISTENT_NAV)
            }
    }
}
