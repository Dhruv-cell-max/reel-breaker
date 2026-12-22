package com.instagram.android

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Screens: home, reels, search, direct, profile (tab screens), plus viewer (a shared Reel opened
 * full screen) and story. Pass `--es screen <name>` to jump to one.
 */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var screen = "home"
    private var previous = "home"
    private var frame = 0
    private var ticker: TextView? = null

    private val animate = object : Runnable {
        override fun run() {
            // Real Reels keep changing the screen; so does this.
            ticker?.text = "frame ${frame++}"
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        show(intent.getStringExtra("screen") ?: "home")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        show(intent.getStringExtra("screen") ?: screen)
    }

    override fun onResume() {
        super.onResume()
        handler.post(animate)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(animate)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (screen == "viewer" || screen == "story") show(previous) else super.onBackPressed()
    }

    private fun show(name: String) {
        if (screen != "viewer" && screen != "story") previous = screen
        screen = name
        ticker = null
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(Color.WHITE)
        }
        val content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        when (name) {
            "reels" -> content.addView(player(), MATCH_PARENT, MATCH_PARENT)
            "viewer" -> content.addView(player(), MATCH_PARENT, MATCH_PARENT)
            "story" -> content.addView(labelled(R.id.reel_viewer_root, "Story"), MATCH_PARENT, MATCH_PARENT)
            "direct" -> content.addView(direct(), MATCH_PARENT, MATCH_PARENT)
            "search" -> content.addView(labelled(R.id.explore_action_bar, "Explore"), MATCH_PARENT, WRAP_CONTENT)
            "profile" -> content.addView(profile(), MATCH_PARENT, MATCH_PARENT)
            else -> content.addView(labelled(R.id.main_feed_action_bar, "Home feed"), MATCH_PARENT, WRAP_CONTENT)
        }
        if (name != "viewer" && name != "story") root.addView(tabBar(name), MATCH_PARENT, WRAP_CONTENT)
        setContentView(root)
    }

    private fun player(): View = FrameLayout(this).apply {
        id = R.id.clips_viewer_view_pager
        setBackgroundColor(Color.BLACK)
        val label = TextView(this@MainActivity).apply {
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        ticker = label
        addView(label, MATCH_PARENT, MATCH_PARENT)
    }

    private fun direct(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(labelled(R.id.direct_thread_header, "A friend"), MATCH_PARENT, WRAP_CONTENT)
        addView(button(R.id.open_shared_reel, "Open shared reel") { show("viewer") })
        addView(EditText(this@MainActivity).apply { id = R.id.row_thread_composer_edittext })
    }

    private fun profile(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(labelled(R.id.profile_header_container, "Profile"), MATCH_PARENT, WRAP_CONTENT)
        addView(button(R.id.open_story, "Watch story") { show("story") })
    }

    private fun labelled(viewId: Int, text: String) = TextView(this).apply {
        id = viewId
        this.text = text
        textSize = 20f
        setTextColor(Color.BLACK)
        setPadding(48, 48, 48, 48)
    }

    private fun button(viewId: Int, text: String, action: () -> Unit) = Button(this).apply {
        id = viewId
        this.text = text
        setOnClickListener { action() }
    }

    private fun tabBar(selected: String): View = LinearLayout(this).apply {
        id = R.id.tab_bar
        orientation = LinearLayout.HORIZONTAL
        listOf(
            Triple(R.id.feed_tab, "home", "Home"),
            Triple(R.id.search_tab, "search", "Search"),
            Triple(R.id.clips_tab, "reels", "Reels"),
            Triple(R.id.direct_tab, "direct", "Messages"),
            Triple(R.id.profile_tab, "profile", "Profile"),
        ).forEach { (viewId, target, label) ->
            val tab = TextView(this@MainActivity).apply {
                id = viewId
                text = label
                gravity = Gravity.CENTER
                isClickable = true
                isSelected = target == selected
                setTextColor(if (target == selected) Color.BLACK else Color.GRAY)
                setPadding(0, 40, 0, 40)
                setOnClickListener { show(target) }
            }
            addView(tab, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
    }
}
