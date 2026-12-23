package com.reelguard.app.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Rect
import android.os.PowerManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.reelguard.app.tracking.ScreenSnapshot
import com.reelguard.core.detection.Classification
import com.reelguard.core.detection.InstagramClassifier
import com.reelguard.core.detection.InstagramIds
import com.reelguard.core.detection.NodeFact
import com.reelguard.core.tracking.Screen

/** An upper bound on the elements visited when all names are recorded. */
private const val MAX_NODES = 2_000

/**
 * Finds out what is in front. Only the package name of the front window is checked for other
 * apps; for Instagram, only the presence, size and selection of named views. No text is read.
 */
class InstagramScreenReader(private val service: AccessibilityService) {
    private val power = service.getSystemService(PowerManager::class.java)
    private val keyguard = service.getSystemService(KeyguardManager::class.java)
    private val classifier = InstagramClassifier()

    /** @param allNames also list every named element, while the user is troubleshooting. */
    fun read(allNames: Boolean = false): ScreenSnapshot {
        if (!power.isInteractive || keyguard.isKeyguardLocked) return ScreenSnapshot(Screen.SCREEN_OFF)
        val root = frontRoot() ?: return ScreenSnapshot(Screen.NOT_INSTAGRAM)
        if (root.packageName?.toString() != InstagramIds.PACKAGE) return ScreenSnapshot(Screen.NOT_INSTAGRAM)

        val window = Rect().also { root.getBoundsInScreen(it) }
        val facts = InstagramIds.ALL.flatMap { id -> find(root, id).map { it.toFact(id, window) } }
        val classification = classifier.classify(facts)
        val screen = when (classification) {
            is Classification.Reels -> if (classification.fromReelsTab) Screen.REELS_TAB else Screen.REELS_VIEWER
            is Classification.NotReels -> Screen.INSTAGRAM_OTHER
            is Classification.Uncertain -> Screen.INSTAGRAM_UNCERTAIN
        }
        val layout = if (allNames) namedElements(root, window) else null
        return ScreenSnapshot(screen, classification, facts, layout)
    }

    /** Each element name on screen once, at its largest. Names, selection and size: never text. */
    private fun namedElements(root: AccessibilityNodeInfo, window: Rect): List<NodeFact> {
        val prefix = "${InstagramIds.PACKAGE}:id/"
        val found = sortedMapOf<String, NodeFact>()
        val pending = ArrayDeque(listOf(root))
        var visited = 0
        while (pending.isNotEmpty() && visited++ < MAX_NODES) {
            val node = pending.removeFirst()
            val name = node.viewIdResourceName
            if (name != null && name.startsWith(prefix) && node.isVisibleToUser) {
                val fact = node.toFact(name.removePrefix(prefix), window)
                val known = found[fact.id]
                val largest = if (known == null || fact.area > known.area) fact else known
                found[fact.id] = largest.copy(selected = fact.selected || known?.selected == true)
            }
            for (index in 0 until node.childCount) node.getChild(index)?.let(pending::add)
        }
        return found.values.toList()
    }

    private val NodeFact.area: Float get() = widthFraction * heightFraction

    /** Instagram's home tab, if it is on screen. */
    fun homeTab(): AccessibilityNodeInfo? {
        val root = frontRoot()?.takeIf { it.packageName?.toString() == InstagramIds.PACKAGE } ?: return null
        return find(root, InstagramIds.TAB_HOME).firstOrNull { it.isVisibleToUser }
    }

    /**
     * The root of the app window the user is looking at. ReelGuard's own overlay is not an
     * application window, so Instagram underneath it is still found.
     */
    private fun frontRoot(): AccessibilityNodeInfo? {
        val windows = service.windows.sortedByDescending { it.layer }
        if (windows.isEmpty()) return service.rootInActiveWindow
        if (windows.any { it.coversScreenAsSystemWindow() }) return null
        val apps = windows.filter {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode
        }
        val front = apps.firstOrNull { it.isFocused || it.isActive } ?: apps.firstOrNull()
        return front?.root
    }

    /** The notification shade or power menu hides whatever is behind it. */
    private fun AccessibilityWindowInfo.coversScreenAsSystemWindow(): Boolean {
        if (type != AccessibilityWindowInfo.TYPE_SYSTEM || !(isFocused || isActive)) return false
        val bounds = Rect().also { getBoundsInScreen(it) }
        return bounds.height() > service.resources.displayMetrics.heightPixels / 2
    }

    private fun find(root: AccessibilityNodeInfo, id: String): List<AccessibilityNodeInfo> =
        root.findAccessibilityNodeInfosByViewId("${InstagramIds.PACKAGE}:id/$id").orEmpty()

    private fun AccessibilityNodeInfo.toFact(id: String, window: Rect): NodeFact {
        val bounds = Rect().also { getBoundsInScreen(it) }
        val onScreen = bounds.intersect(window)
        return NodeFact(
            id = id,
            visible = isVisibleToUser,
            selected = isSelected,
            widthFraction = if (onScreen && window.width() > 0) bounds.width().toFloat() / window.width() else 0f,
            heightFraction = if (onScreen && window.height() > 0) bounds.height().toFloat() / window.height() else 0f,
        )
    }
}
