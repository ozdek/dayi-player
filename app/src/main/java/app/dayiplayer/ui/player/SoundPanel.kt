package app.dayiplayer.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.preferredAudioLanguage
import app.dayiplayer.data.preferredTextLanguage
import app.dayiplayer.data.withAudioLanguage
import app.dayiplayer.data.withSubtitleLanguage
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.player.PlaybackEngine
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The sound track, the subtitles and the sync of both in one panel. A choice works at once and leaves the panel open, so that
 * it can be heard or seen before Back. The focus starts on [part].
 */
@Composable
internal fun SoundPanel(part: SoundPart, engine: PlaybackEngine, channel: ChannelEntity?, settings: AppSettings, onToast: (String) -> Unit, onDismiss: () -> Unit) {
    val graph = LocalGraph.current
    fun save(change: (AppSettings) -> AppSettings) { graph.appScope.launch { graph.settings.update(change) } }
    var sounds by remember { mutableStateOf(engine.audioTracks()) }
    var texts by remember { mutableStateOf(engine.textTracks()) }
    // Tracks can appear while the panel is open (a channel that just started, "Look for more sound tracks").
    LaunchedEffect(engine) { while (true) { delay(300); sounds = engine.audioTracks(); texts = engine.textTracks() } }
    val first = remember { FocusRequester() }
    fun Modifier.startsHere(here: Boolean) = if (here) focusRequester(first) else this

    SidePanel(t("Audio & subtitles"), "sound_panel", 480.dp, first, onDismiss) {
        val audio: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PanelHeading(t("Audio"))
                val forAll = settings.preferredAudioLanguage != null
                val start = sounds.indexOfFirst { it.selected }.coerceAtLeast(0)
                val here = part == SoundPart.AUDIO
                if (sounds.isEmpty()) PanelNote(t("This channel has only one audio track."))
                sounds.forEachIndexed { i, track ->
                    ChoiceRow(track.label, track.selected, Modifier.startsHere(here && i == start).testTag("choice_${track.label}"), {
                        engine.selectAudio(track)
                        if (forAll && track.language != null) save { it.withAudioLanguage(0, track.language) }
                    })
                }
                // The stream may have more tracks than the usual HLS player shows, and the setting that finds them is
                // easily missed: offered right here. Playing the channel again puts it to work.
                val hls = channel != null && (".m3u8" in channel.streamUrl.lowercase() || channel.manifestType?.contains("hls", ignoreCase = true) == true)
                val lookForMore = hls && sounds.size <= 1 && !settings.playback.hlsAllAudio
                if (lookForMore) {
                    ChoiceRow(t("Look for more sound tracks"), false, Modifier.startsHere(here && sounds.isEmpty()), {
                        save { it.copy(playback = it.playback.copy(hlsAllAudio = true)) }
                        onToast(t("Every sound track on HLS channels") + ": " + t("On"))
                        onDismiss()
                    })
                }
                ToggleRow(
                    ToggleChoice(t("Use this language for all channels"), forAll) { on ->
                        val lang = sounds.firstOrNull { it.selected }?.language
                        when {
                            !on -> save { it.withAudioLanguage(0, null) }
                            lang != null -> save { it.withAudioLanguage(0, lang) }
                            else -> onToast(t("This track has no language set"))
                        }
                    },
                    Modifier.startsHere(here && sounds.isEmpty() && !lookForMore).testTag("audio_for_all"), compact = true,
                )
            }
        }
        val subtitles: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PanelHeading(t("Subtitles"))
                val here = part == SoundPart.SUBTITLES
                // No tracks: say so, rather than a lone "Off" that can't be changed (Reddit, 5 Dec 2026).
                if (texts.isEmpty()) PanelNote(t("This channel sends no subtitles.")) else {
                    val off = texts.none { it.selected }
                    ChoiceRow(t("Off"), off, Modifier.startsHere(here && off).testTag("choice_${t("Off")}"), {
                        engine.selectText(null)
                        if (settings.subtitlesForAll) save { it.copy(subtitlesForAll = false) }
                    })
                    val start = texts.indexOfFirst { it.selected }
                    texts.forEachIndexed { i, track ->
                        ChoiceRow(track.label, track.selected, Modifier.startsHere(here && i == start).testTag("choice_${track.label}"), {
                            engine.selectText(track)
                            if (settings.subtitlesForAll) save { it.withSubtitleLanguage(0, track.language) }
                        })
                    }
                }
                ToggleRow(
                    ToggleChoice(t("Turn on for all channels"), settings.subtitlesForAll) { on ->
                        // No track chosen yet and no language saved: use the first track with a language (or the
                        // first undetermined track, which selectUndeterminedTextLanguage picks), so switching on
                        // actually selects a subtitle track instead of only enabling the track type.
                        val selected = texts.firstOrNull { it.selected }
                        val lang = if (selected != null) selected.language
                            else settings.preferredTextLanguage ?: texts.firstOrNull { it.language != null }?.language
                        save { (if (on) it.withSubtitleLanguage(0, lang) else it).copy(subtitlesForAll = on) }
                    },
                    Modifier.startsHere(here && texts.isEmpty()).testTag("subtitles_for_all"), compact = true,
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 400.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { audio(Modifier.weight(1f)); subtitles(Modifier.weight(1f)) }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { audio(Modifier.fillMaxWidth()); subtitles(Modifier.fillMaxWidth()) }
            }
        }

        PanelHeading(t("Sync"), Modifier.padding(top = 6.dp))
        val keys = LocalInputModeManager.current.inputMode != InputMode.Touch
        AudioSyncRow(settings, keys, Modifier.startsHere(part == SoundPart.AUDIO_SYNC), ::save)
        SubtitleSyncRow(channel, settings, keys, Modifier.startsHere(part == SoundPart.SUBTITLE_SYNC), ::save)
        if (keys) PanelNote(t("Left and right change the delay, OK sets it back to 0."))
    }
}

