package com.takekazex.hypertweak.hook.rules.market

import android.view.View
import android.webkit.WebView
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import java.util.WeakHashMap

internal class MarketHome {
    private var fragment: Class<*>? = null
    private var recycler: Class<*>? = null
    private var web = false
    val installed get() = fragment != null || web
    private val styled = WeakHashMap<WebView, Boolean>()
    private val feeds = WeakHashMap<Any, Boolean>()

    fun register(descriptor: String, owner: Class<*>) {
        if (descriptor == MarketTargets.FEED) {
            fragment = owner
            recycler = HostAccess.method(owner, "getRecyclerView")?.returnType
        } else web = true
    }

    fun style(view: WebView, hide: Boolean) {
        if (!softwarePage(view.url)) return
        if (hide) styled[view] = true
        view.evaluateJavascript(if (hide) HIDE else SHOW, null)
    }

    fun visit(view: View) {
        if (web && view is WebView) style(view, true)
        if (recycler?.isInstance(view) != true) return
        val adapter = HostAccess.invoke(view, "getAdapter") ?: return
        val owner = HostAccess.invoke(adapter, "getINativeContext") ?: return
        if (fragment?.isInstance(owner) == true) feeds[owner] = true
    }

    fun rememberFeed(owner: Any) {
        feeds[owner] = true
    }

    // NativeFeedFragment keeps the full page before calling tryFilter for its adapter.
    fun rebind() {
        feeds.keys.toList().forEach { owner ->
            HookFailurePolicy.open("Market", "refresh home feed", Unit) {
                val source = HostAccess.invoke(owner, "getMComponentList") as? List<*> ?: return@open
                if (HostAccess.invoke(owner, "getView") == null) return@open
                HostAccess.method(owner, "setDataList", List::class.java)?.invoke(owner, ArrayList(source))
            }
        }
    }

    fun restore() {
        styled.keys.toList().forEach { view ->
            HookFailurePolicy.open("Market", "restore software banner", Unit) { style(view, false) }
        }
        styled.clear()
        rebind()
        feeds.clear()
    }

    fun reset() {
        restore()
        fragment = null
        recycler = null
        web = false
    }

    companion object {
        private const val SHOW = "document.getElementById('ht-market-software')?.remove()"
        private const val HIDE = """(() => {
            if (document.getElementById('ht-market-software')) return;
            const style = document.createElement('style');
            style.id = 'ht-market-software';
            style.textContent = '.software .carouselRecommend, .software .scrollbanner { display:none!important }';
            document.head.appendChild(style);
        })()"""

        fun softwarePage(url: String?): Boolean {
            if (url == null || !url.startsWith("file:///")) return false
            val page = url.substringBefore('#')
            return page.substringBefore('?').endsWith("/software.html") &&
                "ref_config=software_sub5" in page.substringAfter('?', "").split('&')
        }

        fun filter(list: List<*>, type: (Any) -> String?): List<*> =
            list.filterNot { component ->
                when (component?.let(type)) {
                    "horizontalApps", "verticalHotWords" -> true
                    else -> false
                }
            }
    }
}
