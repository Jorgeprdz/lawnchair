/*
 * Copyright 2022, Lawnchair
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package app.lawnchair.ui.preferences.destinations

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import app.lawnchair.oneui.OneUiGlassPreferences.Surface
import app.lawnchair.ui.preferences.components.controls.GlassSurfaceControls
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lawnchair.oneui.OneUiGlassPreferences
import app.lawnchair.oneui.OneUiGlassStyle
import app.lawnchair.oneui.OneUiSearchBarPosition
import app.lawnchair.preferences.PreferenceManager
import app.lawnchair.preferences.getAdapter
import app.lawnchair.preferences.preferenceManager
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.preferenceManager2
import app.lawnchair.ui.preferences.LocalIsExpandedScreen
import app.lawnchair.ui.preferences.components.DummyLauncherBox
import app.lawnchair.ui.preferences.components.DummyLauncherLayout
import app.lawnchair.ui.preferences.components.colorpreference.ColorPreference
import app.lawnchair.ui.preferences.components.controls.ListPreference
import app.lawnchair.ui.preferences.components.controls.ListPreferenceEntry
import app.lawnchair.ui.preferences.components.controls.MainSwitchPreference
import app.lawnchair.ui.preferences.components.controls.SliderPreference
import app.lawnchair.ui.preferences.components.controls.SwitchPreference
import app.lawnchair.ui.preferences.components.controls.WarningPreference
import app.lawnchair.ui.preferences.components.createPreviewIdp
import app.lawnchair.ui.preferences.components.layout.DividerColumn
import app.lawnchair.ui.preferences.components.layout.ExpandAndShrink
import app.lawnchair.ui.preferences.components.layout.PreferenceGroup
import app.lawnchair.ui.preferences.components.layout.PreferenceColumn
import app.lawnchair.ui.preferences.components.layout.PreferenceLayout
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.Hotseat
import com.android.launcher3.R

// Keep drag values local. The real launcher sees only the final values on release.
private class DockSample(context: android.content.Context) {
    var left by mutableIntStateOf(-1)
    var right by mutableIntStateOf(-1)
    var top by mutableIntStateOf(-1)
    var bottom by mutableIntStateOf(-1)
    var radius by mutableFloatStateOf(-1f)
    var transparency by mutableIntStateOf(Surface.DOCK.transparency(context))
    var blur by mutableIntStateOf(Surface.DOCK.blur(context))
}

@Composable
fun DockPreferences(modifier: Modifier = Modifier) {
    val prefs = preferenceManager()
    val prefs2 = preferenceManager2()
    val context = LocalContext.current

    val sample = remember { DockSample(context) }
    PreferenceLayout(
        label = stringResource(R.string.dock_label),
        backArrowVisible = !LocalIsExpandedScreen.current,
        modifier = modifier,
        scrollState = null,
        verticalArrangement = Arrangement.Top,
    ) {
        if (prefs2.isHotseatEnabled.getAdapter().state.value) {
            DockPreferencesPreview(sample)
        }
        PreferenceColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(0.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val hotseatBgAdapter = prefs.hotseatBG.getAdapter()
            val backgroundMode = prefs2.hotseatBackgroundMode.getAdapter()
            val nativeMode = backgroundMode.state.value.takeIf {
                it in OneUiGlassStyle.OFF..OneUiGlassStyle.FROSTY
            } ?: OneUiGlassStyle.OFF
            val selectedMode = OneUiGlassPreferences.resolveDockStyle(context, nativeMode)

            MainSwitchPreference(adapter = prefs2.isHotseatEnabled.getAdapter(), label = stringResource(id = R.string.show_hotseat_title)) {
                PreferenceGroup(heading = stringResource(id = R.string.style)) {
                    ListPreference(
                        value = selectedMode,
                        onValueChange = { mode ->
                            OneUiGlassPreferences.clearLegacyDockStyle(context)
                            backgroundMode.onChange(mode)
                        },
                        entries = listOf(
                            ListPreferenceEntry(OneUiGlassStyle.OFF) { stringResource(R.string.dock_background_off) },
                            ListPreferenceEntry(OneUiGlassStyle.LIQUID_GLASS) { stringResource(R.string.dock_background_blur) },
                            ListPreferenceEntry(OneUiGlassStyle.FROSTY) { stringResource(R.string.dock_background_frosty) },
                        ),
                        label = stringResource(id = R.string.hotseat_background),
                    )
                    ExpandAndShrink(visible = OneUiGlassStyle.isGlass(selectedMode)) {
                        GlassSurfaceControls(Surface.DOCK) { transparency, blur ->
                            sample.transparency = transparency
                            sample.blur = blur
                        }
                    }
                    ExpandAndShrink(
                        visible = selectedMode != 0,
                    ) {
                        HotseatBackgroundSettings(prefs, prefs2, sample)
                    }
                }
                SearchBarPreference(SearchRoute.DOCK_SEARCH)
                PreferenceGroup {
                    ListPreference(
                        adapter = prefs2.hotseatQsbPosition.getAdapter(),
                        entries = listOf(
                            ListPreferenceEntry(OneUiSearchBarPosition.ABOVE_DOCK) {
                                stringResource(R.string.search_bar_position_above_dock)
                            },
                            ListPreferenceEntry(OneUiSearchBarPosition.BELOW_DOCK) {
                                stringResource(R.string.search_bar_position_below_dock)
                            },
                            ListPreferenceEntry(OneUiSearchBarPosition.BELOW_AT_A_GLANCE) {
                                stringResource(R.string.search_bar_position_below_at_a_glance)
                            },
                        ),
                        label = stringResource(R.string.search_bar_position),
                    )
                    SliderPreference(
                        label = stringResource(R.string.dock_search_offset),
                        adapter = prefs2.dockSearchOffset.getAdapter(),
                        valueRange = 0..40,
                        step = 1,
                        showUnit = "dp",
                        enabled = prefs2.hotseatQsbPosition.getAdapter().state.value ==
                            OneUiSearchBarPosition.ABOVE_DOCK,
                    )
                }
                GridSettings(prefs, prefs2)
                PreferenceGroup(heading = stringResource(id = R.string.icons)) {
                    SwitchPreference(
                        adapter = prefs2.enableLabelInDock.getAdapter(),
                        label = stringResource(id = R.string.show_labels),
                    )
                }
            }
        }
    }
}

@Composable
private fun HotseatBackgroundSettings(
    prefs: PreferenceManager,
    prefs2: PreferenceManager2,
    sample: DockSample,
) {
    DividerColumn {
        ColorPreference(preference = prefs2.hotseatBackgroundColor)
        SliderPreference(
            label = stringResource(id = R.string.hotseat_bg_corner_radius),
            adapter = prefs2.hotseatBackgroundCornerRadius.getAdapter(),
            onPreview = { sample.radius = it },
            step = 1f,
            valueRange = 0f..100f,
            showUnit = "dp",
        )
        SliderPreference(
            label = stringResource(id = R.string.hotseat_bg_horizontal_inset_left),
            adapter = prefs.hotseatBGHorizontalInsetLeft.getAdapter(),
            step = 1,
            valueRange = 0..100,
            showUnit = "%",
            onPreview = { sample.left = it.toInt() },
        )
        SliderPreference(
            label = stringResource(id = R.string.hotseat_bg_horizontal_inset_right),
            adapter = prefs.hotseatBGHorizontalInsetRight.getAdapter(),
            step = 1,
            valueRange = 0..100,
            showUnit = "%",
            onPreview = { sample.right = it.toInt() },
        )
        SliderPreference(
            label = stringResource(id = R.string.hotseat_bg_vertical_inset_top),
            adapter = prefs.hotseatBGVerticalInsetTop.getAdapter(),
            step = 1,
            valueRange = 0..100,
            showUnit = "%",
            onPreview = { sample.top = it.toInt() },
        )
        SliderPreference(
            label = stringResource(id = R.string.hotseat_bg_vertical_inset_bottom),
            adapter = prefs.hotseatBGVerticalInsetBottom.getAdapter(),
            step = 1,
            valueRange = 0..100,
            showUnit = "%",
            onPreview = { sample.bottom = it.toInt() },
        )
    }
}

@Composable
fun GridSettings(prefs: PreferenceManager, prefs2: PreferenceManager2) {
    val isFoldable = InvariantDeviceProfile.deviceType == InvariantDeviceProfile.TYPE_MULTI_DISPLAY
    val hotseatColumnsAdapter = prefs.hotseatColumns.getAdapter()
    val hotseatColumnsUnfoldedAdapter = prefs.hotseatColumnsUnfolded.getAdapter()
    val hotseatRowsAdapter = prefs.hotseatRows.getAdapter()
    val dockPagesAdapter = prefs.dockPages.getAdapter()

    PreferenceGroup(heading = stringResource(id = R.string.grid)) {
        if (isFoldable) {
            SliderPreference(
                label = stringResource(id = R.string.state_folded, stringResource(id = R.string.dock_icons)),
                adapter = hotseatColumnsAdapter,
                step = 1,
                valueRange = 3..10,
            )
            SliderPreference(
                label = stringResource(id = R.string.state_unfolded, stringResource(id = R.string.dock_icons)),
                adapter = hotseatColumnsUnfoldedAdapter,
                step = 1,
                valueRange = 3..10,
            )
            ExpandAndShrink(
                visible = hotseatColumnsAdapter.state.value > hotseatColumnsUnfoldedAdapter.state.value,
            ) {
                WarningPreference(
                    text = stringResource(id = R.string.foldable_columns_error),
                )
            }
        } else {
            SliderPreference(
                label = stringResource(id = R.string.dock_icons),
                adapter = hotseatColumnsAdapter,
                step = 1,
                valueRange = 3..10,
            )
        }
        SliderPreference(
            label = stringResource(id = R.string.dock_rows),
            adapter = hotseatRowsAdapter,
            step = 1,
            valueRange = 1..2,
        )
        SliderPreference(
            label = stringResource(id = R.string.dock_pages),
            adapter = dockPagesAdapter,
            step = 1,
            valueRange = 1..5,
        )
        SliderPreference(
            adapter = prefs2.hotseatBottomFactor.getAdapter(),
            label = stringResource(id = R.string.hotseat_bottom_space_label),
            valueRange = 0.0F..1.7F,
            step = 0.1F,
            showAsPercentage = true,
        )
        SliderPreference(
            adapter = prefs2.pageIndicatorHeightFactor.getAdapter(),
            label = stringResource(id = R.string.page_indicator_height),
            valueRange = 0.0F..1.0F,
            step = 0.1F,
            showAsPercentage = true,
        )
    }
}

@Composable
private fun ColumnScope.DockPreferencesPreview(sample: DockSample) {
    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT) {
        val context = LocalContext.current
        val prefs = preferenceManager()
        val prefs2 = preferenceManager2()

        val hotseatRows = prefs.hotseatRows
        val dockPages = prefs.dockPages
        val hotseatBgAdapter = prefs.hotseatBG.getAdapter()
        val hotseatBackgroundModeAdapter = prefs2.hotseatBackgroundMode.getAdapter()
        val nativeMode = hotseatBackgroundModeAdapter.state.value.takeIf {
            it in OneUiGlassStyle.OFF..OneUiGlassStyle.FROSTY
        } ?: OneUiGlassStyle.OFF
        val selectedMode = OneUiGlassPreferences.resolveDockStyle(context, nativeMode)

        val adapters = listOf(
            prefs2.hotseatQsbPosition.getAdapter(),
            prefs2.dockSearchOffset.getAdapter(),
            prefs2.hotseatMode.getAdapter(),
            prefs.hotseatColumns.getAdapter(),
            prefs.hotseatColumnsUnfolded.getAdapter(),
            hotseatRows.getAdapter(),
            dockPages.getAdapter(),
            prefs2.themedHotseatQsb.getAdapter(),
            prefs.hotseatQsbCornerRadius.getAdapter(),
            prefs.hotseatQsbAlpha.getAdapter(),
            prefs.hotseatQsbStrokeWidth.getAdapter(),
            prefs2.hotseatBottomFactor.getAdapter(),
            prefs2.strokeColorStyle.getAdapter(),
            prefs2.enableLabelInDock.getAdapter(),
            hotseatBgAdapter,
            hotseatBackgroundModeAdapter,
            prefs2.pageIndicatorHeightFactor.getAdapter(),
            prefs2.hotseatBackgroundColor.getAdapter(),
        )

        val left = prefs.hotseatBGHorizontalInsetLeft.getAdapter().state.value
        val right = prefs.hotseatBGHorizontalInsetRight.getAdapter().state.value
        val top = prefs.hotseatBGVerticalInsetTop.getAdapter().state.value
        val bottom = prefs.hotseatBGVerticalInsetBottom.getAdapter().state.value
        val radius = prefs2.hotseatBackgroundCornerRadius.getAdapter().state.value
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            val visibleFraction = when {
                hotseatRows.getAdapter().state.value >= 2 -> .36f
                prefs2.hotseatQsbPosition.getAdapter().state.value ==
                    OneUiSearchBarPosition.BELOW_AT_A_GLANCE -> .19f
                else -> .26f
            }
            val config = LocalConfiguration.current
            val ratio = config.screenWidthDp.toFloat() / config.screenHeightDp.coerceAtLeast(1)
            DummyLauncherBox(
                aspectRatio = ratio,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .layout { child, limits ->
                        // Measure a full phone independently of the menu's remaining height.
                        // Only the bottom band occupies space in the fixed preview slot.
                        val width = limits.maxWidth
                        val height = (width / ratio).roundToInt()
                        val phone = child.measure(Constraints.fixed(width, height))
                        val shown = (height * visibleFraction).roundToInt().coerceAtMost(limits.maxHeight)
                        layout(width, shown) { phone.place(0, shown - height) }
                    },
            ) {
                key(adapters.map { it.state.value }) {
                    // Read the pending controls here so Compose observes them even before
                    // the asynchronously bound launcher hierarchy contains its Hotseat.
                    val sampleLeft = sample.left.takeIf { it >= 0 } ?: left
                    val sampleTop = sample.top.takeIf { it >= 0 } ?: top
                    val sampleRight = sample.right.takeIf { it >= 0 } ?: right
                    val sampleBottom = sample.bottom.takeIf { it >= 0 } ?: bottom
                    val sampleRadius = sample.radius.takeIf { it >= 0f } ?: radius
                    val transparency = sample.transparency
                    val blur = sample.blur
                    DummyLauncherLayout(
                        updatePreview = { root ->
                            fun update(dock: Hotseat) {
                                dock.previewDock(
                                    sampleLeft, sampleTop, sampleRight, sampleBottom,
                                    sampleRadius, transparency, blur,
                                )
                            }
                            val dock = root.findViewById<Hotseat>(R.id.hotseat)
                            if (dock != null) {
                                update(dock)
                            } else {
                                (root as? app.lawnchair.views.LauncherPreviewView)?.addOnReadyCallback {
                                    root.findViewById<Hotseat>(R.id.hotseat)?.let { update(it) }
                                }
                            }
                        },
                        idp = createPreviewIdp { copy(numHotseatColumns = prefs.hotseatColumns.get()) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
