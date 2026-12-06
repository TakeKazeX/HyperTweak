package com.takekazex.hypertweak.hook.rules.flip

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Runs against a verified host APK: `FLIPHOME_APK` (com.miui.fliphome). */
class FlipHomeAllAppsContractTest {
    @Test fun `FlipHome resolves the outer-screen allow list`() {
        val path = System.getenv("FLIPHOME_APK")
        assumeTrue(!path.isNullOrBlank() && File(path).isFile)
        val roles = FlipHomeAllAppsContract.resolve(DexOperandIndex.fixture(requireNotNull(path)))
        val owner = "Lcom/miui/fliphome/model/DefaultLauncherApps;"
        assertEquals("$owner->initValidApplist(Z)Z", roles["loader"])
        assertEquals("$owner->mAllowPkgSet:Ljava/util/Set;", roles["packages"])
        assertEquals("$owner->addValidAppsToAllAppList(Ljava/util/List;Landroid/os/UserHandle;)V", roles["filter"])
    }
}
