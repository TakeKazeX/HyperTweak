package com.takekazex.hypertweak.hook.rules.systemui.controlcenter

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.hook.rules.settings.ControlCenterStyleSettingsContract
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class ControlCenterStyleContractTest {
    companion object {
        private var systemUiIndex: DexOperandIndex? = null
        private var settingsIndex: DexOperandIndex? = null

        @JvmStatic @BeforeClass fun open() {
            val sysui = System.getenv("SYSTEMUI_APK")
            if (!sysui.isNullOrBlank() && File(sysui).isFile) systemUiIndex = DexOperandIndex.fixture(sysui)
            val settings = System.getenv("SETTINGS_APK")
            if (!settings.isNullOrBlank() && File(settings).isFile) settingsIndex = DexOperandIndex.fixture(settings)
        }
    }

    @Test fun `runtime routing delivers classic style switch to SystemUI and Settings only`() {
        val key = SystemUiSettingsKeys.KEY_CONTROL_CENTER_UNLOCK_CLASSIC_STYLE
        assertEquals(setOf(RuntimeSettingsGroups.CONTROL_CENTER_STYLE), RuntimeSettingsGroups.owners(key))
        assertTrue(RuntimeSettingsGroups.owns("com.android.systemui", key))
        assertTrue(RuntimeSettingsGroups.owns("com.android.settings", key))
        assertTrue(key in RuntimeSettingsGroups.strictBooleanKeys)
    }

    @Test fun `SystemUI contract resolves repository constructor, force field, and collector emit`() {
        assumeTrue("SYSTEMUI_APK is not set", systemUiIndex != null)
        val contract = requireNotNull(ControlCenterStyleContract.resolve(requireNotNull(systemUiIndex)))
        assertEquals(
            "Lcom/miui/systemui/controlcenter/data/repository/ControlCenterSettingsRepositoryImpl;",
            contract.constructor.definingClass,
        )
        assertEquals("forceUseControlCenter", contract.forceField.name)
        assertEquals("Z", contract.forceField.type)
        assertEquals("emit", contract.mapEmit.name)
        assertEquals(contract.constructor.definingClass, contract.mapOwnerField.type)
    }

    @Test fun `Settings contract resolves StatusBarUtils force control panel gate`() {
        assumeTrue("SETTINGS_APK is not set", settingsIndex != null)
        val contract = requireNotNull(ControlCenterStyleSettingsContract.resolve(requireNotNull(settingsIndex)))
        assertEquals(
            "Lcom/android/settings/utils/StatusBarUtils;->isForceUseControlPanel(Landroid/content/Context;)Z",
            DexOperandIndex.descriptor(contract.isForceUseControlPanel),
        )
    }
}
