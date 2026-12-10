package com.takekazex.hypertweak.hook.rules.systemui.icon.carrier

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.PixelFormat
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.rules.systemui.icon.FrameInputs

/** Replays native binder artwork even when its original slot is masked. */
internal class CarrierNativeGlyph(
    val source: View,
    val children: List<View>? = null
) : Drawable() {
    var picture = Picture()
        private set
    private val paint = Paint()
    // Called from every pre-draw: the appearance is compared in place, without per-frame lists.
    private val appearance = FrameInputs()
    private var recorded = false
    private val matrixValues = FloatArray(9)

    override fun getIntrinsicWidth() = picture.width
    override fun getIntrinsicHeight() = picture.height

    fun update(): Boolean {
        if (source.width <= 0 || source.height <= 0) return picture.width > 0
        appearance.begin()
        appearance.add(source.width)
        appearance.add(source.height)
        val group = source as? ViewGroup
        if (group == null) {
            addArtwork(source)
        } else {
            if (children != null) {
                appearance.add(source.scrollX)
                appearance.add(source.scrollY)
            }
            for (index in 0 until (children?.size ?: group.childCount)) {
                val child = children?.get(index) ?: group.getChildAt(index)
                appearance.addRef(child)
                appearance.add(child.visibility)
                if (children == null) appearance.add(child.alpha)
                appearance.add(child.left)
                appearance.add(child.top)
                appearance.add(child.translationX)
                appearance.add(child.translationY)
                if (children != null) {
                    appearance.add(child.scaleX)
                    appearance.add(child.scaleY)
                    appearance.add(child.pivotX)
                    appearance.add(child.pivotY)
                    appearance.add(child.rotation)
                }
                appearance.add(child.width)
                appearance.add(child.height)
                addArtwork(child)
            }
        }
        if (!appearance.end() && recorded) return true
        // Stays false if drawing the source throws, so the next frame records again.
        recorded = false
        val nextPicture = Picture()
        val canvas = nextPicture.beginRecording(source.width, source.height)
        try {
            if (children == null) {
                source.draw(canvas)
            } else for (child in children) {
                // The drag may own these views' alphas. Capture their artwork in parent coordinates.
                val save = canvas.save()
                try {
                    canvas.translate((child.left - source.scrollX).toFloat(), (child.top - source.scrollY).toFloat())
                    canvas.concat(child.matrix)
                    child.draw(canvas)
                } finally {
                    canvas.restoreToCount(save)
                }
            }
        } finally {
            nextPicture.endRecording()
        }
        picture = nextPicture
        recorded = true
        invalidateSelf()
        return true
    }

    private fun addArtwork(view: View) {
        when (view) {
            is ImageView -> {
                val drawable = view.drawable
                appearance.addRef(drawable)
                appearance.add(drawable?.level ?: -1)
                appearance.add(drawable?.alpha ?: -1)
                appearance.add((drawable as? BitmapDrawable)?.bitmap?.generationId ?: -1)
                // The native binder changes the label in place, including same-width changes.
                if (drawable?.javaClass?.name == "com.miui.systemui.statusbar.views.MobileTypeDrawable") {
                    appearance.addRef(runCatching { HostAccess.read(drawable, "mMobileType") as? String }.getOrNull())
                }
                appearance.addRef(view.imageTintList)
                // ImageView updates its draw matrix in place: compare the values, not the object.
                view.imageMatrix.getValues(matrixValues)
                for (value in matrixValues) appearance.add(value)
                appearance.add(view.imageAlpha)
                appearance.addRef(view.colorFilter)
                appearance.addRef(drawable?.colorFilter)
            }
            is TextView -> {
                appearance.addRef(view.text.toString())
                appearance.add(view.currentTextColor)
                appearance.add(view.textSize)
            }
        }
    }

    override fun draw(canvas: Canvas) {
        if (picture.width <= 0 || picture.height <= 0 || paint.alpha == 0) return
        val save = canvas.saveLayer(
            bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), paint
        )
        try {
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.scale(bounds.width().toFloat() / picture.width, bounds.height().toFloat() / picture.height)
            canvas.drawPicture(picture)
        } finally {
            canvas.restoreToCount(save)
        }
    }

    override fun setAlpha(alpha: Int) {
        if (paint.alpha != alpha) {
            paint.alpha = alpha
            invalidateSelf()
        }
    }

    override fun getAlpha() = paint.alpha

    override fun getColorFilter(): ColorFilter? = paint.colorFilter

    override fun setColorFilter(colorFilter: ColorFilter?) {
        if (paint.colorFilter != colorFilter) {
            paint.colorFilter = colorFilter
            invalidateSelf()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
