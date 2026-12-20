package com.takekazex.hypertweak.hook.rules.market

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.hook.base.dex.MethodDescriptorCodec
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** Validate named APIs and their full signatures against this APK, then collect direct callers.
 * No version table, historical fallback, or constructor-field edits. Each policy fails independently.
 */
internal class MarketResolver(private val dex: DexOperandIndex) {
    fun resolve(): Map<String, String> {
        val targets = MarketTargets.all.map { it.descriptor }.toSet()
        val found = targets.filter { descriptor ->
            val method = dex.definition(descriptor)
            method?.implementation != null && matchesPresentation(descriptor, dex.code(method)) && (dex.code(method).calls.any {
                it.method.definingClass == "Lcom/xiaomi/gamecenter/sdk/robust/PatchProxy;" && it.method.name == "proxy"
            } || (method.name == "getShowOpenScreenAd" && dex.code(method).reads.any {
                it.definingClass == method.definingClass && it.name == "showOpenScreenAd" && it.type == "Z"
            }) || dex.code(method).calls.any { it.method.name == method.name &&
                it.method.definingClass == method.definingClass.dropLast(1) + "\$Companion;" }) && (!descriptor.endsWith("getRequestParams()Ljava/util/Map;") || dex.code(method).hasString("adFlag"))
        }.toSet()
        val callers = found.associateWith { linkedSetOf<String>() }
        // Virtual dispatch names the base declaration, not necessarily the overriding method.
        val dispatch = buildMap<String, MutableSet<String>> {
            found.forEach { descriptor ->
                val method = requireNotNull(dex.definition(descriptor))
                var owner: String? = method.definingClass
                val seen = mutableSetOf<String>()
                while (owner != null && seen.add(owner)) {
                    getOrPut(owner + descriptor.substringAfter(method.definingClass)) { linkedSetOf() }.add(descriptor)
                    owner = if (method.accessFlags and (8 or 2) == 0) dex.classDefinition(owner)?.superclass else null
                }
            }
        }
        // Read references only, avoiding a full register-flow decode of every method in the APK.
        // The member-name check runs before a descriptor is built for any reference.
        val calls = DexOperandIndex.CallTargets(dispatch.keys)
        dex.methods.forEach { method ->
            method.implementation?.instructions?.forEach { insn ->
                val reference = (insn as? ReferenceInstruction)?.reference as? MethodReference
                if (reference != null && calls.matches(reference)) dispatch.getValue(MethodDescriptorCodec.descriptor(reference)).forEach { target ->
                    callers.getValue(target).add(MethodDescriptorCodec.descriptor(method))
                }
            }
        }
        return buildMap {
            if (MarketTargets.TAB_ARRAY in found && hasHomeTabs()) {
                put("homeTabs", "$TAB->getSubTabs()Ljava/util/List;")
            }
            found.sorted().forEach { descriptor ->
                put("target:$descriptor", descriptor)
                callers.getValue(descriptor).sorted().forEachIndexed { index, caller -> put("caller:$descriptor:$index", caller) }
            }
        }
    }

    private val TAB = "Lcom/xiaomi/market/model/TabInfo;"

    private fun hasHomeTabs(): Boolean {
        val getter = dex.definition("$TAB->getSubTabs()Ljava/util/List;") ?: return false
        val parser = dex.definition("$TAB->fromJSON(Lorg/json/JSONObject;Z)$TAB") ?: return false
        val tag = dex.definition("$TAB->getTag()Ljava/lang/String;") ?: return false
        return dex.code(getter).reads.any { it.definingClass == TAB && it.name == "subTabs" && it.type == "Ljava/util/List;" } &&
            dex.code(tag).reads.any { it.definingClass == TAB && it.name == "tag" && it.type == "Ljava/lang/String;" } &&
            dex.code(parser).hasString("subTabs") && dex.code(parser).hasString("tag")
    }