@Composable
private fun PanelNote(text: String) = Text(text, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))

/** The delay of the sound, the same for all channels; saved once the keys rest, as each save sets the player up again. */
@Composable
private fun AudioSyncRow(settings: AppSettings, keys: Boolean, modifier: Modifier, save: ((AppSettings) -> AppSettings) -> Unit) {
    var pending by remember { mutableStateOf<Int?>(null) }
    val saveNow by rememberUpdatedState { pending?.let { ms -> save { it.copy(audioOffsetMs = ms) } } }
    LaunchedEffect(pending) { if (pending != null) { delay(400); saveNow() } }
    DisposableEffect(Unit) { onDispose { if (pending != settings.audioOffsetMs) saveNow() } }
    val value = pending ?: settings.audioOffsetMs
    SyncRow(
        t("Audio"), value, "audio_sync", keys, modifier,
        onStep = { ms -> pending = (value + if (ms > 0) AUDIO_SYNC_STEP_MS else -AUDIO_SYNC_STEP_MS).coerceIn(-AUDIO_SYNC_LIMIT_MS, AUDIO_SYNC_LIMIT_MS) },
        onReset = { pending = 0 },
    )
}

/** The delay of the subtitles: tried at once, and saved for this channel or for all when the panel closes. */
@Composable
private fun SubtitleSyncRow(channel: ChannelEntity?, settings: AppSettings, keys: Boolean, modifier: Modifier, save: ((AppSettings) -> AppSettings) -> Unit) {
    val graph = LocalGraph.current
    val key = channel?.let { "${it.playlistId}:${it.stableKey}" }
    var all by remember(key) { mutableStateOf(key == null || (key !in settings.channelSubtitleOffsets && settings.subtitleOffsetMs != 0)) }
    val effective = settings.subtitleOffsetFor(key)
    var pending by remember(key) { mutableStateOf<Int?>(null) }
    DisposableEffect(key) {
        onDispose {
            val ms = pending ?: return@onDispose
            val forAll = all
            graph.appScope.launch {
                graph.settings.update { s ->
                    if (forAll || key == null) s.withSubtitleOffsets(ms, s.channelSubtitleOffsets - (key ?: ""))
                    else s.withSubtitleOffsets(channels = if (ms == s.subtitleOffsetMs) s.channelSubtitleOffsets - key else s.channelSubtitleOffsets + (key to ms))
                }
                withContext(Dispatchers.Main) { graph.player.trySubtitleOffset(null) }
            }
        }
    }
    fun set(ms: Int) { pending = ms; graph.player.trySubtitleOffset(ms) }
    val value = pending ?: effective
    SyncRow(
        t("Subtitles"), value, "subtitle_sync", keys, modifier,
        onStep = { ms -> set((value + ms).coerceIn(-SUBTITLE_SYNC_LIMIT_MS, SUBTITLE_SYNC_LIMIT_MS)) },
        onReset = { set(0) },
    )
    key?.let {
        ToggleRow(
            ToggleChoice(t("Apply to all channels"), all) { on ->
                all = on
                if (on) {
                    val now = pending ?: effective
                    pending = null
                    save { s -> s.withSubtitleOffsets(now, s.channelSubtitleOffsets - it) }
                }
            },
            Modifier.testTag("subtitle_sync_for_all"), compact = true,
        )
    }
}

private const val AUDIO_SYNC_STEP_MS = 50
private const val AUDIO_SYNC_LIMIT_MS = 500

/**
 * One delay. With a remote ([keys]) it is one row: Left and Right change it, faster while held, and OK sets it back to 0.
 * On touch screens it has a − and a + button, and a tap on the value sets it back.
 */
@Composable
private fun SyncRow(label: String, value: Int, tag: String, keys: Boolean, modifier: Modifier, onStep: (Int) -> Unit, onReset: () -> Unit) {
    val name: @Composable (Modifier) -> Unit = { m -> Text(label, m, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize)) }
    val delayText: @Composable (Modifier) -> Unit = { m ->
        Text(
            subtitleSyncDeltaLabel(value), m.testTag("${tag}_value"), textAlign = TextAlign.Center, maxLines = 1,
            style = TextStyle(color = if (value == 0) Tokens.Text else Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold),
        )
    }
    if (!keys) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            name(Modifier.weight(1f))
            SyncStepButton(Icons.Rounded.Remove, "−", "${tag}_minus", compact = true, onStep = { onStep(-it) })
            FocusSurface(onClick = onReset, modifier = modifier.testTag("${tag}_reset"), shape = Tokens.SmallShape, scale = 1f) {
                delayText(Modifier.widthIn(min = 84.dp).padding(horizontal = 6.dp, vertical = 10.dp))
            }
            SyncStepButton(Icons.Rounded.Add, "+", "${tag}_plus", compact = true, onStep = { onStep(it) })
        }
        return
    }
    FocusSurface(
        onClick = onReset,
        modifier = modifier.fillMaxWidth().testTag("${tag}_row").onPreviewKeyEvent { e ->
            val direction = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> return@onPreviewKeyEvent false }
            if (e.type == KeyEventType.KeyDown) onStep(direction * subtitleSyncStepMs(e.nativeKeyEvent.eventTime - e.nativeKeyEvent.downTime))
            true
        },
        container = Tokens.Raised, shape = Tokens.SmallShape, scale = 1.02f,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            name(Modifier.weight(1f))
            val arrow = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize)
            Text("‹", style = arrow)
            delayText(Modifier.widthIn(min = 90.dp))
            Text("›", style = arrow)
        }
    }
}
