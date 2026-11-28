package com.takekazex.hypertweak.hook.rules.shared

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.net.toUri
import java.net.URLDecoder
import java.util.Locale

/**
 * Re-targets an intent a Xiaomi host pinned to Xiaomi Browser at Android's current default browser.
 *
 * Only two shapes change: an HTTP(S) view pinned to a Xiaomi Browser package, and the
 * `mibrowser://…?web_url=` deep link that only Xiaomi Browser can open. Everything else, and every
 * case where no default browser resolves for the URL, keeps the host's own intent.
 */
internal object DefaultBrowserRedirect {
    val XIAOMI_BROWSERS = setOf("com.android.browser", "com.mi.globalbrowser")
    private const val MI_BROWSER_SCHEME = "mibrowser"
    private const val MI_BROWSER_URL = "web_url"

    /** Rewrites [intent] in place; returns the chosen browser package, or null when nothing changed. */
    fun redirect(context: Context, intent: Intent): String? {
        val target = webTarget(intent) ?: return null
        val browser = defaultBrowserFor(context, target) ?: return null
        intent.component = null
        intent.selector = null
        intent.setDataAndType(target, intent.type)
        intent.`package` = browser
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        return browser
    }

    /** The URL a Xiaomi-pinned web intent opens, or null for every other intent. */
    fun webTarget(intent: Intent): Uri? =
        webTargetUrl(intent.action, intent.dataString, intent.`package` ?: intent.component?.packageName)?.toUri()

    /**
     * Pure decision behind [webTarget]: a view (or action-less) intent whose data is either an
     * HTTP(S) URL pinned to a Xiaomi Browser package, or a `mibrowser:` link carrying one in `web_url`.
     */
    fun webTargetUrl(action: String?, data: String?, pinnedPackage: String?): String? {
        if (action != null && action != Intent.ACTION_VIEW) return null
        val value = data?.trim()?.takeIf(String::isNotEmpty) ?: return null
        if (value.startsWith("$MI_BROWSER_SCHEME:", ignoreCase = true)) {
            val raw = queryParameter(value.substringAfter('?', ""), MI_BROWSER_URL) ?: return null
            val url = raw.trim()
            return url.takeIf(::isHttpUrl) ?: bareWebUrl(url)
        }
        return value.takeIf { isHttpUrl(it) && pinnedPackage in XIAOMI_BROWSERS }
    }

    /** Scheme and host only; the host app already accepted the rest of the URL as-is. */
    fun isHttpUrl(value: String): Boolean = HTTP_URL.matches(value)

    /**
     * Screen recognition hands Xiaomi Browser the text as seen on screen, often without a scheme
     * (`www.example.com/a`). Only a dotted host name or IPv4 address, optionally with a numeric
     * port, gains `http://`; anything with its own scheme or user info stays rejected.
     */
    internal fun bareWebUrl(value: String): String? {
        val authority = value.substringBefore('/').substringBefore('?').substringBefore('#')
        if ('@' in authority) return null
        val host = authority.substringBefore(':')
        if (':' in authority) {
            val port = authority.substringAfter(':')
            if (port.isEmpty() || !port.all(Char::isDigit)) return null
        }
        if (!BARE_HOST.matches(host)) return null
        return "http://$value".takeIf(::isHttpUrl)
    }

    private val BARE_HOST = Regex(
        """^(?:[\p{L}\p{N}](?:[\p{L}\p{N}-]*[\p{L}\p{N}])?\.)+\p{L}[\p{L}\p{N}-]*$|^\d{1,3}(?:\.\d{1,3}){3}$""",
    )

    private val HTTP_URL = Regex("""^(?i:https?)://(?:[^@/?#\s]*@)?[^/?#:@\s]+(?::\d+)?(?:[/?#].*)?$""", RegexOption.DOT_MATCHES_ALL)

    private fun queryParameter(rawQuery: String, name: String): String? =
        rawQuery.substringBefore('#').split('&').firstNotNullOfOrNull { part ->
            if (part.substringBefore('=') != name || '=' !in part) null
            else runCatching { URLDecoder.decode(part.substringAfter('='), Charsets.UTF_8) }.getOrNull()
        }

    /** The system default browser, when one is selected and it handles [uri]. */
    fun defaultBrowserFor(context: Context, uri: Uri): String? {
        val browser = defaultBrowser(context) ?: return null
        val probe = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(browser)
        val handles = runCatching {
            context.packageManager.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
        }.getOrDefault(false)
        return browser.takeIf { handles }
    }

    /** The package holding the default HTTP handler, or null while Android would show a chooser. */
    fun defaultBrowser(context: Context): String? {
        val probe = Intent(Intent.ACTION_VIEW, "https://example.invalid/".toUri())
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val resolved = runCatching {
            context.packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrNull()?.activityInfo ?: return null
        val packageName = resolved.packageName?.takeIf(String::isNotBlank) ?: return null
        if (packageName == "android" || packageName == "com.android.intentresolver" ||
            packageName == context.packageName || resolved.name.contains("ResolverActivity", ignoreCase = true)
        ) return null
        return packageName
    }
}
