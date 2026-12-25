package com.takekazex.hypertweak.hook.rules.systemui.notification

import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.NotificationHeaderModel
import com.takekazex.hypertweak.settings.contract.NotificationHeaderMotionModel

import android.content.Context
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.TextView
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import androidx.core.view.isGone
import com.takekazex.hypertweak.util.platform.ResourceLookup

/**
 * Places the rows of each OS4 notification header.
 *
 * The host's constraints stay untouched: its expansion animation assumes start-anchored rows and
 * relayouts them while running. After each host frame [render] replaces the row transforms with
 * the customized path, computed from absolute host values, so repeated calls never accumulate.
 */
internal class NotificationHeaderLayoutController(
    private val hostUsesVerticalMode: (Context) -> Boolean,
    private val extraHeightChanged: () -> Unit
) {
    data class Options(
        val hideCarrier: Boolean = false,
        val hideTime: Boolean = false,
        val hideDate: Boolean = false,
        val dateAboveTime: Boolean = false,
        val dateAlignment: Int = NotificationHeaderModel.ALIGN_START,
        val timeAlignment: Int = NotificationHeaderModel.ALIGN_START,
        val timeScale: Float = NotificationHeaderModel.DEFAULT_TIME_SCALE
    ) {
        val adjustsVerticalGeometry: Boolean
            get() = dateAboveTime || timeScale != NotificationHeaderModel.DEFAULT_TIME_SCALE
        val movesRows: Boolean
            get() = adjustsVerticalGeometry || dateAlignment != NotificationHeaderModel.ALIGN_START ||
                timeAlignment != NotificationHeaderModel.ALIGN_START
    }

    /** The host expand controller's current endpoints; translations are its values at progress 0. */
    class HostMotion(
        val translationX: Float,
        val clockTranslationY: Float,
        val dateTranslationY: Float,
        val statusBarTextSize: Float,
        val expandedTextSize: Float,
        val statusBarClockTop: Float
    )

    private class Session(
        val root: ViewGroup,
        val time: TextView,
        val date: TextView,
        val carrier: View?,
        val horizontalTime: View?
    ) {
        val originalTranslationY = root.translationY
        val originalTextScaleX = time.textScaleX
        val measurePaint = Paint()
        val inkBounds = Rect()
        var portrait = false
        var placing = false
        var scrollY = 0
        var stretchTranslationY = originalTranslationY
        var horizontalClockMode: Int? = null
        var rest = NotificationHeaderPlacement.Rest.NATIVE
        var windowTop = 0
        var restValid = false
        var clockBottom = 0
        var dateTop = 0
        var dateBottom = 0
        var expandedTextSize = 0f
        var fittedText: CharSequence? = null
    }

    private var options = Options()

    // A session owns its root and children, so weak keys would retain the same objects through the
    // map value. Detach and hot reload release these short-lived SystemUI views.
    private val sessions = IdentityHashMap<ViewGroup, Session>()

    fun configure(options: Options) {
        this.options = options
    }

    fun contains(root: ViewGroup): Boolean = sessions.containsKey(root)

    fun roots(): List<ViewGroup> = sessions.keys.toList()

    fun placesRows(root: ViewGroup): Boolean = sessions[root]?.placing == true

    fun isCustomPortrait(root: ViewGroup): Boolean =
        sessions[root]?.portrait == true && options.adjustsVerticalGeometry

    fun notificationPaddingExtra(root: ViewGroup): Int =
        sessions[root]?.let { ceil(it.rest.extraHeight).toInt() } ?: 0

    fun scrollY(root: ViewGroup): Int = sessions[root]?.scrollY ?: 0

    fun updateScrollForAll(scrollY: Int) {
        sessions.values.forEach { session ->
            session.scrollY = scrollY.coerceAtLeast(0)
            applyRootMotion(session)
        }
    }

    fun updateStretchTranslation(root: ViewGroup, translationY: Float) {
        sessions[root]?.let { session ->
            session.stretchTranslationY = translationY
            applyRootMotion(session)
        }
    }

    /** Reconciles options and orientation. The next host expansion callback renders the rows. */
    fun apply(root: ViewGroup) {
        val session = sessions[root] ?: createSession(root)?.also { sessions[root] = it } ?: return
        val context = root.context
        val portrait = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT &&
            hostUsesVerticalMode(context)
        if (session.portrait != portrait) {
            session.portrait = portrait
            session.scrollY = 0
            session.stretchTranslationY = session.originalTranslationY
        }
        val placing = portrait && options.movesRows
        if (session.placing && !placing) resetRows(session)
        session.placing = placing
        session.restValid = false
        listOfNotNull(session.time, session.date, session.horizontalTime).forEach(::updateClockVisibility)
        listOfNotNull(session.time, session.date, session.horizontalTime, session.carrier)
            .forEach { enforceVisibility(session, it) }
        applyRootMotion(session)
    }

    fun release(root: ViewGroup) {
        sessions.remove(root)?.let(::restore)
    }

    fun restoreAll() {
        val released = sessions.values.toList()
        sessions.clear()
        released.forEach(::restore)
    }

    fun enforceVisibility(view: View) {
        (view.parent as? ViewGroup)?.let(sessions::get)?.let { enforceVisibility(it, view) }
    }

    /** Writes the row transforms for [progress] after the host wrote its own. */
    fun render(root: ViewGroup, motion: HostMotion, progress: Float) {
        val session = sessions[root]?.takeIf { it.placing } ?: return
        val extraHeight = session.rest.extraHeight
        updateRest(session, motion)
        renderRows(session, motion, progress)
        if (session.rest.extraHeight != extraHeight) extraHeightChanged()
    }

    /** The shade/control-center handover writes offsets from the host's resting place; keep them on ours. */
    fun renderSwitch(root: ViewGroup, motion: HostMotion) {
        val session = sessions[root]?.takeIf { it.placing } ?: return
        val offsetX = session.time.translationX
        val offsetY = session.time.translationY
        render(root, motion, 1f)
        session.time.translationX += offsetX
        session.time.translationY += offsetY
        session.date.translationX += offsetX
        session.date.translationY += offsetY
        session.carrier?.let { it.translationY += offsetY }
    }

    private fun renderRows(session: Session, motion: HostMotion, progress: Float) {
        val root = session.root
        val clock = session.time
        val date = session.date
        val contentLeft = root.paddingLeft.toFloat()
        val contentWidth = (root.width - root.paddingLeft - root.paddingRight).toFloat()
        if (contentWidth <= 0f) return
        val rtl = root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val remaining = 1f - progress
        val rest = session.rest

        var anchorTravel = motion.translationX
        if (!clock.isGone) {
            val text = clock.text
            val width = clock.paint.measureText(text, 0, text.length)
            val fit = clock.textScaleX / session.originalTextScaleX
            val restWidth = width * motion.expandedTextSize / clock.textSize
            // A clock squeezed to fit must still leave the status bar at its unsqueezed width.
            val startWidth = width * motion.statusBarTextSize / clock.textSize / fit
            val startLeft = if (rtl) clock.right + motion.translationX - startWidth
                else clock.left + motion.translationX
            val x = NotificationHeaderPlacement.clockX(
                startLeft, startWidth, restWidth, contentLeft, contentWidth,
                NotificationHeaderPlacement.anchorFraction(options.timeAlignment, rtl), progress
            )
            anchorTravel = x.anchorTravel
            // The host scales uniformly, so scaleY still holds its value for this frame.
            clock.scaleX = clock.scaleY * NotificationHeaderPlacement.lerp(1f / fit, 1f, progress)
            clock.translationX = x.visualLeft - clock.left - clock.pivotX * (1f - clock.scaleX)
            clock.translationY = motion.clockTranslationY * remaining + rest.clockShift * progress
        }

        val dateRestX = if (options.dateAlignment == NotificationHeaderModel.ALIGN_START || date.isGone) 0f else {
            val fraction = NotificationHeaderPlacement.anchorFraction(options.dateAlignment, rtl)
            contentLeft + (contentWidth - date.width) * fraction - date.left
        }
        // Above the clock, the date enters from beyond the status-bar clock so the rows never cross.
        val dateStartY = if (options.dateAboveTime && !clock.isGone) {
            motion.statusBarClockTop - session.windowTop - date.bottom
        } else motion.dateTranslationY
        date.translationX = dateRestX + anchorTravel * remaining
        date.translationY = dateStartY * remaining + rest.dateShift * progress
        session.carrier?.let { carrier ->
            carrier.translationY = motion.dateTranslationY * remaining + rest.dateShift * progress
            setCarrierMargin(carrier, abs(dateRestX).roundToInt())
        }
    }

    /** Resting geometry depends only on laid-out rows and font size, not on expansion progress. */
    private fun updateRest(session: Session, motion: HostMotion) {
        val clock = session.time
        val date = session.date
        val geometryChanged = !session.restValid || session.clockBottom != clock.bottom ||
            session.dateTop != date.top || session.dateBottom != date.bottom ||
            session.expandedTextSize != motion.expandedTextSize
        if (geometryChanged || session.fittedText !== clock.text) fitClock(session, motion.expandedTextSize)
        if (!geometryChanged) return
        session.clockBottom = clock.bottom
        session.dateTop = date.top
        session.dateBottom = date.bottom
        session.expandedTextSize = motion.expandedTextSize
        session.windowTop = windowTop(session.root)
        val insets = session.root.rootWindowInsets
        session.restValid = insets != null
        if (!options.adjustsVerticalGeometry) {
            session.rest = NotificationHeaderPlacement.Rest.NATIVE
            return
        }

        val paint = session.measurePaint.apply { set(clock.paint); textSize = motion.expandedTextSize }
        val metrics = paint.fontMetrics
        val descent = if (clock.includeFontPadding) metrics.bottom else metrics.descent
        paint.getTextBounds("0", 0, 1, session.inkBounds)
        session.rest = NotificationHeaderPlacement.rest(
            NotificationHeaderPlacement.Rows(
                clockBaseline = clock.bottom - descent,
                clockInkHeight = -session.inkBounds.top.toFloat(),
                clockDescentGrowth = descent - descent / options.timeScale,
                dateTop = date.top.toFloat(),
                dateBottom = date.bottom.toFloat(),
                dateBaseline = (date.top + date.baseline).toFloat(),
                showTime = !clock.isGone,
                showDate = !date.isGone
            ),
            options.dateAboveTime,
            safeTop = (statusBarBottom(session.root, insets) - session.windowTop).toFloat(),
            gap = ROW_GAP_DP * session.root.resources.displayMetrics.density
        )
    }

    /** Condenses an enlarged clock that would exceed the row, using its expanded size at every progress. */
    private fun fitClock(session: Session, expandedTextSize: Float) {
        val clock = session.time
        val text = clock.text
        val available = (session.root.width - session.root.paddingLeft - session.root.paddingRight) * FIT_FRACTION
        if (available <= 0f || text.isEmpty()) return
        session.fittedText = text
        val fit = if (options.timeScale <= NotificationHeaderModel.DEFAULT_TIME_SCALE) 1f else {
            val paint = session.measurePaint.apply {
                set(clock.paint)
                textSize = expandedTextSize
                textScaleX = session.originalTextScaleX
            }
            (available / paint.measureText(text, 0, text.length)).coerceAtMost(1f)
        }
        val target = session.originalTextScaleX * fit
        if (clock.textScaleX != target) clock.textScaleX = target
    }

    private fun createSession(root: ViewGroup): Session? {
        val time = read(root, "mBigTime") as? TextView ?: return null
        val date = read(root, "mDateView") as? TextView ?: return null
        return Session(root, time, date, read(root, "mCarrierContainer") as? View, read(root, "mLandClock") as? View)
    }

    private fun restore(session: Session) {
        if (session.placing) resetRows(session)
        session.root.translationY = session.originalTranslationY
        session.horizontalTime?.let { clock -> session.horizontalClockMode?.let { setClockMode(clock, it) } }
        listOfNotNull(session.time, session.date, session.horizontalTime).forEach(::updateClockVisibility)
    }

    /** Returns the rows to the host's resting transforms; replaying its expansion restores the rest. */
    private fun resetRows(session: Session) {
        session.time.textScaleX = session.originalTextScaleX
        session.time.scaleX = session.time.scaleY
        session.time.translationX = 0f
        session.time.translationY = 0f
        session.date.translationX = 0f
        session.date.translationY = 0f
        session.carrier?.let { carrier ->
            carrier.translationY = 0f
            setCarrierMargin(carrier, 0)
        }
        session.rest = NotificationHeaderPlacement.Rest.NATIVE
        session.fittedText = null
    }

    private fun enforceVisibility(session: Session, view: View) {
        when (view) {
            session.time -> if (options.hideTime) view.visibility = View.GONE
            session.date -> if (options.hideDate) view.visibility = View.GONE
            session.carrier -> if (options.hideCarrier) view.visibility = View.GONE
            session.horizontalTime -> if (!hostUsesVerticalMode(session.root.context)) {
                applyHorizontalVisibility(session, view)
            }
        }
    }

    /** The landscape clock is one view showing both values, so hiding one of them changes its mode. */
    private fun applyHorizontalVisibility(session: Session, clock: View) {
        val defaultMode = session.horizontalClockMode
            ?: (read(clock, "mClockMode") as Int).also { session.horizontalClockMode = it }
        when {
            options.hideTime && options.hideDate -> clock.visibility = View.GONE
            options.hideTime || options.hideDate -> {
                setClockMode(clock, if (options.hideTime) DATE_ONLY_CLOCK_MODE else TIME_ONLY_CLOCK_MODE)
                clock.visibility = View.VISIBLE
            }
            else -> setClockMode(clock, defaultMode)
        }
    }

    /**
     * The carrier fills the space after the laid-out date, so a moved date needs that space back.
     * A margin rather than padding: the weather hook counts carrier padding as carrier content.
     */
    private fun setCarrierMargin(carrier: View, margin: Int) {
        val params = carrier.layoutParams as ViewGroup.MarginLayoutParams
        if (params.marginStart == margin) return
        params.marginStart = margin
        carrier.layoutParams = params
    }

    private fun applyRootMotion(session: Session) {
        val target = when {
            !session.portrait -> session.originalTranslationY
            options.adjustsVerticalGeometry -> NotificationHeaderMotionModel.rootTranslationY(
                session.stretchTranslationY, session.scrollY
            )
            else -> session.stretchTranslationY
        }
        if (session.root.translationY != target) session.root.translationY = target
    }

    /** Laid-out window position without the transforms the panel animates. */
    private fun windowTop(view: View): Int {
        var top = 0
        var current: View? = view
        while (current != null) {
            top += current.top
            current = current.parent as? View
            if (current != null) top -= current.scrollY
        }
        return top
    }

    private fun statusBarBottom(root: View, insets: WindowInsets?): Int {
        if (insets != null) {
            return insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
            ).top
        }
        val id = ResourceLookup.identifier(root.resources, "status_bar_height", "dimen", "android")
        return if (id == 0) 0 else root.resources.getDimensionPixelSize(id)
    }

    private fun setClockMode(view: View, mode: Int) {
        if (read(view, "mClockMode") == mode) return
        HookFailurePolicy.open("NotificationHeader", "set clock mode", Unit) {
            method(view.javaClass, "setClockMode", 1)?.invoke(view, mode)
        }
    }

    private fun updateClockVisibility(view: View) {
        HookFailurePolicy.open("NotificationHeader", "update clock visibility", Unit) {
            method(view.javaClass, "updateClockVisibility", 0)?.invoke(view)
        }
    }

    private fun method(type: Class<*>, name: String, parameterCount: Int): Method? =
        HostAccess.cached(type, "public-first:$name/$parameterCount", Method::class.java) {
            type.methods.firstOrNull { it.name == name && it.parameterCount == parameterCount }
        }

    private fun field(type: Class<*>, name: String): Field? = HostAccess.field(type, name)

    private fun read(owner: Any, name: String): Any? = field(owner.javaClass, name)?.get(owner)

    private companion object {
        const val ROW_GAP_DP = 6f
        /** Leaves room for the wider weights the host uses while expanding. */
        const val FIT_FRACTION = 0.96f
        const val TIME_ONLY_CLOCK_MODE = 0
        const val DATE_ONLY_CLOCK_MODE = 1
    }
}
