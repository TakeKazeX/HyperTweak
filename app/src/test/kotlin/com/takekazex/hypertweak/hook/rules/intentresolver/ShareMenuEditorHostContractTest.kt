package com.takekazex.hypertweak.hook.rules.intentresolver

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Checks the installed host's filter, grouping and recommendation chain [ShareMenuEditorHooker] relies on. */
class ShareMenuEditorHostContractTest {
    private val pkg = "Lcom/android/intentresolver"

    @Test fun installedHostMatchesEditorContract() {
        val path = System.getenv("SHARE_PANEL_APK")
        assumeTrue("Set SHARE_PANEL_APK to verify the actual host", path != null)
        val dex = DexOperandIndex.fixture(path!!)
        val base = "$pkg/ResolverListController;"
        val chooser = "$pkg/ChooserListController;"
        val filter = "isComponentFiltered(Landroid/content/ComponentName;)Z"

        // Hide: the single eligibility pass asks the virtual filter once per resolved activity.
        val eligibility = dex.code("$base->filterIneligibleActivities(Ljava/util/List;Z)Ljava/util/ArrayList;")
        assertTrue(eligibility.calls.any { DexOperandIndex.descriptor(it.method) == "$base->$filter" })
        assertTrue(dex.declared(chooser).any { DexOperandIndex.descriptor(it) == "$chooser->$filter" })
        assertTrue(dex.code("$pkg/ResolverListAdapter;->rebuildList(Z)Z").calls
            .any { it.method.name == "filterIneligibleActivities" })

        // Pin (share): MIUI publishes the grouped tiles in onPostExecute through the weak list.
        val task = "$pkg/adapter/MiuiChooserGridAdapter\$UpdateListTask;"
        val post = dex.code("$task->onPostExecute(Ljava/lang/Object;)V")
        val taskFields = dex.classDefinition(task)!!.fields
        listOf("mGroupedTargets", "mChooserGridAdapter").forEach { name ->
            assertEquals("Ljava/lang/ref/WeakReference;", taskFields.single { it.name == name }.type)
            assertTrue(name, post.reads.any { it.name == name })
        }
        assertTrue(post.calls.any { it.method.name == "notifyDataSetChangedSafely" })
        val display = "$pkg/chooser/DisplayResolveInfo;"
        val multi = "$pkg/chooser/MultiDisplayResolveInfo;"
        assertEquals("Landroid/content/pm/ResolveInfo;", dex.classDefinition(display)!!.fields.single { it.name == "mResolveInfo" }.type)
        assertEquals("Ljava/util/ArrayList;", dex.classDefinition(multi)!!.fields.single { it.name == "mTargetInfos" }.type)

        // Open with: MIUI reads (and may lift an entry out of) mDisplayList inside onListRebuilt.
        val impl = "$pkg/adapter/MiuiResolverAdapterImpl;"
        val rebuilt = dex.code("$impl->onListRebuilt($pkg/ResolverListAdapter;)V")
        assertTrue(rebuilt.reads.any { it.name == "mDisplayList" })
        assertTrue(rebuilt.reads.any { it.name == "mAppResolveRowAdapter" })
        assertTrue(rebuilt.writes.any { it.first.name == "recommendTarget" })
        assertEquals("$pkg/adapter/AppResolveRowAdapter;",
            dex.classDefinition(impl)!!.fields.single { it.name == "mAppResolveRowAdapter" }.type)
    }
}
