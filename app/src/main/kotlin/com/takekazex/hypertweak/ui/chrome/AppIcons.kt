package com.takekazex.hypertweak.ui.chrome

import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.BatteryNew90Charging
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.CollapseList
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Desktop
import top.yukonga.miuix.kmp.icon.symbol.DisplayBrightness
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Error2
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Forward
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.HtmlViewer
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Install
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Log1
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Pin
import top.yukonga.miuix.kmp.icon.symbol.PrivacySecurity
import top.yukonga.miuix.kmp.icon.symbol.Ram
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Unpin
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.Widget
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector

/**
 * App-wide icon set backed by Miuix variable symbols (`miuix-icons-symbol`).
 *
 * Symbols are materialized once at their default weight and cached, so composition never rebuilds
 * path data. The names here are HyperTweak's own: several Miuix symbol names do not describe the
 * glyph they draw (`ExpandLess` is a collapse-corners glyph, so the chevron-up is `CollapseList`),
 * and numbered variants (`Close1`, `Sort1`, ...) were chosen by comparing the rendered glyphs.
 */
object AppIcons {
    private fun icon(symbol: () -> VariableSymbol) = lazy(LazyThreadSafetyMode.PUBLICATION) { symbol().toImageVector() }

    val Back: ImageVector by icon { MiuixIcons.Symbol.Back }
    val BatteryCharging: ImageVector by icon { MiuixIcons.Symbol.BatteryNew90Charging }
    val ChevronBackward: ImageVector by icon { MiuixIcons.Symbol.ChevronBackward }
    val ChevronDown: ImageVector by icon { MiuixIcons.Symbol.ExpandList }
    val ChevronUp: ImageVector by icon { MiuixIcons.Symbol.CollapseList }
    val Close: ImageVector by icon { MiuixIcons.Symbol.Close1 }
    val Contacts: ImageVector by icon { MiuixIcons.Symbol.Contacts }
    val Copy: ImageVector by icon { MiuixIcons.Symbol.Copy }
    val Delete: ImageVector by icon { MiuixIcons.Symbol.Delete }
    val DisplayBrightness: ImageVector by icon { MiuixIcons.Symbol.DisplayBrightness }
    val Download: ImageVector by icon { MiuixIcons.Symbol.Download }
    val Edit: ImageVector by icon { MiuixIcons.Symbol.Edit }
    val Error: ImageVector by icon { MiuixIcons.Symbol.Error2 }
    val Filter: ImageVector by icon { MiuixIcons.Symbol.Filter }
    val GridView: ImageVector by icon { MiuixIcons.Symbol.GridView }
    val Hide: ImageVector by icon { MiuixIcons.Symbol.Hide }
    val Home: ImageVector by icon { MiuixIcons.Symbol.Desktop }
    val HtmlViewer: ImageVector by icon { MiuixIcons.Symbol.HtmlViewer }
    val Info: ImageVector by icon { MiuixIcons.Symbol.Info }
    val Install: ImageVector by icon { MiuixIcons.Symbol.Install }
    val Link: ImageVector by icon { MiuixIcons.Symbol.Link }
    val ListView: ImageVector by icon { MiuixIcons.Symbol.ListView }
    val Log: ImageVector by icon { MiuixIcons.Symbol.Log1 }
    val Notifications: ImageVector by icon { MiuixIcons.Symbol.Notifications }
    val OpenExternal: ImageVector by icon { MiuixIcons.Symbol.Forward }
    val Pin: ImageVector by icon { MiuixIcons.Symbol.Pin }
    val PrivacySecurity: ImageVector by icon { MiuixIcons.Symbol.PrivacySecurity }
    val Ram: ImageVector by icon { MiuixIcons.Symbol.Ram }
    val Refresh: ImageVector by icon { MiuixIcons.Symbol.Refresh }
    val Report: ImageVector by icon { MiuixIcons.Symbol.Report }
    val Search: ImageVector by icon { MiuixIcons.Symbol.Search }
    val Settings: ImageVector by icon { MiuixIcons.Symbol.Settings }
    val Share: ImageVector by icon { MiuixIcons.Symbol.Share }
    val Show: ImageVector by icon { MiuixIcons.Symbol.Show }
    val Sort: ImageVector by icon { MiuixIcons.Symbol.Sort1 }
    val Tune: ImageVector by icon { MiuixIcons.Symbol.Tune }
    val Unpin: ImageVector by icon { MiuixIcons.Symbol.Unpin }
    val Update: ImageVector by icon { MiuixIcons.Symbol.Update }
    val Widget: ImageVector by icon { MiuixIcons.Symbol.Widget }
}
