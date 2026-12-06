package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.KuroLocalPrefs
import com.example.data.model.AudioEqPreset
import com.example.data.model.KuroThemePreset
import com.example.data.model.TranscodeProfile
import com.example.data.model.VideoAspectMode
import com.example.data.model.VideoLutPreset
import com.example.media.PreTranscodeState
import com.example.media.TorrentServerState
import com.example.ui.components.KuroBadge
import com.example.ui.components.KuroSurfaceCard
import com.example.ui.components.kuroBounceClick
import com.example.viewmodel.KuroViewModel
import kotlin.math.roundToInt

@Composable
internal fun SettingsSectionHeading(title: String, subtitle: String? = null) {
    Column(
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun SettingsSwitchCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    KuroSurfaceCard(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (testTag != null) it.testTag(testTag) else it },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
internal fun SettingsSliderItem(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    steps: Int = 0
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
            Text(
                valueText,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.playbackAndAudioTabItems(
    prefs: KuroLocalPrefs,
    viewModel: KuroViewModel
) {
    item(key = "pb_heading_engine") {
        SettingsSectionHeading(
            title = "Video Engine & Auto-Flow",
            subtitle = "Hardware decoding, smart resuming, chapters, and playback defaults"
        )
    }
    item(key = "pb_engine_switches") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsSwitchCard(
                title = "Hardware Video Decoding",
                subtitle = "Zero-drop GPU decoding for 4K / 10-bit HEVC & AV1 streams",
                checked = prefs.hardwareAcceleration,
                onCheckedChange = { viewModel.setHardwareAcceleration(it) }
            )
            SettingsSwitchCard(
                title = "Auto-Play Next Episode",
                subtitle = "Automatically advance through series episodes at completion",
                checked = prefs.autoPlayNextEpisode,
                onCheckedChange = { viewModel.setBooleanSetting("auto_play_next", it) }
            )
            SettingsSwitchCard(
                title = "Auto-Skip OP / ED / Recap",
                subtitle = "Uses native MKV chapters & AniSkip v2 with a 3s cancelable pill",
                checked = prefs.autoSkipOpEdEnabled,
                onCheckedChange = { viewModel.setAutoSkipOpEdEnabled(it) }
            )
            SettingsSwitchCard(
                title = "Remember Playback Speed",
                subtitle = "Keep your last selected playback speed across episodes",
                checked = prefs.rememberPlaybackSpeed,
                onCheckedChange = { viewModel.setBooleanSetting("remember_speed", it) }
            )
            SettingsSwitchCard(
                title = "Keyframe-Accurate Seeking",
                subtitle = "Exact frame precision on scrubbing (off = faster closest-keyframe jump)",
                checked = prefs.seekKeyframeAccurate,
                onCheckedChange = { viewModel.setBooleanSetting("seek_keyframe_accurate", it) }
            )
            SettingsSwitchCard(
                title = "Keep Screen On in Theater",
                subtitle = "Prevents screen timeout while playing media",
                checked = prefs.keepScreenOnInPlayer,
                onCheckedChange = { viewModel.setBooleanSetting("keep_screen_on", it) }
            )
            SettingsSwitchCard(
                title = "Show Remaining Time (-MM:SS)",
                subtitle = "Display time remaining instead of total duration on the Google seekbar",
                checked = prefs.showRemainingTime,
                onCheckedChange = { viewModel.setBooleanSetting("show_remaining_time", it) }
            )
            SettingsSwitchCard(
                title = "Stats-for-Nerds Overlay Default",
                subtitle = "Show live codec, resolution, bitrate & dropped frames telemetry",
                checked = prefs.showStatsOverlay,
                onCheckedChange = { viewModel.setShowStatsOverlay(it) }
            )
        }
    }

    item(key = "pb_sliders_card") {
        KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
            SettingsSliderItem(
                label = "Default Playback Speed",
                valueText = String.format("%.2fx", prefs.defaultPlaybackSpeed),
                value = prefs.defaultPlaybackSpeed,
                valueRange = 0.5f..2.5f,
                steps = 7,
                onValueChange = {
                    val snapped = (it * 4f).roundToInt() / 4f
                    viewModel.setFloatSetting("default_speed", snapped)
                }
            )
            SettingsSliderItem(
                label = "Manual Intro Skip Jump",
                valueText = "+${prefs.introSkipSeconds}s",
                value = prefs.introSkipSeconds.toFloat(),
                valueRange = 30f..150f,
                onValueChange = { viewModel.setIntroSkipSeconds(it.toInt()) }
            )
            SettingsSliderItem(
                label = "Mark Episode Watched At",
                valueText = "${prefs.markWatchedPercent}%",
                value = prefs.markWatchedPercent.toFloat(),
                valueRange = 75f..98f,
                onValueChange = { viewModel.setIntSetting("mark_watched_pct", it.toInt()) }
            )
            SettingsSliderItem(
                label = "Minimum Resume Threshold",
                valueText = "${prefs.resumeThresholdSeconds}s",
                value = prefs.resumeThresholdSeconds.toFloat(),
                valueRange = 0f..60f,
                onValueChange = { viewModel.setIntSetting("resume_threshold", it.toInt()) }
            )
            SettingsSliderItem(
                label = "Player HUD Auto-Hide Delay",
                valueText = "${prefs.controlsAutoHideSeconds}s",
                value = prefs.controlsAutoHideSeconds.toFloat(),
                valueRange = 2f..12f,
                steps = 9,
                onValueChange = { viewModel.setIntSetting("controls_auto_hide", it.toInt()) }
            )
        }
    }

    item(key = "pb_aspect_transcode") {
        KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
            Text("Default Aspect & Cropping", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VideoAspectMode.entries.forEach { mode ->
                    FilterChip(
                        selected = prefs.defaultAspectMode == mode,
                        onClick = { viewModel.setAspectMode(mode) },
                        label = { Text(mode.label) }
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("Streaming Transcode Profile", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TranscodeProfile.entries.forEach { profile ->
                    FilterChip(
                        selected = prefs.transcodeProfile == profile,
                        onClick = { viewModel.setTranscodeProfile(profile) },
                        label = { Text(profile.label) }
                    )
                }
            }
        }
    }

    item(key = "pb_heading_audio") {
        SettingsSectionHeading(
            title = "Audio & DSP Studio",
            subtitle = "Background audio, focus handling, EQ presets, and spatial DSP"
        )
    }

    item(key = "pb_audio_switches") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsSwitchCard(
                title = "Background Audio Playback",
                subtitle = "Keep audio playing when minimizing Kuro or locking your screen",
                checked = prefs.backgroundAudioEnabled,
                onCheckedChange = { viewModel.setBackgroundAudioEnabled(it) }
            )
            SettingsSwitchCard(
                title = "Pause on Headset Unplug",
                subtitle = "Automatically pause playback if Bluetooth or wired headphones disconnect",
                checked = prefs.pauseOnHeadsetUnplug,
                onCheckedChange = { viewModel.setBooleanSetting("pause_headset_unplug", it) }
            )
            SettingsSwitchCard(
                title = "Audio Focus Ducking",
                subtitle = "Gently lower volume instead of pausing during short notification cues",
                checked = prefs.audioFocusDucking,
                onCheckedChange = { viewModel.setBooleanSetting("audio_focus_ducking", it) }
            )
        }
    }

    item(key = "pb_audio_dsp_card") {
        val dsp = prefs.audioDsp
        KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
            Text("Audio Equalizer Preset", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AudioEqPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = prefs.audioEqPreset == preset,
                        onClick = { viewModel.setAudioEqPreset(preset) },
                        label = { Text(preset.label) }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingsSliderItem(
                label = "Night Volume Boost",
                valueText = "${prefs.nightVolumeBoostPercent}%",
                value = prefs.nightVolumeBoostPercent.toFloat(),
                valueRange = 100f..200f,
                onValueChange = { viewModel.setVolumeBoostPercent(it.toInt()) }
            )
            SettingsSliderItem(
                label = "Audio Sync Delay",
                valueText = "${if (prefs.audioDelayMs >= 0) "+" else ""}${prefs.audioDelayMs}ms",
                value = prefs.audioDelayMs.toFloat(),
                valueRange = -500f..500f,
                onValueChange = { viewModel.setAudioDelayMs((it / 25f).roundToInt() * 25L) }
            )
            SettingsSliderItem(
                label = "DSP Bass Boost Strength",
                valueText = "${dsp.bassBoostStrength / 10}%",
                value = dsp.bassBoostStrength.toFloat(),
                valueRange = 0f..1000f,
                onValueChange = { viewModel.setAudioDspConfig(dsp.copy(bassBoostStrength = it.toInt())) }
            )
            SettingsSliderItem(
                label = "DSP Spatial Virtualizer",
                valueText = "${dsp.virtualizerStrength / 10}%",
                value = dsp.virtualizerStrength.toFloat(),
                valueRange = 0f..1000f,
                onValueChange = { viewModel.setAudioDspConfig(dsp.copy(virtualizerStrength = it.toInt())) }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Night Dialogue Compressor", style = MaterialTheme.typography.labelLarge)
                    Text("Balances quiet whispers and loud explosions", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = dsp.nightCompressorEnabled,
                    onCheckedChange = { viewModel.setAudioDspConfig(dsp.copy(nightCompressorEnabled = it)) }
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Loudness Normalizer", style = MaterialTheme.typography.labelLarge)
                    Text("Keeps episode audio levels consistent", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = dsp.loudnessNormalizerEnabled,
                    onCheckedChange = { viewModel.setAudioDspConfig(dsp.copy(loudnessNormalizerEnabled = it)) }
                )
            }
        }
    }
}

internal fun LazyListScope.gesturesAndPipTabItems(
    prefs: KuroLocalPrefs,
    viewModel: KuroViewModel
) {
    item(key = "gest_heading_player") {
        SettingsSectionHeading(
            title = "Theater Touch Gestures",
            subtitle = "Opposite-side HUD sliders, scrub gestures, pinch zoom, and tap actions"
        )
    }
    item(key = "gest_player_switches") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsSwitchCard(
                title = "Right-Side Volume Drag (Left-Edge Slider)",
                subtitle = "Swipe up/down on the right half to adjust volume — slider renders on the left edge",
                checked = prefs.volumeGestureEnabled,
                onCheckedChange = { viewModel.setBooleanSetting("volume_gesture", it) }
            )
            SettingsSwitchCard(
                title = "Left-Side Brightness Drag (Right-Edge Slider)",
                subtitle = "Swipe up/down on the left half to adjust screen brightness — slider renders on the right edge",
                checked = prefs.brightnessGestureEnabled,
                onCheckedChange = { viewModel.setBooleanSetting("brightness_gesture", it) }
            )
            SettingsSwitchCard(
                title = "Horizontal Scrub Gesture",
                subtitle = "Drag left or right anywhere on video to fine-seek with live preview",
                checked = prefs.horizontalSeekGestureEnabled,
                onCheckedChange = { viewModel.setBooleanSetting("horiz_seek_gesture", it) }
            )
            SettingsSwitchCard(
                title = "Pinch-to-Zoom (Fit ↔ Crop)",
                subtitle = "Two-finger pinch toggles between Original Fit and Fill Screen Crop",
                checked = prefs.pinchToZoomGestureEnabled,
                onCheckedChange = { viewModel.setBooleanSetting("pinch_zoom_gesture", it) }
            )
            SettingsSwitchCard(
                title = "Portrait Swipe-Down to Minimize",
                subtitle = "Swipe downward in portrait player to smoothly shrink into the mini-player",
                checked = prefs.swipeDownToMinimizeEnabled,
                onCheckedChange = { viewModel.setBooleanSetting("swipe_down_minimize", it) }
            )
            SettingsSwitchCard(
                title = "Live Scrub Filmstrip Preview",
                subtitle = "Show floating thumbnail frame card while dragging the seekbar",
                checked = prefs.showFilmstripPreviewOnScrub,
                onCheckedChange = { viewModel.setBooleanSetting("show_filmstrip_scrub", it) }
            )
        }
    }

    item(key = "gest_timing_card") {
        KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
            SettingsSliderItem(
                label = "Double-Tap Seek Step",
                valueText = "${prefs.doubleTapSeekSeconds}s",
                value = prefs.doubleTapSeekSeconds.toFloat(),
                valueRange = 5f..60f,
                steps = 10,
                onValueChange = {
                    val snapped = ((it / 5f).roundToInt() * 5).coerceIn(5, 60)
                    viewModel.setIntSetting("double_tap_seek", snapped)
                }
            )
            SettingsSliderItem(
                label = "Long-Press Hold Speed Boost",
                valueText = String.format("%.2fx", prefs.longPressSpeedMultiplier),
                value = prefs.longPressSpeedMultiplier,
                valueRange = 1.25f..3.0f,
                steps = 6,
                onValueChange = {
                    val snapped = (it * 4f).roundToInt() / 4f
                    viewModel.setFloatSetting("long_press_speed", snapped)
                }
            )
            val navSensLabel = when {
                prefs.swipeGestureSensitivity <= 0.62f -> "Strict (${(prefs.swipeGestureSensitivity * 100).roundToInt()}%)"
                prefs.swipeGestureSensitivity <= 0.92f -> "Balanced (${(prefs.swipeGestureSensitivity * 100).roundToInt()}%)"
                else -> "Light (${(prefs.swipeGestureSensitivity * 100).roundToInt()}%)"
            }
            SettingsSliderItem(
                label = "Navigation Swipe Sensitivity",
                valueText = navSensLabel,
                value = prefs.swipeGestureSensitivity,
                valueRange = 0.45f..1.40f,
                onValueChange = { viewModel.setFloatSetting("swipe_sensitivity", it) }
            )
            val theaterSensLabel = when {
                prefs.playerGestureSensitivity <= 0.62f -> "Deliberate (${(prefs.playerGestureSensitivity * 100).roundToInt()}%)"
                prefs.playerGestureSensitivity <= 0.92f -> "Balanced (${(prefs.playerGestureSensitivity * 100).roundToInt()}%)"
                else -> "Responsive (${(prefs.playerGestureSensitivity * 100).roundToInt()}%)"
            }
            SettingsSliderItem(
                label = "Theater Drag Gesture Sensitivity",
                valueText = theaterSensLabel,
                value = prefs.playerGestureSensitivity,
                valueRange = 0.45f..1.40f,
                onValueChange = { viewModel.setFloatSetting("player_gesture_sensitivity", it) }
            )
        }
    }

    item(key = "gest_heading_pip_nav") {
        SettingsSectionHeading(
            title = "Picture-in-Picture & Navigation Swipes",
            subtitle = "Ultra-minimalist PiP window and fast swipe navigation"
        )
    }
    item(key = "gest_pip_nav_switches") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsSwitchCard(
                title = "Minimalist PiP Mode",
                subtitle = "Hides crowded buttons in Picture-in-Picture — shows clean video, subtitles & thin progress bar",
                checked = prefs.minimalPipMode,
                onCheckedChange = { viewModel.setBooleanSetting("minimal_pip_mode", it) },
                testTag = "setting_minimal_pip_switch"
            )
            SettingsSwitchCard(
                title = "Auto-Enter PiP on Home Leave",
                subtitle = "Automatically transition into floating PiP when leaving the active video player",
                checked = prefs.autoEnterPipOnLeave,
                onCheckedChange = { viewModel.setBooleanSetting("auto_enter_pip", it) }
            )
            SettingsSwitchCard(
                title = "Swipe Between Bottom Pages",
                subtitle = "Swipe left/right across Library, Party & More via 120Hz pager",
                checked = prefs.swipeBetweenTabsEnabled,
                onCheckedChange = { viewModel.setBooleanSetting("swipe_tabs", it) }
            )
            SettingsSwitchCard(
                title = "Swipe Between Categories & Sub-Tabs",
                subtitle = "Swipe left/right inside screens to step across filter chips and Studio sections",
                checked = prefs.swipeBetweenCategoriesEnabled,
                onCheckedChange = { viewModel.setBooleanSetting("swipe_categories", it) }
            )
            SettingsSwitchCard(
                title = "Tactile Haptic Feedback",
                subtitle = "Crisp micro-haptics on double-tap seeks, hold-speed, and swipe transitions",
                checked = prefs.hapticsEnabled,
                onCheckedChange = { viewModel.setHapticsEnabled(it) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.displayAndMotionTabItems(
    prefs: KuroLocalPrefs,
    viewModel: KuroViewModel
) {
    item(key = "disp_transition_card") {
        val transitionModes = listOf(
            "SLIDE_FADE" to "Slide + Fade",
            "FADE_ONLY" to "Fade Only",
            "SNAPPY_SCALE" to "Snappy Scale",
            "INSTANT" to "Instant"
        )
        KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
            Text("Page & Tab Transition Motion", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "Tuned for zero-lag 120Hz page switches with customizable choreography.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                transitionModes.forEach { (key, label) ->
                    FilterChip(
                        selected = prefs.pageTransitionStyle == key,
                        onClick = { viewModel.setPageTransitionStyle(key) },
                        label = { Text(label) }
                    )
                }
            }
        }
    }

    item(key = "disp_switches") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsSwitchCard(
                title = "Selective Hardware Blur Effects",
                subtitle = "GPU RenderEffect backdrop blur on modals & open Theater inspector sheets (Android 12+)",
                checked = prefs.blurEffectsEnabled,
                onCheckedChange = { viewModel.setBooleanSetting("blur_effects", it) },
                testTag = "setting_blur_effects_switch"
            )
            SettingsSwitchCard(
                title = "Native 120Hz / High Refresh Rate",
                subtitle = "Unlocks maximum display refresh rate (90/120/144Hz) for ultra-fluid motion",
                checked = prefs.highRefreshRateEnabled,
                onCheckedChange = { viewModel.setHighRefreshRateEnabled(it) }
            )
            SettingsSwitchCard(
                title = "Audio-Reactive Mint Glow",
                subtitle = "GPU draw-phase ambient glow reacting smoothly to playback rhythm",
                checked = prefs.audioReactiveGlow,
                onCheckedChange = { viewModel.setAudioReactiveGlow(it) }
            )
            SettingsSwitchCard(
                title = "Auto-Rotate Video Player",
                subtitle = "Portrait across app → Landscape on Theater open → Portrait on close",
                checked = prefs.autoRotateVideo,
                onCheckedChange = { viewModel.setAutoRotateVideo(it) }
            )
            SettingsSwitchCard(
                title = "Reduce Motion",
                subtitle = "Disables spring parallax and decorative motion for instant switching",
                checked = prefs.reduceMotionEnabled,
                onCheckedChange = { viewModel.setBooleanSetting("reduce_motion", it) }
            )
            SettingsSwitchCard(
                title = "Low-End Device Optimizer",
                subtitle = "Leaner buffers and pauses decorative Lottie, glow & blur shaders",
                checked = prefs.lowEndMode,
                onCheckedChange = { viewModel.setLowEndMode(it) }
            )
            SettingsSwitchCard(
                title = "Mini-Player Progress Bar",
                subtitle = "Show subtle live playback progress strip on the floating mini-player dock",
                checked = prefs.showMiniPlayerProgressBar,
                onCheckedChange = { viewModel.setBooleanSetting("mini_player_progress", it) }
            )
            SettingsSwitchCard(
                title = "Show Continue Watching Row",
                subtitle = "Display quick-resume carousel at the top of the Library page",
                checked = prefs.showContinueWatchingRow,
                onCheckedChange = { viewModel.setBooleanSetting("show_continue_row", it) }
            )
            SettingsSwitchCard(
                title = "Show Series Episode Count Badges",
                subtitle = "Display episode counters on grouped series posters in Library",
                checked = prefs.showSeriesEpisodeBadges,
                onCheckedChange = { viewModel.setBooleanSetting("show_episode_badges", it) }
            )
        }
    }

    item(key = "disp_lut_card") {
        KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
            Text("Default Cinematic Video LUT", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VideoLutPreset.entries.forEach { lut ->
                    FilterChip(
                        selected = prefs.videoLutPreset == lut,
                        onClick = { viewModel.setVideoLutPreset(lut) },
                        label = { Text(lut.label) }
                    )
                }
            }
        }
    }

    item(key = "custom_theme_colors_card") {
        val scheme = MaterialTheme.colorScheme
        val primarySwatches = listOf(
            0xFFCCFFEEUL.toLong() to "Mint",
            0xFF7DF9FFUL.toLong() to "Cyan",
            0xFFFF7EB6UL.toLong() to "Sakura",
            0xFFFFB74DUL.toLong() to "Amber",
            0xFFC4B5FDUL.toLong() to "Violet",
            0xFFFF5252UL.toLong() to "Crimson",
            0xFF60A5FAUL.toLong() to "Cobalt",
            0xFF34D399UL.toLong() to "Emerald",
            0xFFEAB308UL.toLong() to "Gold",
            0xFFF472B6UL.toLong() to "Rose"
        )
        val secondarySwatches = listOf(
            0xFF7AE5B8UL.toLong() to "Jade",
            0xFF38BDF8UL.toLong() to "Sky",
            0xFFF59E0BUL.toLong() to "Honey",
            0xFFA78BFAUL.toLong() to "Iris",
            0xFFFB7185UL.toLong() to "Coral",
            0xFF4ADE80UL.toLong() to "Lime",
            0xFF2DD4BFUL.toLong() to "Teal",
            0xFFE2E8F0UL.toLong() to "Silver"
        )
        val backgroundSwatches = listOf(
            0xFF000000UL.toLong() to "Pure OLED",
            0xFF050A08UL.toLong() to "Mint Void",
            0xFF0B0E14UL.toLong() to "Deep Navy",
            0xFF121016UL.toLong() to "Obsidian Plum",
            0xFF1A1E24UL.toLong() to "LCD Slate",
            0xFF161311UL.toLong() to "Espresso",
            0xFFFAF6F0UL.toLong() to "Warm Paper",
            0xFFF8FAFCUL.toLong() to "Daylight"
        )
        KuroSurfaceCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("custom_theme_color_card")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Palette, null, tint = scheme.primary)
                    Column {
                        Text("Custom Theme Colors", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Override primary accent, secondary & background on any preset",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = prefs.customThemeEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.setCustomThemeColors(
                            enabled = enabled,
                            primaryArgb = prefs.customPrimaryArgb,
                            secondaryArgb = prefs.customSecondaryArgb,
                            backgroundArgb = prefs.customBackgroundArgb
                        )
                    },
                    modifier = Modifier.testTag("custom_theme_enabled_switch")
                )
            }
            if (prefs.customThemeEnabled) {
                Spacer(Modifier.height(12.dp))
                Text("Primary Accent", style = MaterialTheme.typography.labelMedium, color = scheme.primary)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    primarySwatches.forEach { (argb, name) ->
                        val active = prefs.customPrimaryArgb == argb
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(argb.toInt()))
                                .border(
                                    width = if (active) 3.dp else 1.dp,
                                    color = if (active) scheme.onSurface else scheme.outlineVariant,
                                    shape = CircleShape
                                )
                                .clickable {
                                    viewModel.setCustomThemeColors(
                                        enabled = true,
                                        primaryArgb = argb,
                                        secondaryArgb = prefs.customSecondaryArgb,
                                        backgroundArgb = prefs.customBackgroundArgb
                                    )
                                }
                                .testTag("custom_primary_${name.lowercase()}")
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Secondary Highlight", style = MaterialTheme.typography.labelMedium, color = scheme.primary)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    secondarySwatches.forEach { (argb, name) ->
                        val active = prefs.customSecondaryArgb == argb
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(argb.toInt()))
                                .border(
                                    width = if (active) 3.dp else 1.dp,
                                    color = if (active) scheme.onSurface else scheme.outlineVariant,
                                    shape = CircleShape
                                )
                                .clickable {
                                    viewModel.setCustomThemeColors(
                                        enabled = true,
                                        primaryArgb = prefs.customPrimaryArgb,
                                        secondaryArgb = argb,
                                        backgroundArgb = prefs.customBackgroundArgb
                                    )
                                }
                                .testTag("custom_secondary_${name.lowercase()}")
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Canvas Background", style = MaterialTheme.typography.labelMedium, color = scheme.primary)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    backgroundSwatches.forEach { (argb, name) ->
                        val active = prefs.customBackgroundArgb == argb
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(argb.toInt()))
                                .border(
                                    width = if (active) 3.dp else 1.dp,
                                    color = if (active) scheme.primary else scheme.outlineVariant,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    viewModel.setCustomThemeColors(
                                        enabled = true,
                                        primaryArgb = prefs.customPrimaryArgb,
                                        secondaryArgb = prefs.customSecondaryArgb,
                                        backgroundArgb = argb
                                    )
                                }
                                .testTag("custom_bg_${name.lowercase().replace(" ", "_")}")
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        onClick = {
                            viewModel.setCustomThemeColors(
                                enabled = false,
                                primaryArgb = 0xFFCCFFEEUL.toLong(),
                                secondaryArgb = 0xFF7AE5B8UL.toLong(),
                                backgroundArgb = 0xFF000000UL.toLong()
                            )
                        }
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset to Mint Obsidian")
                    }
                }
            }
        }
    }

    item(key = "presets_heading") {
        SettingsSectionHeading(
            title = "24 Curated Theme Presets",
            subtitle = "Mint Obsidian is default • OLED dark, cinematic neon, retro LCD & light themes"
        )
    }

    val presetRows = KuroThemePreset.entries.chunked(2)
    items(presetRows, key = { row -> "preset_row_${row.first().name}" }) { rowPresets ->
        val scheme = MaterialTheme.colorScheme
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            rowPresets.forEach { preset ->
                val selected = prefs.themePreset == preset && !prefs.customThemeEnabled
                val previewSurface = Color(preset.previewSurfaceArgb.toInt())
                val previewAccent = Color(preset.previewAccentArgb.toInt())
                val previewOnSurface = if (preset.isLight) Color(0xFF14181F) else Color(0xFFF3F6F9)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = previewSurface,
                    border = BorderStroke(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) previewAccent else scheme.outlineVariant.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .kuroBounceClick(pressedScale = 0.96f) {
                            if (prefs.customThemeEnabled) {
                                viewModel.setCustomThemeColors(
                                    enabled = false,
                                    primaryArgb = prefs.customPrimaryArgb,
                                    secondaryArgb = prefs.customSecondaryArgb,
                                    backgroundArgb = prefs.customBackgroundArgb
                                )
                            }
                            viewModel.setThemePreset(preset)
                        }
                        .testTag("theme_preset_${preset.name.lowercase()}")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(previewAccent)
                                    .border(1.dp, previewOnSurface.copy(alpha = 0.25f), CircleShape)
                            )
                            if (selected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = previewAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else if (preset == KuroThemePreset.MINT_OBSIDIAN) {
                                KuroBadge(text = "DEFAULT")
                            } else if (preset.isLight) {
                                Text(
                                    "LIGHT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = previewOnSurface.copy(alpha = 0.65f),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = previewOnSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = preset.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = previewOnSurface.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (rowPresets.size == 1) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.torrentAndTranscodeTabItems(
    prefs: KuroLocalPrefs,
    torrentState: TorrentServerState,
    preTranscodeState: PreTranscodeState,
    viewModel: KuroViewModel,
    onRequestStopTorrent: () -> Unit,
    onRequestCancelTranscode: () -> Unit
) {
    item(key = "tt_torrent_heading") {
        SettingsSectionHeading(
            title = "Direct Torrent & Magnet Server",
            subtitle = "Localhost HTTP 206 streaming engine that spins up automatically on magnet links"
        )
    }

    item(key = "tt_torrent_live_card") {
        val scheme = MaterialTheme.colorScheme
        KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Hub, null, tint = scheme.primary)
                    Column {
                        Text(
                            if (torrentState.running) "Torrent Server Running" else "Torrent Server Standby",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (torrentState.running) {
                                "127.0.0.1:${torrentState.port} • ${torrentState.peersDiscovered} peers • ${torrentState.seedersReported} seeders"
                            } else {
                                "Starts automatically whenever you play a magnet:? link"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                KuroBadge(text = if (torrentState.running) "LIVE" else "IDLE")
            }
            if (torrentState.running) {
                Spacer(Modifier.height(8.dp))
                Text(
                    torrentState.statusMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.primary
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onRequestStopTorrent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Stop Torrent Server")
                }
            }
        }
    }

    item(key = "tt_torrent_switches") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsSwitchCard(
                title = "Auto-Start Torrent Server on Magnet",
                subtitle = "Automatically launch the local HTTP/206 server when opening magnet:? links",
                checked = prefs.torrentAutoStartServer,
                onCheckedChange = { viewModel.setBooleanSetting("torrent_auto_server", it) }
            )
            SettingsSwitchCard(
                title = "Sequential Piece Streaming",
                subtitle = "Prioritize first/last pieces for fast start and smooth seeking",
                checked = prefs.torrentSequentialOnly,
                onCheckedChange = { viewModel.setBooleanSetting("torrent_sequential", it) }
            )
        }
    }

    item(key = "tt_torrent_tuning") {
        val portOptions = listOf(0 to "Auto Port", 6889 to "6889", 8088 to "8088", 8990 to "8990", 9090 to "9090")
        KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
            Text("Local Torrent Server Port", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                portOptions.forEach { (port, label) ->
                    FilterChip(
                        selected = prefs.torrentServerPort == port,
                        onClick = { viewModel.setIntSetting("torrent_server_port", port) },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            SettingsSliderItem(
                label = "Max Swarm Peers",
                valueText = "${prefs.torrentMaxPeers} peers",
                value = prefs.torrentMaxPeers.toFloat(),
                valueRange = 10f..200f,
                onValueChange = { viewModel.setIntSetting("torrent_max_peers", it.toInt()) }
            )
        }
    }

    item(key = "tt_transcode_heading") {
        SettingsSectionHeading(
            title = "Pre-Playback Video Transcoding",
            subtitle = "Hardware Media3 Transformer converts MKV/streams to H.264/HEVC MP4 before opening Theater"
        )
    }

    if (preTranscodeState.active || preTranscodeState.completed) {
        item(key = "tt_transcode_live") {
            val scheme = MaterialTheme.colorScheme
            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Tune, null, tint = scheme.primary)
                        Column {
                            Text(
                                preTranscodeState.title.ifBlank { "Pre-Transcode Job" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${preTranscodeState.profileLabel} • ${preTranscodeState.statusText}",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                    KuroBadge(text = "${preTranscodeState.progressPercent}%")
                }
                if (preTranscodeState.active) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { (preTranscodeState.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onRequestCancelTranscode,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Cancel Pre-Transcoding")
                    }
                }
            }
        }
    }

    item(key = "tt_transcode_controls") {
        val targetProfiles = listOf(
            TranscodeProfile.H264_1080P_8MBPS,
            TranscodeProfile.HEVC_1080P_5MBPS,
            TranscodeProfile.H264_720P_4MBPS,
            TranscodeProfile.HEVC_720P_3MBPS,
            TranscodeProfile.H264_480P_2MBPS
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsSwitchCard(
                title = "Pre-Transcode Before Playing by Default",
                subtitle = "Show pre-transcode option prominently when launching high-bitrate episodes",
                checked = prefs.preTranscodeBeforePlayDefault,
                onCheckedChange = { viewModel.setBooleanSetting("pre_transcode_default", it) }
            )
            SettingsSwitchCard(
                title = "Save Pre-Transcodes to Workspace/transcodes/",
                subtitle = "Export finished H.264/HEVC MP4 files into your chosen Kuro Workspace folder",
                checked = prefs.preTranscodeSaveToWorkspace,
                onCheckedChange = { viewModel.setBooleanSetting("pre_transcode_save_ws", it) }
            )
            KuroSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Text("Pre-Transcode Output Profile", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    targetProfiles.forEach { profile ->
                        FilterChip(
                            selected = prefs.preTranscodeTargetProfile == profile,
                            onClick = { viewModel.setPreTranscodeTargetProfile(profile) },
                            label = { Text(profile.label) }
                        )
                    }
                }
            }
        }
    }
}
