package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AssOverrideMode
import com.example.data.model.AudioDspConfig
import com.example.data.model.AudioEqPreset
import com.example.data.model.ChapterType
import com.example.data.model.DanmakuConfig
import com.example.data.model.DanmakuMode
import com.example.data.model.DecryptedChatMessage
import com.example.data.model.LrcLine
import com.example.data.model.MediaBookmark
import com.example.data.model.MediaChapter
import com.example.data.model.NtpSyncMetrics
import com.example.data.model.SubtitleFontOption
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.TranscodeProfile
import com.example.data.model.VideoAspectMode
import com.example.data.model.VideoColorGrade
import com.example.data.model.VideoLutPreset
import com.example.data.model.WatchPartyQueueItem
import com.example.media.LoadedSubtitleTrack
import com.example.media.LrcLyricsEngine
import com.example.media.PlayerUiSnapshot

enum class PlayerPanelType(val title: String) {
    SUBTITLES("Subtitle & Danmaku"),
    AUDIO("Audio DSP & Lyrics"),
    VIDEO("Video, LUTs & Chapters"),
    CHAT("Party Chat & Queue")
}

val SubtitleColorSwatches: List<Pair<String, Long>> = listOf(
    "White" to 0xFFFFFFFF,
    "Mint" to 0xFFCCFFEE,
    "Amber" to 0xFFFFE082,
    "Cyan" to 0xFF80DEEA,
    "Pink" to 0xFFF48FB1,
    "Black" to 0xFF000000,
    "Dark Teal" to 0xFF091A16
)

val ReactionEmojis = listOf("🔥", "😂", "😮", "👏", "❤️", "⚡")

