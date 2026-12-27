package com.zeaolv.astop.data

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.zeaolv.astop.designsystem.theme.AccentPresets
import com.zeaolv.astop.designsystem.theme.AccentSource
import com.zeaolv.astop.designsystem.theme.Appearance
import org.junit.Assert.assertEquals
import org.junit.Test

/** 外观偏好的编码 / 解码：新增项缺省值、往返与夹取。 */
class AppearanceCodecTest {
    private fun roundTrip(a: Appearance): Appearance {
        val p = mutablePreferencesOf()
        AppearanceCodec.encode(p, a)
        return AppearanceCodec.decode(p).appearance
    }

    @Test
    fun oldUsersGetUnchangedDefaults() {
        val a = AppearanceCodec.decode(emptyPreferences()).appearance
        assertEquals(1f, a.liquidStrength, 0f)
        assertEquals(1f, a.cardOpacity, 0f)
        assertEquals(AccentSource.Preset(AccentPresets.DEFAULT_ID), a.accent)
    }

    @Test
    fun newFieldsRoundTrip() {
        val a =
            Appearance(
                accent = AccentSource.Custom(0xFF12AB34.toInt()),
                liquidStrength = 1.7f,
                cardOpacity = 0.35f,
            )
        assertEquals(a, roundTrip(a))
    }

    @Test
    fun switchingBackToPresetClearsCustomSeed() {
        val p = mutablePreferencesOf()
        AppearanceCodec.encode(p, Appearance(accent = AccentSource.Custom(0xFF12AB34.toInt())))
        AppearanceCodec.encode(p, Appearance(accent = AccentSource.Preset("teal")))
        assertEquals(AccentSource.Preset("teal"), AppearanceCodec.decode(p).appearance.accent)
        AppearanceCodec.encode(p, Appearance(accent = AccentSource.Dynamic))
        assertEquals(AccentSource.Dynamic, AppearanceCodec.decode(p).appearance.accent)
    }

    @Test
    fun customWithoutSeedFallsBackToDefaultPreset() {
        // 只写了 "custom" 标记、没有种子色（异常数据）：回退默认预设，不崩溃
        val p = mutablePreferencesOf()
        AppearanceCodec.encode(p, Appearance(accent = AccentSource.Custom(0xFF12AB34.toInt())))
        p.remove(androidx.datastore.preferences.core.intPreferencesKey("accent_custom"))
        assertEquals(
            AccentSource.Preset(AccentPresets.DEFAULT_ID),
            AppearanceCodec.decode(p).appearance.accent,
        )
    }

    @Test
    fun outOfRangeValuesAreClamped() {
        val a = roundTrip(Appearance(liquidStrength = 5f, cardOpacity = 0f))
        assertEquals(2f, a.liquidStrength, 0f)
        assertEquals(0.1f, a.cardOpacity, 0f)
    }
}