    private fun matchesPresentation(descriptor: String, code: DexOperandIndex.Code): Boolean = when (descriptor) {
        MarketTargets.INIT_TAB -> code.reads.any { it.name == "mRequestedTab" && it.type == "I" } &&
            code.reads.any { it.name == "mSavedInstanceState" && it.type == "Landroid/os/Bundle;" } &&
            code.calls.any { it.method.name == "onTabSelected" && it.method.parameterTypes == listOf("I", "I") } &&
            code.calls.any { it.method.name == "tryUpdateActivityLaunchInfo" && it.method.parameterTypes == listOf("I", "I") }
        MarketTargets.MAIN_ON_CREATE -> code.calls.any {
            it.method.definingClass == "Lcom/xiaomi/market/model/PageConfig;" && it.method.name == "updateTabs"
        } && code.calls.any { it.method.name == "checkNormalLaunch" } &&
            code.calls.any { it.method.name == "trySplash" }
        MarketTargets.FEED -> code.calls.any { it.method.name == "getDataBean" } &&
            code.calls.any { it.method.name == "isMinaApp" } &&
            code.calls.any { it.method.name == "remove" && it.method.definingClass == "Ljava/util/Iterator;" } &&
            hasFeedContract()
        MarketTargets.THEME -> code.reads.any { it.name == "dynamicThemeData" } &&
            listOf("getBackgroundUrl", "getDynamicBackgroundUrl", "getButtonAnimationUrl", "getButtonPendantUrl").all { name ->
                code.calls.any { it.method.name == name && it.method.definingClass ==
                    "Lcom/xiaomi/market/common/component/componentbeans/DynamicThemeData;" }
            }
        MarketTargets.WEB_PAGE -> code.reads.any { it.type == "Lcom/xiaomi/market/common/webview/CommonWebViewClient;" } && code.calls.any {
            MethodDescriptorCodec.descriptor(it.method) ==
                "Lcom/xiaomi/market/common/webview/MultiImplWebviewClient;->onPageFinished(Landroid/webkit/WebView;Ljava/lang/String;)V"
        }
        MarketTargets.SECURITY_CARD -> code.calls.any {
            MethodDescriptorCodec.descriptor(it.method) == "Lcom/xiaomi/market/util/ViewExtensionsKt;->showIf(Landroid/view/View;Z)V"
        } && code.calls.any { it.method.name == "isSupportGeneralGuard" }
        MarketTargets.SEARCH_RESULT -> code.hasString("responseData") &&
            code.calls.any { it.method.name == "getCurrentPage" } &&
            code.calls.any { it.method.name == "parseWordsData" } &&
            code.calls.any { it.method.name == "handleShowTopScrollTxt" } &&
            code.calls.any { it.method.definingClass == "Lcom/xiaomi/market/business_ui/search/NativeBaseSearchFragment;" && it.method.name == "parseResponseData" } &&
            code.calls.any { it.method.name == "recordRecentFiveSearchKeys" }
        MarketTargets.SEARCH_GUIDE -> code.hasString("responseData") &&
            code.calls.any { it.method.definingClass == "Lcom/xiaomi/market/business_ui/search/NativeBaseSearchFragment;" && it.method.name == "parseResponseData" } &&
            code.calls.any { it.method.name == "getCurrentPage" } &&
            code.calls.any { it.method.definingClass == "Lcom/xiaomi/market/ai/ClientAISearchGuideRecManager;" && it.method.name == "<init>" } &&
            code.calls.any { it.method.definingClass == "Lcom/xiaomi/market/ai/ClientAICommonRecManager;" && it.method.name == "shuffle" }
        MarketTargets.SEARCH_WORDS -> code.hasString("topHotwords") &&
            code.calls.any { it.method.name == "parseHotWordsData" } &&
            code.calls.any { it.method.name == "parseTermsWordsData" }
        MarketTargets.HOT_WORDS -> {
            val search = MarketTargets.SEARCH
            val args = dex.definition("$search->getArgsForSearchActivity()Landroid/os/Bundle;")
            val data = code.writes.singleOrNull { (field, _) ->
                field.definingClass == search && field.name == "mData" && field.type == "Ljava/util/List;"
            }?.first
            args != null && data != null && data in dex.code(args).reads && hasLabelList(search) &&
                code.calls.any { it.method.name == "getDescription" } &&
                code.calls.any { it.method.name == "setTextList" && it.method.parameterTypes.singleOrNull() == "Ljava/util/List;" }
        }
        else -> true
    }

    private fun hasFeedContract(): Boolean {
        val feed = "Lcom/xiaomi/market/business_ui/base/NativeFeedFragment;"
        val setter = dex.definition("$feed->setDataList(Ljava/util/List;)V") ?: return false
        val source = dex.definition("$feed->getMComponentList()Ljava/util/List;") ?: return false
        val field = dex.code(source).reads.singleOrNull { it.type == "Ljava/util/List;" } ?: return false
        val type = dex.definition("Lcom/xiaomi/market/common/component/componentbeans/BaseNativeComponent;->getComponentType()Ljava/lang/String;") ?: return false
        val code = dex.code(setter)
        return code.writes.any { it.first == field } && code.calls.any { it.method.name == "tryFilter" } &&
            code.calls.any { it.method.name == "setDataList" && it.method.definingClass.endsWith("/BaseComponentBinderAdapter;") } &&
            dex.code(type).calls.any { it.method.name == "getComponentType" && it.method.parameterTypes.singleOrNull() == "Ljava/lang/Class;" }
    }

    private fun hasLabelList(search: String): Boolean {
        val owner = dex.classDefinition(search)?.superclass ?: return false
        val getter = dex.definition("$owner->getTextList()Ljava/util/List;") ?: return false
        val setter = dex.definition("$owner->setTextList(Ljava/util/List;)$owner") ?: return false
        val labels = dex.code(getter).reads.singleOrNull { it.definingClass == owner && it.type == "Ljava/util/List;" }
        return labels != null && labels in dex.code(setter).reads &&
            dex.code(setter).calls.any { it.method.name == "clear" } &&
            dex.definition("$owner->start()V") != null && dex.definition("$owner->stop()V") != null
    }
}