/**
 * Adaptive Inspector Host:
 * - In landscape / wide viewports: renders a full-height 360dp scrollable right-hand drawer panel.
 * - In portrait viewports: renders a `skipPartiallyExpanded = true` full-opening ModalBottomSheet.
 * Guarantees every drawer opens completely with smooth vertical scroll and zero clipping.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerInspectorHost(
    activePanel: PlayerPanelType?,
    isLandscape: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    if (activePanel == null) return

    if (isLandscape) {
        Surface(
            modifier = Modifier
                .fillMaxHeight()
                .width(368.dp)
                .testTag("player_landscape_inspector"),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxHeight()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = activePanel.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_inspector_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close panel")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    content()
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.testTag("player_portrait_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = activePanel.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close sheet")
                    }
                }
                content()
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubtitleStudioPanelContent(
    playerState: PlayerUiSnapshot,
    styleConfig: SubtitleStyleConfig,
    danmakuConfig: DanmakuConfig,
    externalTrack: LoadedSubtitleTrack?,
    secondaryTrack: LoadedSubtitleTrack?,
    onToggleSubtitles: (Boolean) -> Unit,
    onSelectEmbeddedTrack: (Int, Int) -> Unit,
    onPickPrimaryExternal: () -> Unit,
    onClearPrimaryExternal: () -> Unit,
    onPickSecondaryExternal: () -> Unit,
    onClearSecondaryExternal: () -> Unit,
    onUpdateStyle: (SubtitleStyleConfig) -> Unit,
    onUpdateDanmakuConfig: (DanmakuConfig) -> Unit,
    onSendDanmaku: (String, Long, DanmakuMode) -> Unit,
    onAutoSync: () -> Unit
) {
    // Live Mini Preview
    SubtitleLivePreviewBox(styleConfig = styleConfig)

    // Master Toggle
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Subtitles, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Text("Subtitles Enabled", style = MaterialTheme.typography.titleSmall)
        }
        Switch(
            checked = playerState.subtitlesEnabled,
            onCheckedChange = onToggleSubtitles,
            modifier = Modifier.testTag("subtitles_master_switch")
        )
    }

    // External & Dual Subtitles
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = onPickPrimaryExternal,
            modifier = Modifier.weight(1f).testTag("load_external_subtitle_button")
        ) {
            Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                externalTrack?.name?.take(12) ?: "Load ASS/SRT",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (externalTrack != null) {
            OutlinedButton(onClick = onClearPrimaryExternal) {
                Text("Clear")
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Dual Subtitles", style = MaterialTheme.typography.labelLarge)
            Text(
                secondaryTrack?.name ?: "Load a 2nd track for top-screen translation",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        OutlinedButton(onClick = onPickSecondaryExternal) {
            Text(if (secondaryTrack == null) "2nd Track" else "Swap")
        }
        if (secondaryTrack != null) {
            Spacer(Modifier.width(6.dp))
            Switch(
                checked = styleConfig.dualSubtitleEnabled,
                onCheckedChange = { onUpdateStyle(styleConfig.copy(dualSubtitleEnabled = it)) }
            )
        }
    }

    // Embedded Tracks
    if (playerState.subtitleTracks.isNotEmpty()) {
        Text("Embedded Tracks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            playerState.subtitleTracks.forEach { track ->
                FilterChip(
                    selected = track.selected && externalTrack == null,
                    onClick = { onSelectEmbeddedTrack(track.groupIndex, track.trackIndex) },
                    label = { Text(track.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // ASS Layout & Override Mode
    Text("ASS Typesetting & Board Layout", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AssOverrideMode.entries.forEach { mode ->
            val selected = styleConfig.assOverrideMode == mode
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(
                    1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onUpdateStyle(styleConfig.copy(assOverrideMode = mode)) }
                    .testTag("ass_mode_${mode.name.lowercase()}")
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        mode.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        mode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    // Font Family Picker
    Text("Subtitle Font", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SubtitleFontOption.entries.forEach { font ->
            FilterChip(
                selected = styleConfig.fontOption == font,
                onClick = { onUpdateStyle(styleConfig.copy(fontOption = font)) },
                label = { Text(font.label) }
            )
        }
    }

    // Size, Outline Width, Shadow, Background Opacity, Bottom Padding
    LabeledSlider(
        label = "Font Size",
        valueText = "${styleConfig.fontSizeSp.toInt()} sp",
        value = styleConfig.fontSizeSp,
        range = 12f..38f,
        onValueChange = { onUpdateStyle(styleConfig.copy(fontSizeSp = it)) }
    )
    LabeledSlider(
        label = "Border / Outline Width",
        valueText = String.format("%.1f dp", styleConfig.outlineWidthDp),
        value = styleConfig.outlineWidthDp,
        range = 0f..5f,
        onValueChange = { onUpdateStyle(styleConfig.copy(outlineWidthDp = it, outlineEnabled = it > 0.1f)) }
    )
    LabeledSlider(
        label = "Drop Shadow Depth",
        valueText = String.format("%.1f dp", styleConfig.shadowDepthDp),
        value = styleConfig.shadowDepthDp,
        range = 0f..5f,
        onValueChange = { onUpdateStyle(styleConfig.copy(shadowDepthDp = it)) }
    )
    LabeledSlider(
        label = "Background Box Opacity",
        valueText = "${(styleConfig.backgroundOpacity * 100).toInt()}%",
        value = styleConfig.backgroundOpacity,
        range = 0f..0.9f,
        onValueChange = { onUpdateStyle(styleConfig.copy(backgroundOpacity = it)) }
    )
    LabeledSlider(
        label = "Bottom Placement Margin",
        valueText = "${styleConfig.bottomPaddingDp.toInt()} dp",
        value = styleConfig.bottomPaddingDp,
        range = 4f..110f,
        onValueChange = { onUpdateStyle(styleConfig.copy(bottomPaddingDp = it)) }
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("Bold Text", style = MaterialTheme.typography.labelLarge)
        Switch(
            checked = styleConfig.boldText,
            onCheckedChange = { onUpdateStyle(styleConfig.copy(boldText = it)) }
        )
    }

    // Colors
    ColorSwatchRow(
        title = "Text Color",
        selectedArgb = styleConfig.textColorArgb,
        onSelect = { onUpdateStyle(styleConfig.copy(textColorArgb = it)) }
    )
    ColorSwatchRow(
        title = "Outline / Border Color",
        selectedArgb = styleConfig.outlineColorArgb,
        onSelect = { onUpdateStyle(styleConfig.copy(outlineColorArgb = it)) }
    )

    // Sync Offset Nudge
    Text(
        "Timing Sync: ${if (styleConfig.syncOffsetMs >= 0) "+" else ""}${styleConfig.syncOffsetMs} ms",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { onUpdateStyle(styleConfig.copy(syncOffsetMs = styleConfig.syncOffsetMs - 250L)) }, modifier = Modifier.weight(1f)) {
            Text("-250")
        }
        OutlinedButton(onClick = { onUpdateStyle(styleConfig.copy(syncOffsetMs = 0L)) }, modifier = Modifier.weight(1f)) {
            Text("0ms")
        }
        OutlinedButton(onClick = { onUpdateStyle(styleConfig.copy(syncOffsetMs = styleConfig.syncOffsetMs + 250L)) }, modifier = Modifier.weight(1f)) {
            Text("+250")
        }
        if (externalTrack != null) {
            Button(onClick = onAutoSync) { Text("Auto") }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // Danmaku Bullet Comments Studio
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Danmaku Bullet Comments", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text("Timed 120fps scrolling comments over video", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = danmakuConfig.enabled,
            onCheckedChange = { onUpdateDanmakuConfig(danmakuConfig.copy(enabled = it)) },
            modifier = Modifier.testTag("danmaku_enabled_switch")
        )
    }
    if (danmakuConfig.enabled) {
        LabeledSlider(
            label = "Danmaku Opacity",
            valueText = "${(danmakuConfig.opacity * 100).toInt()}%",
            value = danmakuConfig.opacity,
            range = 0.25f..1.0f,
            onValueChange = { onUpdateDanmakuConfig(danmakuConfig.copy(opacity = it)) }
        )
        LabeledSlider(
            label = "Scroll Speed",
            valueText = "${String.format("%.1f", danmakuConfig.speedMultiplier)}x",
            value = danmakuConfig.speedMultiplier,
            range = 0.6f..1.8f,
            onValueChange = { onUpdateDanmakuConfig(danmakuConfig.copy(speedMultiplier = it)) }
        )
        var danmakuDraft by remember { mutableStateOf("") }
        var selectedMode by remember { mutableStateOf(DanmakuMode.SCROLL) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DanmakuMode.entries.forEach { m ->
                FilterChip(
                    selected = selectedMode == m,
                    onClick = { selectedMode = m },
                    label = { Text(m.label) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = danmakuDraft,
                onValueChange = { danmakuDraft = it.take(120) },
                placeholder = { Text("Fire timed bullet comment…") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("danmaku_input")
            )
            IconButton(
                onClick = {
                    if (danmakuDraft.isNotBlank()) {
                        onSendDanmaku(danmakuDraft.trim(), 0xFFCCFFEE, selectedMode)
                        danmakuDraft = ""
                    }
                },
                modifier = Modifier.testTag("danmaku_send_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send Danmaku", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioStudioPanelContent(
    playerState: PlayerUiSnapshot,
    audioDsp: AudioDspConfig,
    lrcLines: List<LrcLine>,
    onSelectAudioTrack: (Int, Int) -> Unit,
    onSelectEqPreset: (AudioEqPreset) -> Unit,
    onSetVolumeBoost: (Int) -> Unit,
    onSetAudioDelay: (Long) -> Unit,
    onUpdateAudioDsp: (AudioDspConfig) -> Unit,
    onPickLrcFile: () -> Unit,
    onClearLrc: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onSelectTranscode: (TranscodeProfile) -> Unit
) {
    if (playerState.audioTracks.isNotEmpty()) {
        Text("Audio Tracks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            playerState.audioTracks.forEach { track ->
                FilterChip(
                    selected = track.selected,
                    onClick = { onSelectAudioTrack(track.groupIndex, track.trackIndex) },
                    label = { Text(track.label) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Equalizer, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text("Hardware Equalizer", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AudioEqPreset.entries.forEach { preset ->
            FilterChip(
                selected = playerState.eqPreset == preset,
                onClick = { onSelectEqPreset(preset) },
                label = { Text(preset.label) }
            )
        }
    }

    LabeledSlider(
        label = "Night Volume Boost",
        valueText = "${playerState.volumeBoostPercent}%",
        value = playerState.volumeBoostPercent.toFloat(),
        range = 100f..200f,
        onValueChange = { onSetVolumeBoost(it.toInt()) }
    )

    // Audio Delay Calibration
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Audio Delay: ${playerState.audioDelayMs} ms", style = MaterialTheme.typography.labelLarge)
        }
        Row {
            IconButton(onClick = { onSetAudioDelay(playerState.audioDelayMs - 50L) }) {
                Icon(Icons.Rounded.Remove, contentDescription = "Decrease audio delay")
            }
            IconButton(onClick = { onSetAudioDelay(playerState.audioDelayMs + 50L) }) {
                Icon(Icons.Rounded.Add, contentDescription = "Increase audio delay")
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // Sleep Timer with 5s Fade-out
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Nightlight, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        val sleepLabel = if (playerState.sleepTimerRemainingMs > 0L) {
            "Sleep Timer (${playerState.sleepTimerRemainingMs / 60_000L + 1}m left)"
        } else {
            "Sleep Timer (5s smooth fade-out)"
        }
        Text(sleepLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0 to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m").forEach { (mins, label) ->
            FilterChip(
                selected = (mins == 0 && playerState.sleepTimerRemainingMs == 0L),
                onClick = { onStartSleepTimer(mins) },
                label = { Text(label) }
            )
        }
    }

    Text("Stream Transcode Profile", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TranscodeProfile.entries.forEach { profile ->
            FilterChip(
                selected = playerState.transcodeProfile == profile,
                onClick = { onSelectTranscode(profile) },
                label = { Text(profile.badge) }
            )
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // Pro Hardware Audio DSP (BassBoost, Virtualizer, Night Compressor & Limiter)
    Text("Pro Hardware Audio DSP", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    LabeledSlider(
        label = "Bass Boost",
        valueText = "${audioDsp.bassBoostStrength / 10}%",
        value = audioDsp.bassBoostStrength.toFloat(),
        range = 0f..1000f,
        onValueChange = { onUpdateAudioDsp(audioDsp.copy(bassBoostStrength = it.toInt())) }
    )
    LabeledSlider(
        label = "Spatial Virtualizer",
        valueText = "${audioDsp.virtualizerStrength / 10}%",
        value = audioDsp.virtualizerStrength.toFloat(),
        range = 0f..1000f,
        onValueChange = { onUpdateAudioDsp(audioDsp.copy(virtualizerStrength = it.toInt())) }
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Night Dynamic Compressor", style = MaterialTheme.typography.labelLarge)
            Text("Tames loud explosions, clarifies whispers (API 28+)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = audioDsp.nightCompressorEnabled,
            onCheckedChange = { onUpdateAudioDsp(audioDsp.copy(nightCompressorEnabled = it)) }
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Loudness Normalizer (-16 LUFS)", style = MaterialTheme.typography.labelLarge)
            Text("Consistent perceived loudness across episodes", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = audioDsp.loudnessNormalizerEnabled,
            onCheckedChange = { onUpdateAudioDsp(audioDsp.copy(loudnessNormalizerEnabled = it)) }
        )
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // Synchronized .lrc Lyrics Studio
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("Synchronized .LRC Lyrics", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = onPickLrcFile, modifier = Modifier.testTag("load_lrc_button")) {
                Text(if (lrcLines.isEmpty()) "Load .lrc" else "Swap")
            }
            if (lrcLines.isNotEmpty()) {
                OutlinedButton(onClick = onClearLrc) { Text("Clear") }
            }
        }
    }
    if (lrcLines.isNotEmpty()) {
        val activeIdx = remember(lrcLines, playerState.positionMs / 150L) {
            LrcLyricsEngine.activeLineIndexAt(lrcLines, playerState.positionMs)
        }
        val windowStart = (activeIdx - 2).coerceAtLeast(0)
        val windowEnd = (windowStart + 7).coerceAtMost(lrcLines.lastIndex)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (idx in windowStart..windowEnd) {
                val line = lrcLines[idx]
                val isCurrent = idx == activeIdx
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSeekTo(line.startMs) }
                ) {
                    Text(
                        text = line.text,
                        style = if (isCurrent) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoToolsPanelContent(
    playerState: PlayerUiSnapshot,
    aspectMode: VideoAspectMode,
    colorGrade: VideoColorGrade,
    videoLutPreset: VideoLutPreset,
    chapters: List<MediaChapter>,
    autoSkipOpEdEnabled: Boolean,
    autoRotateVideo: Boolean,
    showStatsOverlay: Boolean,
    bookmarks: List<MediaBookmark>,
    onSelectAspectMode: (VideoAspectMode) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onToggleAutoRotate: (Boolean) -> Unit,
    onManualRotate: () -> Unit,
    onToggleAutoSkipOpEd: (Boolean) -> Unit,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onClearLoop: () -> Unit,
    onStepFrame: (Boolean) -> Unit,
    onCaptureSnapshot: () -> Unit,
    onAddBookmark: (String) -> Unit,
    onSeekToBookmark: (Long) -> Unit,
    onUpdateColorGrade: (VideoColorGrade) -> Unit,
    onSelectVideoLut: (VideoLutPreset) -> Unit,
    onToggleStats: (Boolean) -> Unit
) {
    // Aspect Ratio & Cropping
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.AspectRatio, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Video Aspect & Cropping", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        VideoAspectMode.entries.forEach { mode ->
            FilterChip(
                selected = aspectMode == mode,
                onClick = { onSelectAspectMode(mode) },
                label = { Text(mode.label) },
                modifier = Modifier.testTag("aspect_mode_${mode.name.lowercase()}")
            )
        }
    }

    // Rotation Controls
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Auto-Rotate Video", style = MaterialTheme.typography.labelLarge)
            Text("Landscape on open, Portrait on exit", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = autoRotateVideo, onCheckedChange = onToggleAutoRotate)
    }
    OutlinedButton(
        onClick = onManualRotate,
        modifier = Modifier.fillMaxWidth().testTag("manual_rotate_panel_button")
    ) {
        Icon(Icons.Rounded.ScreenRotation, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Toggle Portrait / Landscape Now")
    }

    // Playback Speed
    Text("Playback Speed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
            FilterChip(
                selected = kotlin.math.abs(playerState.playbackSpeed - speed) < 0.05f,
                onClick = { onSetSpeed(speed) },
                label = { Text("${speed}x") }
            )
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // Precision Tools: A-B Loop, Frame Step, Snapshot
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Loop, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("A-B Loop & Frame Stepping", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = onSetLoopA, modifier = Modifier.weight(1f)) {
            Text(if (playerState.loopPointAMs != null) "A ✓" else "Set A")
        }
        OutlinedButton(onClick = onSetLoopB, modifier = Modifier.weight(1f)) {
            Text(if (playerState.loopPointBMs != null) "B ✓" else "Set B")
        }
        OutlinedButton(onClick = onClearLoop, modifier = Modifier.weight(1f)) {
            Text("Clear")
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { onStepFrame(false) }, modifier = Modifier.weight(1f)) {
            Text("-1 Frame")
        }
        OutlinedButton(onClick = { onStepFrame(true) }, modifier = Modifier.weight(1f)) {
            Text("+1 Frame")
        }
        Button(onClick = onCaptureSnapshot, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.CameraAlt, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Snap")
        }
    }

    // Bookmarks
    var bookmarkNote by remember { mutableStateOf("") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = bookmarkNote,
            onValueChange = { bookmarkNote = it },
            placeholder = { Text("Bookmark note...") },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
        Button(
            onClick = {
                onAddBookmark(bookmarkNote.ifBlank { "Scene @ ${formatTimeCompact(playerState.positionMs)}" })
                bookmarkNote = ""
            }
        ) {
            Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save bookmark")
        }
    }
    if (bookmarks.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            bookmarks.take(6).forEach { bm ->
                FilterChip(
                    selected = false,
                    onClick = { onSeekToBookmark(bm.positionMs) },
                    label = { Text("${formatTimeCompact(bm.positionMs)} • ${bm.note.take(16)}") }
                )
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // Chapters & Auto-Skip OP/ED
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Auto-Skip OP / ED / Recap", style = MaterialTheme.typography.labelLarge)
            Text("Detects MKV chapters & AniSkip segments", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = autoSkipOpEdEnabled, onCheckedChange = onToggleAutoSkipOpEd)
    }
    if (chapters.isNotEmpty()) {
        Text("Chapters (${chapters.size})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            chapters.forEach { ch ->
                val isActive = playerState.positionMs in ch.startMs..ch.endMs
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSeekToBookmark(ch.startMs) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                ch.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${formatTimeCompact(ch.startMs)} – ${formatTimeCompact(ch.endMs)} • ${ch.source}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (ch.type != ChapterType.CHAPTER) {
                            GlassTagPill(text = ch.type.badge)
                        }
                    }
                }
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // Cinematic Video LUTs & Eye-Care Color Grading
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Cinematic LUTs & Color Grade", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        VideoLutPreset.entries.forEach { lut ->
            FilterChip(
                selected = videoLutPreset == lut,
                onClick = { onSelectVideoLut(lut) },
                label = { Text(lut.label) },
                modifier = Modifier.testTag("video_lut_${lut.name.lowercase()}")
            )
        }
    }
    LabeledSlider(
        label = "Brightness Boost",
        valueText = "${(colorGrade.brightnessBoost * 100).toInt()}%",
        value = colorGrade.brightnessBoost,
        range = -0.25f..0.3f,
        onValueChange = { onUpdateColorGrade(colorGrade.copy(brightnessBoost = it)) }
    )
    LabeledSlider(
        label = "Warm Eye-Care Tint",
        valueText = "${(colorGrade.warmEyeCareTint * 100).toInt()}%",
        value = colorGrade.warmEyeCareTint,
        range = 0f..0.35f,
        onValueChange = { onUpdateColorGrade(colorGrade.copy(warmEyeCareTint = it)) }
    )
    if (!colorGrade.isNeutral || videoLutPreset != VideoLutPreset.ORIGINAL) {
        OutlinedButton(onClick = {
            onUpdateColorGrade(VideoColorGrade())
            onSelectVideoLut(VideoLutPreset.ORIGINAL)
        }) {
            Text("Reset LUT & Color Filter")
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("Stats for Nerds Overlay", style = MaterialTheme.typography.labelLarge)
        Switch(checked = showStatsOverlay, onCheckedChange = onToggleStats)
    }
}

@Composable
fun WatchPartyChatPanelContent(
    messages: List<DecryptedChatMessage>,
    ntpMetrics: NtpSyncMetrics,
    roomQueue: List<WatchPartyQueueItem>,
    currentUserId: String,
    isHost: Boolean,
    onSendMessage: (String) -> Unit,
    onSendReaction: (String) -> Unit,
    onForceSync: () -> Unit,
    onRecalibrateClock: () -> Unit,
    onToggleQueueVote: (WatchPartyQueueItem) -> Unit,
    onPlayQueueItem: (WatchPartyQueueItem) -> Unit
) {
    // NTP Clock Calibration Pill
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (ntpMetrics.calibrated) "NTP Clock Synced (±${ntpMetrics.rttMs / 2}ms)" else "NTP Clock Calibrating…",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Offset ${ntpMetrics.offsetMs}ms • RTT ${ntpMetrics.rttMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(onClick = onRecalibrateClock) { Text("Sync") }
        }
    }

    // Collaborative Voting Queue Mini-Section
    if (roomQueue.isNotEmpty()) {
        Text("Up-Next Voting Queue (${roomQueue.size})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            roomQueue.take(4).forEach { qItem ->
                val voted = currentUserId in qItem.voterUids
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(qItem.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("by ${qItem.proposedByName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilterChip(
                            selected = voted,
                            onClick = { onToggleQueueVote(qItem) },
                            label = { Text("▲ ${qItem.voteCount}") }
                        )
                        if (isHost) {
                            Spacer(Modifier.width(4.dp))
                            OutlinedButton(onClick = { onPlayQueueItem(qItem) }) { Text("Play") }
                        }
                    }
                }
            }
        }
    }

    // Quick Emoji Reaction Strip
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        ReactionEmojis.forEach { emoji ->
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .size(44.dp)
                    .clickable { onSendReaction(emoji) }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(emoji, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }

    if (isHost) {
        Button(
            onClick = onForceSync,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Icon(Icons.Rounded.Sync, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(8.dp))
            Text("Force-Sync All Viewers", color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }

    // Chat Messages
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (messages.isEmpty()) {
            Text(
                "End-to-end encrypted room chat. Say hi or tap an emoji!",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        messages.takeLast(25).forEach { msg ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        msg.senderName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(msg.plaintext, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    var draft by remember { mutableStateOf("") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            placeholder = { Text("Encrypted message…") },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = {
                if (draft.isNotBlank()) {
                    onSendMessage(draft.trim())
                    draft = ""
                }
            }
        ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send message", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value.coerceIn(range), onValueChange = onValueChange, valueRange = range)
    }
}

@Composable
fun ColorSwatchRow(
    title: String,
    selectedArgb: Long,
    onSelect: (Long) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SubtitleColorSwatches.forEach { (_, argb) ->
                val selected = selectedArgb == argb
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (selected) 3.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.35f),
                            shape = CircleShape
                        )
                        .clickable { onSelect(argb) }
                )
            }
        }
    }
}

fun formatTimeCompact(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
