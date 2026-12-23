package com.reelguard.core.detection

import org.junit.Assert.assertEquals
import org.junit.Test

class InstagramClassifierTest {
    private val classifier = InstagramClassifier()

    private fun tab(id: String, selected: Boolean = false) =
        NodeFact(id, visible = true, selected = selected, widthFraction = 0.2f, heightFraction = 0.07f)

    private fun view(id: String, width: Float = 1f, height: Float = 0.9f, visible: Boolean = true) =
        NodeFact(id, visible = visible, widthFraction = width, heightFraction = height)

    private fun tabs(selected: String?) =
        listOf("feed_tab", "clips_tab", "direct_tab", "search_tab", "profile_tab").map { tab(it, it == selected) }

    private fun player() = view(InstagramIds.REELS_PLAYER)

    @Test
    fun reelsTabWithPlayerIsReels() {
        assertEquals(
            Classification.Reels(fromReelsTab = true),
            classifier.classify(tabs("clips_tab") + player()),
        )
    }

    @Test
    fun coldStartOnReelsWithNoSelectedTabStillCountsAsReelsTab() {
        assertEquals(
            Classification.Reels(fromReelsTab = true),
            classifier.classify(tabs(null) + player()),
        )
    }

    @Test
    fun reelOpenedFromMessagesIsTheViewerNotTheTab() {
        // The full-screen viewer opened from a DM shows a reply box whose id contains "reel_viewer".
        val facts = listOf(player(), view("reel_viewer_message_composer", height = 0.08f))
        assertEquals(Classification.Reels(fromReelsTab = false), classifier.classify(facts))
    }

    @Test
    fun reelOpenedFromFeedWhileHomeTabSelectedIsViewer() {
        assertEquals(
            Classification.Reels(fromReelsTab = false),
            classifier.classify(tabs("feed_tab") + player()),
        )
    }

    @Test
    fun storiesAreNeverReels() {
        val facts = listOf(view("reel_viewer_root"), view("reel_viewer_title", height = 0.05f))
        assertEquals(Classification.NotReels(Section.STORIES), classifier.classify(facts))
    }

    @Test
    fun homeFeedIsNotReels() {
        val facts = tabs("feed_tab") + view("main_feed_action_bar", height = 0.07f)
        assertEquals(Classification.NotReels(Section.HOME), classifier.classify(facts))
    }

    @Test
    fun homeFeedOnColdStartIsNotReels() {
        val facts = tabs(null) + view("row_feed_photo_profile_imageview", width = 0.1f, height = 0.05f)
        assertEquals(Classification.NotReels(Section.HOME), classifier.classify(facts))
    }

    @Test
    fun directMessagesSearchExploreAndProfileAreNotReels() {
        assertEquals(
            Classification.NotReels(Section.DIRECT),
            classifier.classify(listOf(view("row_thread_composer_edittext", height = 0.07f))),
        )
        assertEquals(
            Classification.NotReels(Section.DIRECT),
            classifier.classify(tabs("direct_tab")),
        )
        assertEquals(
            Classification.NotReels(Section.SEARCH),
            classifier.classify(tabs("search_tab") + view("explore_action_bar", height = 0.07f)),
        )
        assertEquals(
            Classification.NotReels(Section.PROFILE),
            classifier.classify(tabs("profile_tab") + view("profile_header_container", height = 0.3f)),
        )
    }

    @Test
    fun profileOpenedFromWithinReelsTabIsNotReels() {
        val facts = tabs("clips_tab") + view("profile_header_container", height = 0.3f)
        assertEquals(Classification.NotReels(Section.PROFILE), classifier.classify(facts))
    }

    @Test
    fun preloadedOffScreenPlayerDoesNotCount() {
        val facts = tabs("feed_tab") + view(InstagramIds.REELS_PLAYER, width = 0f, height = 0f)
        assertEquals(Classification.NotReels(Section.HOME), classifier.classify(facts))
    }

    @Test
    fun invisiblePlayerDoesNotCount() {
        val facts = tabs("feed_tab") + view(InstagramIds.REELS_PLAYER, visible = false)
        assertEquals(Classification.NotReels(Section.HOME), classifier.classify(facts))
    }

    @Test
    fun halfSwipedPlayerDoesNotCount() {
        val facts = tabs("feed_tab") + view(InstagramIds.REELS_PLAYER, width = 0.45f)
        assertEquals(Classification.NotReels(Section.HOME), classifier.classify(facts))
    }

    @Test
    fun selectedReelsTabWithoutRecognisablePlayerIsUncertain() {
        assertEquals(
            Classification.Uncertain(UncertainReason.PLAYER_NOT_RECOGNIZED),
            classifier.classify(tabs("clips_tab")),
        )
    }

    @Test
    fun unknownScreenIsUncertain() {
        assertEquals(
            Classification.Uncertain(UncertainReason.SCREEN_NOT_RECOGNIZED),
            classifier.classify(emptyList()),
        )
    }
}
