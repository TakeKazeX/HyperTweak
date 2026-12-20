package com.takekazex.hypertweak.presentation.icon

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import com.takekazex.hypertweak.R

/** Module vectors must be inflated against the module resource table, never the host theme. */
internal enum class IconCatalog(@param:DrawableRes val resource: Int) {
    BOLT(R.drawable.ic_charging_bolt),
    MIXER(R.drawable.ic_app_volume),
    DND(R.drawable.ic_volume_dnd),
    ANC_ON(R.drawable.ic_anc_on),
    ANC_TRANSPARENT(R.drawable.ic_anc_transparent),
    ANC_OFF(R.drawable.ic_anc_off),
    ANC_ADAPTIVE(R.drawable.ic_anc_adaptive),
    CHEVRON(R.drawable.ic_privacy_chevron),
    DOWNLOAD_DONE(R.drawable.ic_download_done),
    AIRPLANE(R.drawable.ic_stat_sys_airplane),
    ROTATION_LOCK(R.drawable.ic_stat_sys_rotation_lock_ios),
    FIVE_G(R.drawable.ic_qs_tile_5g),
    ACTIVE(R.drawable.ic_module_active);

    fun drawable(context: Context): Drawable {
        return requireNotNull(module(context).getDrawable(resource)).mutate()
    }

    companion object {
        private const val PACKAGE = "com.takekazex.hypertweak"

        private fun module(context: Context) =
            if (context.packageName == PACKAGE) context else context.createPackageContext(PACKAGE, 0)

        // VectorDrawable caches scaled bitmaps. An animated bolt needs the same contour on reverse drag.
        fun chargingBolt(context: Context) = androidx.core.graphics.PathParser.createPathFromPathData(
            module(context).getString(R.string.path_charging_bolt)
        )
    }
}
