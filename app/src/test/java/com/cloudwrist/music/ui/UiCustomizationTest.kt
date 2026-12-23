package com.cloudwrist.music.ui

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiCustomizationTest {
    @Test
    fun customizationSurvivesReloadWithAllActiveSwitches() {
        val preferences = preferences(mutableMapOf())
        val custom = UiCustomization(
            animationMode = AnimationMode.OFF,
            lyricSpringSpeed = 160,
            lyricStaggerScale = 70,
            lyricSpacing = 18,
            lyricLetterSpacing = 6,
            backgroundStrength = 15,
            showTranslation = false,
            wordHighlight = false,
            preferWordSyncedLyrics = false,
            edgeFade = true,
            fluidDrift = true,
            keepLyricsScreenOn = false,
            powerSavingMode = PowerSavingMode.ON,
            coverDuration = 0,
            fadeDuration = 220,
            progressDuration = 600,
            pressShrink = 9,
            slideDistance = 35,
            fluidPeriod = 40,
            fluidAmplitude = 8,
            watchInputMode = WatchInputMode.XIAOMI_WATCH5,
            rotaryAction = RotaryAction.PROGRESS,
        )
        custom.save(preferences)
        assertEquals(custom, UiCustomization.load(preferences))
        UiCustomization().save(preferences)
        assertEquals(UiCustomization(), UiCustomization.load(preferences))
    }

    @Test
    fun corruptPreferenceValuesCannotCreateExtremeAnimations() {
        val loaded = UiCustomization.load(preferences(mutableMapOf(
            "animation_mode" to "REMOVED_STYLE",
            "lyric_spring_speed" to 999,
            "lyric_stagger_scale" to -50,
            "lyric_spacing" to 999,
            "lyric_letter_spacing" to -99,
            "background_strength" to -50,
            "cover_duration" to 9999,
            "fade_duration" to -1,
            "progress_duration" to 9999,
            "press_shrink" to 999,
            "slide_distance" to -99,
            "fluid_period" to 0,
            "fluid_amplitude" to 999,
            "power_saving_mode" to "UNKNOWN",
            "watch_input_mode" to "UNKNOWN",
            "rotary_action" to "UNKNOWN",
        )))
        assertEquals(AnimationMode.EXPRESSIVE, loaded.animationMode)
        assertEquals(220, loaded.lyricSpringSpeed)
        assertEquals(0, loaded.lyricStaggerScale)
        assertEquals(24, loaded.lyricSpacing)
        assertEquals(-5, loaded.lyricLetterSpacing)
        assertEquals(0, loaded.backgroundStrength)
        assertTrue(loaded.preferWordSyncedLyrics)
        assertTrue(loaded.edgeFade)
        assertTrue(loaded.fluidDrift)
        assertEquals(800, loaded.coverDuration)
        assertEquals(0, loaded.fadeDuration)
        assertEquals(800, loaded.progressDuration)
        assertEquals(12, loaded.pressShrink)
        assertEquals(0, loaded.slideDistance)
        assertEquals(8, loaded.fluidPeriod)
        assertEquals(10, loaded.fluidAmplitude)
        assertEquals(PowerSavingMode.SYSTEM, loaded.powerSavingMode)
        assertEquals(WatchInputMode.STANDARD, loaded.watchInputMode)
        assertEquals(RotaryAction.VOLUME, loaded.rotaryAction)
    }

    @Test
    fun powerSavingPolicyFollowsSystemOrExplicitOverride() {
        assertFalse(PowerSavingMode.SYSTEM.isEnabled(false))
        assertTrue(PowerSavingMode.SYSTEM.isEnabled(true))
        assertTrue(PowerSavingMode.ON.isEnabled(false))
        assertTrue(PowerSavingMode.ON.isEnabled(true))
        assertFalse(PowerSavingMode.OFF.isEnabled(false))
        assertFalse(PowerSavingMode.OFF.isEnabled(true))
    }

    @Test
    fun disablingMotionKeepsIndependentDurationsForReenable() {
        val saved = UiCustomization(coverDuration = 420, fadeDuration = 180, pressShrink = 0)
        val disabled = saved.copy(animationMode = AnimationMode.OFF)
        assertEquals(0, disabled.duration(disabled.coverDuration))
        assertEquals(420, disabled.copy(animationMode = AnimationMode.EXPRESSIVE).duration(disabled.coverDuration))
        assertEquals(1f, saved.pressedScale(), 0f)
        assertEquals(180, saved.duration(saved.fadeDuration))
    }

    private fun preferences(values: MutableMap<String, Any>): SharedPreferences {
        lateinit var editor: SharedPreferences.Editor
        editor = Proxy.newProxyInstance(SharedPreferences.Editor::class.java.classLoader,
            arrayOf(SharedPreferences.Editor::class.java)) { _, method, args ->
            when {
                method.name.startsWith("put") -> { values[args!![0] as String] = args[1]; editor }
                method.name == "apply" -> null
                method.name == "commit" -> true
                else -> error("Unexpected editor method: ${method.name}")
            }
        } as SharedPreferences.Editor
        return Proxy.newProxyInstance(SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java)) { _, method, args ->
            when (method.name) {
                "edit" -> editor
                "getString", "getInt", "getBoolean" -> values[args!![0]] ?: args[1]
                else -> error("Unexpected preferences method: ${method.name}")
            }
        } as SharedPreferences
    }
}
