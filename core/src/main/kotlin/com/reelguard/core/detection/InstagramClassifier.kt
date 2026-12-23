package com.reelguard.core.detection

/**
 * Structural facts about one Instagram view, identified by its resource entry name.
 *
 * This is deliberately the only information the detector receives: no text, no content
 * descriptions, nothing a person typed or anyone posted.
 *
 * @param widthFraction visible on-screen width divided by the window width (0..1)
 * @param heightFraction visible on-screen height divided by the window height (0..1)
 */
data class NodeFact(
    val id: String,
    val visible: Boolean,
    val selected: Boolean = false,
    val widthFraction: Float = 0f,
    val heightFraction: Float = 0f,
)

enum class Section { HOME, SEARCH, DIRECT, PROFILE, STORIES, CREATE, OTHER }

enum class UncertainReason {
    /** The Reels tab is selected, but the Reels player could not be found (layout may have changed). */
    PLAYER_NOT_RECOGNIZED,

    /** Nothing on screen matched anything ReelGuard knows about. */
    SCREEN_NOT_RECOGNIZED,
}

sealed interface Classification {
    /** The full-screen Reels player is on screen. */
    data class Reels(val fromReelsTab: Boolean) : Classification

    /** A positively identified non-Reels area of Instagram. */
    data class NotReels(val section: Section) : Classification

    /** Reels cannot be ruled in or out; ReelGuard must not count this time. */
    data class Uncertain(val reason: UncertainReason) : Classification
}

/**
 * Instagram's internal view names. Reels are called "clips" inside Instagram, while
 * "reel_viewer"/"reel_tray" are **Stories** and must never be treated as Reels.
 *
 * Only [REELS_PLAYER] can ever cause time to be counted. The other names are used to
 * recognise non-Reels screens and to diagnose when detection stops working.
 */
object InstagramIds {
    const val PACKAGE = "com.instagram.android"

    const val REELS_PLAYER = "clips_viewer_view_pager"

    const val TAB_BAR = "tab_bar"
    const val TAB_HOME = "feed_tab"
    const val TAB_REELS = "clips_tab"
    const val TAB_DIRECT = "direct_tab"
    const val TAB_SEARCH = "search_tab"
    const val TAB_PROFILE = "profile_tab"
    const val TAB_CREATE = "creation_tab"

    val TABS = listOf(TAB_HOME, TAB_REELS, TAB_DIRECT, TAB_SEARCH, TAB_PROFILE, TAB_CREATE)

    /** Views that positively identify a non-Reels screen. */
    val SECTION_MARKERS: Map<String, Section> = linkedMapOf(
        "direct_thread_header" to Section.DIRECT,
        "row_thread_composer_edittext" to Section.DIRECT,
        "inbox_refreshable_thread_list_recyclerview" to Section.DIRECT,
        "reel_viewer_root" to Section.STORIES,
        "reel_viewer_title" to Section.STORIES,
        "profile_header_container" to Section.PROFILE,
        "row_profile_header" to Section.PROFILE,
        "profile_tabs_container" to Section.PROFILE,
        "explore_action_bar" to Section.SEARCH,
        "action_bar_search_edit_text" to Section.SEARCH,
        "main_feed_action_bar" to Section.HOME,
        "row_feed_photo_profile_imageview" to Section.HOME,
        "quick_capture_root_container" to Section.CREATE,
    )

    /** Every id the accessibility service should look up. */
    val ALL: List<String> = listOf(REELS_PLAYER, TAB_BAR) + TABS + SECTION_MARKERS.keys
}

class InstagramClassifier(
    private val minPlayerWidthFraction: Float = 0.6f,
    private val minPlayerHeightFraction: Float = 0.55f,
) {
    fun classify(facts: List<NodeFact>): Classification {
        val visible = facts.filter { it.visible }

        // A preloaded or half-swiped-away player covers little of the screen and must not count.
        val playerOnScreen = visible.any {
            it.id == InstagramIds.REELS_PLAYER &&
                it.widthFraction >= minPlayerWidthFraction &&
                it.heightFraction >= minPlayerHeightFraction
        }

        val selectedTab = InstagramIds.TABS.firstOrNull { tab ->
            visible.any { it.id == tab && it.selected }
        }
        val anyTabVisible = visible.any { it.id in InstagramIds.TABS || it.id == InstagramIds.TAB_BAR }

        if (playerOnScreen) {
            // After a cold start no tab reports "selected"; a visible tab bar then implies the Reels tab.
            val fromReelsTab = selectedTab == InstagramIds.TAB_REELS || (selectedTab == null && anyTabVisible)
            return Classification.Reels(fromReelsTab)
        }

        val marker = InstagramIds.SECTION_MARKERS.entries
            .firstOrNull { (id, _) -> visible.any { it.id == id } }
            ?.value
        if (marker != null) return Classification.NotReels(marker)

        return when (selectedTab) {
            InstagramIds.TAB_REELS -> Classification.Uncertain(UncertainReason.PLAYER_NOT_RECOGNIZED)
            InstagramIds.TAB_HOME -> Classification.NotReels(Section.HOME)
            InstagramIds.TAB_DIRECT -> Classification.NotReels(Section.DIRECT)
            InstagramIds.TAB_SEARCH -> Classification.NotReels(Section.SEARCH)
            InstagramIds.TAB_PROFILE -> Classification.NotReels(Section.PROFILE)
            InstagramIds.TAB_CREATE -> Classification.NotReels(Section.CREATE)
            else ->
                if (anyTabVisible) Classification.NotReels(Section.OTHER)
                else Classification.Uncertain(UncertainReason.SCREEN_NOT_RECOGNIZED)
        }
    }
}
