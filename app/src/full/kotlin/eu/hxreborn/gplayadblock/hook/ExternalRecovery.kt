package eu.hxreborn.gplayadblock.hook

/**
 * Tab recovery after Play Store was opened by an external link, free of Android so it can be
 * unit tested.
 *
 * A link opens the app details as a sheet in a separate activity on top of the main one, which
 * Play Store resets to its home tab. The main activity stays visible behind the sheet, so the
 * switch runs as soon as the sheet is in front ([takeUnderOverlay]); a link without a sheet is
 * recovered when the main activity is resumed again ([takeRecovery]). It never re-selects the
 * current tab: that pops the tab to its root.
 *
 * Every link gets its own generation. A plan carries the generation it was requested for and is
 * accepted only while that link is still the current one, so a plan from a link that a launcher
 * launch or a newer link replaced never runs. All state changes happen under one lock, so
 * cancellation and planning cannot interleave.
 */
internal class ExternalRecovery {
    private var generation = 0
    private var linkActive = false
    private var requested = false
    private var pendingIndex = NONE
    private var overlaySeen = false
    private var selectedIndex = NONE

    // The tab a switch behind the sheet was issued for and that no model has reported yet.
    private var switchingTo = NONE
    private var lastSwitch = NONE
    private var lastSwitchAt = 0L

    // The main activity is resumed after the overlay closed and no overlay has shown since.
    private var mainReturned = false

    // An activity other than the main one (the details sheet) is resumed in front of it.
    private var overlayShowing = false

    /** An external link arrived: forget earlier state and allow one recovery request. */
    @Synchronized
    fun onExternalLink() {
        generation++
        linkActive = true
        requested = true
        pendingIndex = NONE
        overlaySeen = false
        mainReturned = false
        switchingTo = NONE
        lastSwitch = NONE
    }

    /** A launcher launch supersedes any recovery. */
    @Synchronized
    fun onLauncherLaunch() {
        generation++
        linkActive = false
        requested = false
        pendingIndex = NONE
        overlaySeen = false
        mainReturned = false
        switchingTo = NONE
        lastSwitch = NONE
    }

    /**
     * Once per external link: the token of the link whose first navigation model may plan
     * recovery, or null when no request is outstanding.
     */
    @Synchronized
    fun consumeRequest(): Int? {
        if (!requested) return null
        requested = false
        return generation
    }

    /**
     * Records the tab to recover for the link identified by [token]. Returns true when the main
     * activity already came back after the overlay: the navigation model was built late, so
     * [takeRecovery] has to run now because no further resume will trigger it. A plan for a link
     * that has since been replaced is dropped.
     */
    @Synchronized
    fun plan(
        index: Int,
        token: Int,
    ): Boolean {
        if (!linkActive || token != generation) return false
        pendingIndex = index
        return mainReturned
    }

    /**
     * True while the details sheet opened by the current link is in front of the main activity:
     * navigation models built then belong to the link, however long they took.
     */
    @Synchronized
    fun protectsNavigation(): Boolean = linkActive && overlayShowing

    /** Records the tab the latest navigation model reports as selected. */
    @Synchronized
    fun onSelected(index: Int) {
        selectedIndex = index
        if (index == switchingTo) switchingTo = NONE
    }

    /**
     * Called for every resumed activity. Returns true when the main activity comes back after an
     * overlay (the details sheet), which is the moment to run [takeRecovery].
     */
    @Synchronized
    fun onActivityResumed(isMainActivity: Boolean): Boolean {
        overlayShowing = !isMainActivity
        if (!isMainActivity) {
            overlaySeen = true
            mainReturned = false
            return false
        }
        val returned = overlaySeen
        overlaySeen = false
        if (returned) mainReturned = true
        return returned
    }

    /**
     * Plans [index] because a model of the current link reports a hidden tab as selected: Play
     * Store reset the main activity to it. Unlike [plan] this needs no token, a reset can come
     * with any model of the link. Returns true when [takeRecovery] has to run now, as in [plan].
     */
    @Synchronized
    fun planForHiddenTab(index: Int): Boolean {
        if (!linkActive) return false
        pendingIndex = index
        return mainReturned
    }

    /**
     * The tab index to switch to behind the details sheet that is in front at [now] (a monotonic
     * time in milliseconds), or null when no sheet of the current link shows, nothing is planned,
     * that tab is already selected or Play Store has not selected a tab yet: it is still
     * resetting then, and a switch breaks the sheet.
     *
     * A switch is issued once until a navigation model reports it, and not again right after:
     * models built before it still name the old tab, and selecting the new tab a second time
     * would open its root page over the sheet. The plan is kept, so [takeRecovery] still runs it
     * if the hidden tab is selected when the sheet closes.
     */
    @Synchronized
    fun takeUnderOverlay(now: Long): Int? {
        val index = pendingIndex
        if (index == NONE || !linkActive || !overlayShowing) return null
        if (selectedIndex < 0 || index == selectedIndex || index == switchingTo) return null
        if (index == lastSwitch && now - lastSwitchAt < REPEAT_GUARD_MILLIS) return null
        switchingTo = index
        lastSwitch = index
        lastSwitchAt = now
        return index
    }

    /**
     * The switch to [index] that [takeUnderOverlay] issued did not happen. The plan is kept and
     * the tab no longer counts as being switched to, so [takeRecovery] can still select it.
     */
    @Synchronized
    fun onSwitchFailed(index: Int) {
        if (index == switchingTo) switchingTo = NONE
        if (index == lastSwitch) lastSwitch = NONE
    }

    /**
     * The tab index to switch to now, or null when nothing is pending, it is already selected, or
     * an overlay came back in front meanwhile (the plan then waits for the next main resume).
     */
    @Synchronized
    fun takeRecovery(): Int? {
        if (overlayShowing) return null
        val index = pendingIndex
        pendingIndex = NONE
        // A switch behind the sheet may still be on its way: do not select the tab twice.
        val switching = index == switchingTo
        switchingTo = NONE
        if (index == NONE || selectedIndex == index || switching) return null
        return index
    }

    private companion object {
        const val NONE = Int.MIN_VALUE
        const val REPEAT_GUARD_MILLIS = 500L
    }
}
