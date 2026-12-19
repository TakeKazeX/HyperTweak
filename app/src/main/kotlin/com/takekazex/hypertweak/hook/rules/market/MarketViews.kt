package com.takekazex.hypertweak.hook.rules.market

import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.widget.TextSwitcher
import android.widget.TextView
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.MarketSettingsKeys as Keys
import java.util.WeakHashMap

/** Main-thread state. Keep host data only until the setting or generation is retired. */
internal class MarketViews {
    val home = MarketHome()
    private var homeEnabled = false
    private var search: Class<*>? = null
    private var card: Class<*>? = null
    private val cards = WeakHashMap<View, Int>()
    private val words = WeakHashMap<TextSwitcher, Words>()

    private class Words(val items: List<*>, val labels: List<*>, val text: CharSequence)

    fun register(descriptor: String, type: Class<*>) {
        if (descriptor == MarketTargets.HOT_WORDS) search = type else card = type
    }

    fun apply(view: View, enabled: Set<String>, rebound: Boolean = false) {
        if (card?.isInstance(view) == true && Keys.KEY_MARKET_MINE in enabled) {
            // checkShown has just applied the host's visibility. Leave its return value intact.
            if (view.visibility != View.GONE) {
                cards[view] = view.visibility
                view.visibility = View.GONE
            } else if (rebound) cards.remove(view)
        } else if (search?.isInstance(view) == true && Keys.KEY_MARKET_HOME in enabled && view is TextSwitcher) {
            val data = HostAccess.requireDeclaredField(view.javaClass, "mData", accessible = true)
            val items = data.get(view) as? List<*> ?: return
            val labels = HostAccess.invoke(view, "getTextList") as? MutableList<*> ?: return
            val current = view.currentView as? TextView ?: return
            val stop = requireNotNull(HostAccess.method(view, "stop"))
            val snapshot = Words(items, labels.toList(), words[view]?.text ?: current.text.toString())
            stop.invoke(view)
            words[view] = snapshot
            // Click arguments and impressions read mData; focus restarts the separate label list.
            data.set(view, null)
            labels.clear()
            for (i in 0 until view.childCount) {
                (view.getChildAt(i) as? TextView)?.apply {
                    clearAnimation()
                    text = context.getString(android.R.string.search_go)
                }
            }
        }
    }

    fun refresh(enabled: Set<String>) {
        if (Keys.KEY_MARKET_HOME !in enabled) restoreWords()
        if (Keys.KEY_MARKET_MINE !in enabled) restoreCards()
        val hideHome = home.installed && Keys.KEY_MARKET_HOME in enabled
        val refreshHome = hideHome && !homeEnabled
        if (homeEnabled && !hideHome) home.restore()
        homeEnabled = hideHome
        fun visit(view: View) {
            if (refreshHome) home.visit(view)
            if (search?.isInstance(view) == true || card?.isInstance(view) == true) {
                HookFailurePolicy.open("Market", "refresh view", Unit) { apply(view, enabled) }
            } else if (view is ViewGroup) {
                for (i in 0 until view.childCount) visit(view.getChildAt(i))
            }
        }
        HookFailurePolicy.open("Market", "living windows", Unit) {
            WindowInspector.getGlobalWindowViews().forEach(::visit)
        }
        if (refreshHome) home.rebind()
    }

    private fun restoreWords() {
        words.forEach { (view, saved) ->
            HookFailurePolicy.open("Market", "restore search", Unit) {
                HostAccess.requireDeclaredField(view.javaClass, "mData", accessible = true).set(view, saved.items)
                requireNotNull(HostAccess.method(view, "setTextList", List::class.java)).invoke(view, saved.labels)
                (view.currentView as? TextView)?.text = saved.text
                if (view.hasWindowFocus()) HostAccess.invoke(view, "start")
            }
        }
        words.clear()
    }

    private fun restoreCards() {
        cards.forEach { (view, visibility) -> view.visibility = visibility }
        cards.clear()
    }

    fun restore() {
        home.reset()
        homeEnabled = false
        restoreWords()
        restoreCards()
        search = null
        card = null
    }
}
