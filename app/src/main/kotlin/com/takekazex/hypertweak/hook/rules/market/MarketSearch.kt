package com.takekazex.hypertweak.hook.rules.market

import com.takekazex.hypertweak.hook.base.HostAccess

/** Search-result cards that promote content around the actual app results. */
internal object MarketSearch {
    private val promotionTypes = setOf(
        "recommend", "recApps", "recApp", "nativeFeaturedRecApps", "nativeFeaturedListApp",
        "nativeFeaturedSingleApp", "nativeFeaturedActivity", "nativeFeaturedSubjectList",
        "nativeFeaturedZoneList", "nativeFeaturedBannerList", "nativeFeaturedGoldAppList",
        "nativeFeaturedMatrixList", "nativeFeaturedVerticalCards", "nativeFeaturedHorizontalCards",
        "nativeFeaturedHorizontalMediaCards", "nativeFeaturedHorizontalImmersiveCards",
        "nativeSearchTopAdNormalApp", "nativeSearchTopAdDetailApp", "nativeSearchTopAdRichMediaApp",
        "nativeSearchTopAdHatchApp", "nativeSearchTopAdH5App", "nativeSearchHotNews",
        "nativeSearchResultCleanQuery", "todayRecommend", "appSuggest", "appSuggestV2",
        "appSuggestV3", "appSuggestGrid", "appSuggestHorizontal", "appSuggestHorizontalV2",
        "appSuggestHorizontalV3", "appSuggestHorizontal2", "verticalMoreApps", "horizontalTopListApps",
        "littleGameAladdin", "nativeSearchCollectionApp", "nativeSearchInformationApp",
        "nativeEyeSuctionApp", "nativeSearchResultTopArea", "searchBanner", "searchTips",
        "relatedSearch", "hotSuggestion", "verticalHotWords", "horizontalHotWords",
        "verticalHotNews", "nativeGameCollection", "nativeGameRecApps", "nativeGameNewLaunchGame",
        "nativeGameCategoryList", "nativeGameTodayCard", "nativeGameBigCard", "nativeGameSmallCard",
        "nativeGameMidCard", "nativeGridGameSmallCard", "nativeGameNodeList", "nativeGameMustPlay",
        "nativeRankVerticalCards", "nativeRankListApps", "nativeUnActiveApp", "listQuickApp",
        "todayHotContentView",
    )

    fun filter(original: List<*>): List<*> = original.filterNot { item ->
        HostAccess.invoke(item ?: return@filterNot false, "getComponentType") in promotionTypes
    }

    /** The empty-query search guide page only needs the user's search history. */
    fun filterGuide(original: List<*>): List<*> = original.filter { item ->
        HostAccess.invoke(item ?: return@filter false, "getComponentType") == "searchHistory"
    }
}
