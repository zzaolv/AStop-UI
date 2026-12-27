package com.zeaolv.astop.ui

import com.zeaolv.astop.data.InMemoryAppearanceStore
import com.zeaolv.astop.designsystem.theme.AccentSource
import com.zeaolv.astop.ui.settings.AppearanceViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** 外观 ViewModel：自定义主题色、液态强度、卡片不透明度。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppearanceViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val store = InMemoryAppearanceStore()
    private val vm = AppearanceViewModel(store)

    @Test
    fun customAccentIsStoredOpaque() {
        vm.setCustomAccent(0x1234AB56)
        // 输入 alpha 为 0x12，存入后一律不透明
        assertEquals(
            AccentSource.Custom(0xFF34AB56.toInt()),
            vm.prefs.value.appearance.accent,
        )
    }

    @Test
    fun selectingPresetReplacesCustom() {
        vm.setCustomAccent(0xFF12AB34.toInt())
        vm.setAccent(AccentSource.Preset("pink"))
        assertEquals(AccentSource.Preset("pink"), vm.prefs.value.appearance.accent)
    }

    @Test
    fun liquidStrengthIsClampedToRange() {
        vm.setLiquidStrength(1.3f)
        assertEquals(1.3f, vm.prefs.value.appearance.liquidStrength, 0f)
        vm.setLiquidStrength(7f)
        assertEquals(2f, vm.prefs.value.appearance.liquidStrength, 0f)
        vm.setLiquidStrength(-1f)
        assertEquals(0f, vm.prefs.value.appearance.liquidStrength, 0f)
    }

    @Test
    fun cardOpacityIsClampedToRange() {
        vm.setCardOpacity(0.5f)
        assertEquals(0.5f, vm.prefs.value.appearance.cardOpacity, 0f)
        vm.setCardOpacity(0f)
        assertEquals(0.1f, vm.prefs.value.appearance.cardOpacity, 0f)
        vm.setCardOpacity(3f)
        assertEquals(1f, vm.prefs.value.appearance.cardOpacity, 0f)
    }

    @Test
    fun defaultsAreUnchanged() {
        assertEquals(1f, vm.prefs.value.appearance.liquidStrength, 0f)
        assertEquals(1f, vm.prefs.value.appearance.cardOpacity, 0f)
    }
}
