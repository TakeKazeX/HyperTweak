package com.takekazex.hypertweak.hook.rules.systemui.lockscreen

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.view.View
import android.widget.TextView
import com.takekazex.hypertweak.BuildConfig
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.util.platform.ResourceLookup
import java.util.WeakHashMap

/**
 * Shows one credential view as a fingerprint page or as its own password page. Main thread only.
 *
 * The host animates `alpha`, scale and translation of the keys, so the pages fade through
 * `transitionAlpha`, which it leaves alone here, and end INVISIBLE to keep the layout and drop touches.
 * The back button keeps its place; the host still swaps it for Delete while digits are typed.
 */
internal class BouncerPageSwitch {
    /** What the bottom-right button does. */
    enum class Button { BACK, USE_FINGERPRINT, USE_PASSWORD }

    private class Face(val content: List<View>, val button: TextView, val backLabel: CharSequence) {
        var fingerprint = false
        var animator: ValueAnimator? = null
    }

    private class SwitchClick(val host: View.OnClickListener?, val toPassword: Boolean, val onSwitch: (Boolean) -> Unit) :
        View.OnClickListener {
        override fun onClick(view: View) = onSwitch(toPassword)
    }

    private val faces = WeakHashMap<View, Face>()

    fun show(view: View, contentIds: List<String>, fingerprint: Boolean, button: Button, animate: Boolean, onSwitch: (Boolean) -> Unit) {
        val face = faces.getOrPut(view) {
            val back = find(view, "cancel_button") as TextView
            Face(contentIds.map { find(view, it) }, back, back.text)
        }
        bindButton(face, button, onSwitch)
        if (face.fingerprint == fingerprint) return
        face.fingerprint = fingerprint
        face.animator?.cancel()
        if (animate) fade(face) else settle(face)
    }

    private fun fade(face: Face) {
        val target = if (face.fingerprint) 0f else 1f
        face.content.forEach { it.visibility = View.VISIBLE }
        face.animator = ValueAnimator.ofFloat(face.content.first().transitionAlpha, target).apply {
            duration = FADE_MS
            addUpdateListener { animation -> face.content.forEach { it.transitionAlpha = animation.animatedValue as Float } }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) { if (!cancelled) settle(face) }
            })
            start()
        }
    }

    private fun settle(face: Face) {
        face.animator = null
        face.content.forEach {
            it.transitionAlpha = if (face.fingerprint) 0f else 1f
            it.visibility = if (face.fingerprint) View.INVISIBLE else View.VISIBLE
        }
    }

    /** The host installs its listener on every attach, so the wrapper is renewed on every show. */
    private fun bindButton(face: Face, button: Button, onSwitch: (Boolean) -> Unit) {
        restoreButton(face)
        if (button == Button.BACK) return
        val toPassword = button == Button.USE_PASSWORD
        val label = if (toPassword) R.string.lockscreen_bouncer_use_password else R.string.lockscreen_bouncer_use_fingerprint
        face.button.text = face.button.context.createPackageContext(BuildConfig.APPLICATION_ID, 0).getString(label)
        face.button.setOnClickListener(SwitchClick(clickListener(face.button), toPassword, onSwitch))
    }

    private fun restoreButton(face: Face) {
        (clickListener(face.button) as? SwitchClick)?.let { face.button.setOnClickListener(it.host) }
        face.button.text = face.backLabel
    }

    fun restoreAll() {
        faces.values.forEach { face ->
            face.animator?.cancel()
            face.fingerprint = false
            settle(face)
            restoreButton(face)
        }
        faces.clear()
    }

    private fun clickListener(view: View): View.OnClickListener? {
        val info = LISTENER_INFO.get(view) ?: return null
        return CLICK_LISTENER.get(info) as View.OnClickListener?
    }

    private fun find(view: View, name: String): View {
        val id = ResourceLookup.identifier(view.resources, name, "id", view.context.packageName)
        return checkNotNull(view.findViewById<View>(id)) { "Missing $name" }
    }

    private companion object {
        const val FADE_MS = 200L
        val LISTENER_INFO by lazy { HostAccess.requireDeclaredField(View::class.java, "mListenerInfo", accessible = true) }
        val CLICK_LISTENER by lazy { HostAccess.requireDeclaredField(LISTENER_INFO.type, "mOnClickListener", accessible = true) }
    }
}
