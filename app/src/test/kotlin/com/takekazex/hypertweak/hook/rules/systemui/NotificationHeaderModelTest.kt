package com.takekazex.hypertweak.hook.rules.systemui

import com.takekazex.hypertweak.settings.contract.NotificationHeaderGeometryModel
import com.takekazex.hypertweak.settings.contract.NotificationHeaderModel
import com.takekazex.hypertweak.settings.contract.NotificationHeaderMotionModel

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationHeaderModelTest {
    private val weather = NotificationHeaderModel.WeatherSnapshot(
        region = "北京",
        condition = "多云",
        temperature = 25,
        rainProbability = "30"
    )

    @Test
    fun formatsAnyOrderedPairOfWeatherItemsAndDeduplicatesRepeats() {
        assertEquals(
            "9月19日 周六 · 北京 · 多云",
            NotificationHeaderModel.formatDateWeather(
                "9月19日 周六",
                weather,
                firstType = NotificationHeaderModel.WEATHER_REGION,
                secondType = NotificationHeaderModel.WEATHER_CONDITION,
                rainLabel = "降雨"
            )
        )
        assertEquals(
            "9月19日 周六 · 25° · 降雨30%",
            NotificationHeaderModel.formatDateWeather(
                "9月19日 周六",
                weather,
                firstType = NotificationHeaderModel.WEATHER_TEMPERATURE,
                secondType = NotificationHeaderModel.WEATHER_RAIN,
                rainLabel = "降雨"
            )
        )
        assertEquals(
            "9月19日 周六 · 多云",
            NotificationHeaderModel.formatDateWeather(
                "9月19日 周六",
                weather,
                firstType = NotificationHeaderModel.WEATHER_CONDITION,
                secondType = NotificationHeaderModel.WEATHER_CONDITION,
                rainLabel = "降雨"
            )
        )
        assertEquals(
            "9月19日 周六 · 北京",
            NotificationHeaderModel.formatDateWeather(
                "9月19日 周六",
                weather,
                firstType = NotificationHeaderModel.WEATHER_REGION,
                secondType = NotificationHeaderModel.WEATHER_NONE,
                rainLabel = "降雨"
            )
        )
        assertEquals(
            "9月19日 周六 · 多云",
            NotificationHeaderModel.formatDateWeather(
                "9月19日 周六",
                weather.copy(rainProbability = "--"),
                firstType = NotificationHeaderModel.WEATHER_RAIN,
                secondType = NotificationHeaderModel.WEATHER_CONDITION,
                rainLabel = "降雨"
            )
        )
    }

    @Test
    fun headerAndGradientCollapseFromTheSameScrollOffset() {
        assertEquals(-120f, NotificationHeaderMotionModel.rootTranslationY(0f, 120), 0f)
        assertEquals(55f, NotificationHeaderMotionModel.rootTranslationY(75f, 20), 0f)
        assertEquals(180f, NotificationHeaderMotionModel.remainingClipHeight(300f, 120), 0f)
        assertEquals(0f, NotificationHeaderMotionModel.remainingClipHeight(300f, 400), 0f)
    }

    @Test
    fun transformedClockOverflowExtendsHeaderWithoutDoubleCountingCurrentHeight() {
        val firstLayoutOverflow = NotificationHeaderGeometryModel.visualOverflow(
            rootHeight = 400,
            transformedContentBottom = 580
        )
        val expandedLayoutOverflow = NotificationHeaderGeometryModel.visualOverflow(
            rootHeight = 580,
            transformedContentBottom = 760
        )
        assertEquals(180, firstLayoutOverflow)
        assertEquals(firstLayoutOverflow, expandedLayoutOverflow)
        assertEquals(
            580,
            NotificationHeaderGeometryModel.requiredNotificationReserveHeight(
                stockHeaderHeight = 400,
                estimatedHeight = 420,
                visualOverflow = firstLayoutOverflow
            )
        )
        assertEquals(
            500,
            NotificationHeaderGeometryModel.requiredNotificationReserveHeight(
                stockHeaderHeight = 400,
                estimatedHeight = 500,
                visualOverflow = 0
            )
        )
    }
}
