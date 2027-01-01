// Settings pages: Player, Audio, Subtitles, Rewind, films and series, and Advanced.
package app.dayiplayer.ui.settings

import app.dayiplayer.ui.player.withMultiLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.BuildConfig
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.withAudioLanguage
import app.dayiplayer.data.withSubtitleLanguage
import app.dayiplayer.data.BufferPreset
import app.dayiplayer.data.OpenSubtitlesPrefs
import app.dayiplayer.data.DisplayMode
import app.dayiplayer.data.PlayerEngineChoice
import app.dayiplayer.data.REAR_PERCENT_RANGE
import app.dayiplayer.data.StereoUpmixMode
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.Text
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.components.UserAgentDialog
import app.dayiplayer.ui.components.UserAgentField
import app.dayiplayer.ui.components.rememberUserAgentPicker
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Viewing → Player: the picture, loading, and what happens when a channel fails. */
@Composable
internal fun PlayerPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    SectionColumn {
        Heading(t("Picture"))
        ToggleRow(t("Always highest quality"), settings.highestQuality, { update { it.copy(highestQuality = !it.highestQuality) } }, tag = "setting_highest_quality", caption = t("Off: automatic — the quality follows your connection."))
        ValueRow(t("Display mode"), settings.displayMode.label, "setting_display_mode") { update { it.copy(displayMode = DisplayMode.entries.after(it.displayMode)) } }
        ValueRow(t("Zoom"), "${settings.zoomPercent}%", "setting_zoom") { update { it.copy(zoomPercent = listOf(100, 110, 120, 130, 140, 150).after(it.zoomPercent)) } }
        ToggleRow(t("Match TV refresh rate to video"), settings.matchRefreshRate, { update { it.copy(matchRefreshRate = !it.matchRefreshRate) } }, tag = "setting_afr", caption = t("Switches the TV to each channel's frame rate (50 Hz for 25 or 50 fps, 60 Hz for 30 or 60 fps), which removes judder; the screen may blink when it switches."))
        ToggleRow(t("Black screen while switching channels"), settings.blackOnSwitch, { update { it.copy(blackOnSwitch = !it.blackOnSwitch) } }, tag = "setting_black")
        Heading(t("Window and background"))
        // More Multi-view layouts (Reddit, dberthia; D#122): one press moves to the next.
        val layout = app.dayiplayer.ui.player.multiLayout(settings.multiView.big, settings.multiView.two, settings.multiView.layout)
        val layoutName = when (layout) {
            app.dayiplayer.ui.player.MultiLayout.GRID -> t("Four equal pictures")
            app.dayiplayer.ui.player.MultiLayout.BIG -> t("One big picture and three small")
            app.dayiplayer.ui.player.MultiLayout.TWO -> t("Two pictures side by side")
            app.dayiplayer.ui.player.MultiLayout.BIG_TWO -> t("One big picture and two small")
            app.dayiplayer.ui.player.MultiLayout.PIP -> t("A small picture over a big one")
        }
        ValueRow(t("Multi-view"), layoutName, "setting_multiview_layout") {
            update { s -> s.withMultiLayout(app.dayiplayer.ui.player.MultiLayout.entries.after(layout)) }
        }
        if (app.dayiplayer.pipSupported) {
            ToggleRow(t("Picture-in-picture when Home is pressed"), settings.pipOnHome, { update { it.copy(pipOnHome = !it.pipOnHome) } }, tag = "setting_pip_home")
        }
        // Phones and tablets only: on TVs it would lag and fail.
        if (app.dayiplayer.ui.LocalFormFactor.current != app.dayiplayer.ui.FormFactor.TV) {
            val bgContext = androidx.compose.ui.platform.LocalContext.current
            // Android 13+: the notification with play/pause and stop needs this permission.
            val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
            ToggleRow(t("Keep playing in the background"), settings.backgroundPlayback, {
                val turningOn = !settings.backgroundPlayback
                update { it.copy(backgroundPlayback = !it.backgroundPlayback) }
                if (turningOn && android.os.Build.VERSION.SDK_INT >= 33 &&
                    bgContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }, tag = "setting_background_playback", caption = t("Leaving Dayı Player or turning the screen off keeps the sound playing, with play/pause in the notification."))
        }
        // Sofiane: channels go straight to the player picked the first time; turning this off forgets it (the next pick asks again).
        val externalContext = androidx.compose.ui.platform.LocalContext.current
        ToggleRow(t("Always open channels in another player"), settings.alwaysExternalPlayer, { app.dayiplayer.player.ExternalPlayer.forget(externalContext); update { it.copy(alwaysExternalPlayer = !it.alwaysExternalPlayer) } }, tag = "setting_external")
    }
}

/** Viewing → Audio. */
@Composable
internal fun AudioPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    var pickingSlot by remember { mutableStateOf<Int?>(null) }
    SectionColumn {
        Heading(t("Language"))
        ValueRow(t("Preferred audio 1"), languageValue(settings.audioLanguages, 0), "setting_audio_lang") { pickingSlot = 0 }
        ValueRow(t("Preferred audio 2"), languageValue(settings.audioLanguages, 1), "setting_audio_lang_2") { pickingSlot = 1 }
        ValueRow(t("Preferred audio 3"), languageValue(settings.audioLanguages, 2), "setting_audio_lang_3") { pickingSlot = 2 }
        Caption(t("Films and series list only the sound in these languages, with the rest under \"All audio tracks\"."))
        Heading(t("Output"))
        ToggleRow(t("Prefer surround sound (5.1/7.1) when a channel has it"), settings.preferSurround, { update { it.copy(preferSurround = !it.preferSurround) } }, tag = "setting_surround")
        if (!app.dayiplayer.BuildConfig.LEGACY) { // the legacy build (Fire OS 5) has no 5.1 probing
            ValueRow(t("Upmix stereo to 5.1"), settings.stereoUpmixMode.label, "setting_stereo_upmix",
                caption = t("Requires 5.1 PCM output. Passthrough skips the effect. Tunneling is suspended while upmix is on.")) {
                update { it.copy(stereoUpmixMode = StereoUpmixMode.entries.after(it.stereoUpmixMode)) }
            }
            if (settings.stereoUpmixMode == StereoUpmixMode.FULL_STEREO) {
                fun adjustRear(delta: Int) = update {
                    it.copy(rearSpeakerPercent = (it.rearSpeakerPercent + delta).coerceIn(REAR_PERCENT_RANGE))
                }
                StepperRow(
                    tf("Rear speakers (%d%% of front level)", settings.rearSpeakerPercent), "setting_rear_level",
                    "−1%", "setting_rear_minus", { adjustRear(-1) },
                    "+1%", "setting_rear_plus", { adjustRear(1) },
                )
            }
        }
        ValueRow(
            t("Volume boost"), if (settings.playback.volumeBoostDb == 0) t("Off") else "+${settings.playback.volumeBoostDb} dB", "setting_volume_boost",
            caption = t("Louder than the TV's own maximum, for quiet channels. Passthrough skips it; tunneling is suspended while it's on."),
        ) { update { it.copy(playback = it.playback.copy(volumeBoostDb = app.dayiplayer.data.BOOST_STEPS.after(it.playback.volumeBoostDb))) } }
        ToggleRow(
            t("Night mode"), settings.playback.nightMode, { update { it.copy(playback = it.playback.copy(nightMode = !it.playback.nightMode)) } },
            tag = "setting_night_mode", caption = t("Loud parts quieter and quiet speech louder, for watching late. Passthrough skips it."),
        )
        ToggleRow(t("Audio passthrough (Dolby, DTS)"), settings.audioPassthrough, { update { it.copy(audioPassthrough = !it.audioPassthrough) } }, tag = "setting_passthrough", caption = t("Surround sound goes to the TV, soundbar or receiver as it is, when it can take it. Turn off if one gives no sound: Tiviate then decodes it."))
        ValueRow(t("Audio sync"), app.dayiplayer.ui.player.audioSyncLabel(settings.audioOffsetMs), "setting_audio_sync") {
            update { it.copy(audioOffsetMs = listOf(0, 50, 100, 150, 200, 300, 400, 500, -500, -400, -300, -200, -150, -100, -50).after(it.audioOffsetMs)) }
        }
    }
    pickingSlot?.let { slot -> PageOverlay {
        LanguagePicker(tf("Preferred audio %d", slot + 1), settings.audioLanguages.getOrNull(slot)?.ifEmpty { null }, "audio_language_dialog", { pickingSlot = null }) { language ->
            update { it.withAudioLanguage(slot, language) }
        }
    } }
}

/** The languages offered as preferred sound and subtitles. */
private val TRACK_LANGUAGES = listOf(
    "ar", "az", "bg", "bs", "cs", "da", "de", "el", "en", "es", "fa", "fi", "fr", "he", "hi", "hr", "hu", "id", "it", "ja", "ko", "ku",
    "mk", "ms", "nl", "no", "pl", "pt", "ro", "ru", "sk", "sl", "sq", "sr", "sv", "th", "tr", "uk", "ur", "vi", "zh",
)

/** A language's name in the app's language. */
private fun languageName(code: String): String {
    val app = java.util.Locale.forLanguageTag(app.dayiplayer.ui.I18n.current)
    return java.util.Locale.forLanguageTag(code).getDisplayLanguage(app).ifBlank { code }.replaceFirstChar { it.titlecase(app) }
}

/** The app's language and English first (no long way down with a remote), then the rest by name; [chosen] is always in it. */
private fun languageChoices(appLanguage: String, chosen: String?): List<String> {
    val top = listOf(appLanguage.substringBefore('-'), "en").distinct()
    val collator = java.text.Collator.getInstance(java.util.Locale.forLanguageTag(appLanguage))
    val rest = (TRACK_LANGUAGES + listOfNotNull(chosen)).distinct().filter { it !in top }
    return top + rest.sortedWith { a, b -> collator.compare(languageName(a), languageName(b)) }
}

/** What a "Preferred …" row shows for place [slot]. */
private fun languageValue(languages: List<String>, slot: Int) = languages.getOrNull(slot)?.ifEmpty { null }?.let(::languageName) ?: t("Not set")

/** The list for one "Preferred …" row: "Not set" and the languages. */
@Composable
private fun LanguagePicker(title: String, chosen: String?, tag: String, onDismiss: () -> Unit, onChoose: (String?) -> Unit) {
    androidx.activity.compose.BackHandler { onDismiss() }
    fun choose(language: String?) { onDismiss(); onChoose(language) }
    app.dayiplayer.ui.player.ChoiceDialog(
        title,
        listOf(app.dayiplayer.ui.player.Choice(t("Not set"), chosen == null) { choose(null) }) +
            languageChoices(app.dayiplayer.ui.I18n.current, chosen).map { code -> app.dayiplayer.ui.player.Choice(languageName(code), code == chosen) { choose(code) } },
        tag = tag, onDismiss = onDismiss,
    )
}

/** Viewing → Subtitles: the preferred languages, their look, and the AI ones. */
@Composable
internal fun SubtitlesPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    var pickingLanguage by remember { mutableStateOf(false) }
    var pickingSlot by remember { mutableStateOf<Int?>(null) }
    var subtitleSyncOpen by remember { mutableStateOf(false) }
    SectionColumn {
        ToggleRow(t("Subtitles on"), settings.subtitlesForAll, { update { it.copy(subtitlesForAll = !it.subtitlesForAll) } }, tag = "setting_subs_all")
        ToggleRow(t("Subtitles on for English channels"), settings.englishSubtitles, { update { it.copy(englishSubtitles = !it.englishSubtitles) } }, tag = "setting_subs_english")
        ValueRow(t("Preferred subtitle 1"), languageValue(settings.subtitleLanguages, 0), "setting_subs_language_1") { pickingSlot = 0 }
        ValueRow(t("Preferred subtitle 2"), languageValue(settings.subtitleLanguages, 1), "setting_subs_language_2") { pickingSlot = 1 }
        ValueRow(t("Preferred subtitle 3"), languageValue(settings.subtitleLanguages, 2), "setting_subs_language_3") { pickingSlot = 2 }
        Caption(t("Films and series list only the subtitles in these languages, with the rest under \"All subtitles\"."))
        OpenSubtitlesRows(settings)
        // The app's own subtitle look, each over the TV's caption setting (the default) and the channel's own style. libVLC draws its own.
        if (!app.dayiplayer.BuildConfig.VLC || settings.playerEngine != PlayerEngineChoice.VLC) {
            ValueRow(t("Subtitle size"), settings.subtitleSize.label, "setting_subtitle_size") {
                update { it.copy(subtitleSize = app.dayiplayer.data.SubtitleSize.entries.after(it.subtitleSize)) }
            }
            ValueRow(t("Subtitle position"), settings.subtitlePosition.label, "setting_subtitle_position") {
                update { it.copy(subtitlePosition = app.dayiplayer.data.SubtitlePosition.entries.after(it.subtitlePosition)) }
            }
            ValueRow(t("Subtitle background"), settings.subtitleBackground.label, "setting_subtitle_background", caption = t("Subtitles sent as pictures keep their own look.")) {
                update { it.copy(subtitleBackground = app.dayiplayer.data.SubtitleBackground.entries.after(it.subtitleBackground)) }
            }
        }
        ValueRow(t("Subtitle sync"), app.dayiplayer.ui.player.subtitleSyncDeltaLabel(settings.subtitleOffsetMs), "setting_subtitle_sync") { subtitleSyncOpen = true }
        val captionContext = androidx.compose.ui.platform.LocalContext.current
        NavRow(t("Subtitle style (TV settings)"), {
            runCatching { captionContext.startActivity(android.content.Intent(android.provider.Settings.ACTION_CAPTIONING_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }, tag = "setting_caption_style", caption = t("Subtitles use the size, colour and background chosen in the TV's caption settings."))
        AiSubtitleRows(settings, onChooseLanguage = { pickingLanguage = true })
    }
    if (subtitleSyncOpen) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { subtitleSyncOpen = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            app.dayiplayer.ui.player.SubtitleSyncDialog(
                offsetMs = settings.subtitleOffsetMs,
                onOffsetChange = { ms -> update { it.withSubtitleOffsets(ms) } },
                tag = "setting_subtitle_sync_dialog",
                onDismiss = { subtitleSyncOpen = false },
            )
        }
    }
    pickingSlot?.let { slot -> PageOverlay {
        LanguagePicker(tf("Preferred subtitle %d", slot + 1), settings.subtitleLanguages.getOrNull(slot)?.ifEmpty { null }, "subtitle_language_dialog", { pickingSlot = null }) { language ->
            update { it.withSubtitleLanguage(slot, language) }
        }
    } }
    if (pickingLanguage) PageOverlay {
        androidx.activity.compose.BackHandler { pickingLanguage = false }
        app.dayiplayer.ui.player.ChoiceDialog(
            t("Translate into"),
            app.dayiplayer.ui.I18n.LANGUAGES.map { (tag, name) ->
                app.dayiplayer.ui.player.Choice(name, tag == (settings.aiSubtitleLanguage ?: app.dayiplayer.ui.I18n.current)) {
                    pickingLanguage = false
                    update { it.copy(aiSubtitleLanguage = tag) }
                }
            },
            tag = "ai_language_dialog", onDismiss = { pickingLanguage = false },
        )
    }
}

/** Subtitles from OpenSubtitles for films and series: the viewer's key and sign-in, a test, and how to get them. */
@Composable
private fun OpenSubtitlesRows(settings: AppSettings) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val prefs = settings.openSubtitles
    var editing by remember { mutableStateOf<String?>(null) }
    var guide by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var result by remember(prefs) { mutableStateOf<String?>(null) }
    // A build with the app's own key asks only for the account; a key the viewer entered before stays visible.
    val appKey = app.dayiplayer.data.MetaEndpoints.openSubtitlesAppKey.isNotEmpty()
    fun save(transform: (OpenSubtitlesPrefs) -> OpenSubtitlesPrefs) = scope.launch { graph.settings.update { it.copy(openSubtitles = transform(it.openSubtitles)) } }
    Heading(t("Subtitles from the internet (OpenSubtitles)"))
    Caption(t("For films and series: open Subtitles in the player and choose \"Search online…\"."))
    NavRow(if (guide) t("Hide the guide") else t("How to set it up"), { guide = !guide }, tag = "setting_opensubtitles_guide")
    if (guide) {
        OpenSubtitlesGuide(appKey)
        app.dayiplayer.ui.components.PhoneKeyEntry(app.dayiplayer.data.PhoneLink.Form.OPENSUBTITLES) { f ->
            fun given(name: String) = f[name]?.ifEmpty { null }
            graph.settings.update {
                val old = it.openSubtitles
                it.copy(openSubtitles = OpenSubtitlesPrefs(given("key")?.trim() ?: old.key, given("username")?.trim() ?: old.user, given("password") ?: old.pass))
            }
        }
    }
    if (!appKey || !prefs.key.isNullOrEmpty()) {
        val open = LocalOpenSection.current
        NavRow(t("API key"), { open(Section.API_KEYS) }, tag = "setting_opensubtitles_key", caption = t("Enter it under Connected services."))
    }
    ValueRow(t("Username"), prefs.user ?: t("None"), "setting_opensubtitles_user") { editing = "user" }
    ValueRow(t("Password"), if (prefs.pass.isNullOrEmpty()) t("None") else "••••••", "setting_opensubtitles_password") { editing = "pass" }
    ActionButton(if (checking) t("Testing…") else t("Test"), {
        if (checking) return@ActionButton
        checking = true
        result = null
        scope.launch {
            result = graph.meta.checkSignIn()?.let { t(it) } ?: t("Signed in: subtitles can be downloaded.")
            checking = false
        }
    }, tag = "setting_opensubtitles_test")
    result?.let { Caption(it) }
    editing?.let { field ->
        val title = when (field) {
            "user" -> t("Username")
            else -> t("Password")
        }
        val value = when (field) {
            "user" -> prefs.user
            else -> prefs.pass
        }
        app.dayiplayer.ui.organise.TextInputDialog(
            title, title, value.orEmpty(),
            onSave = { typed ->
                editing = null
                save {
                    when (field) {
                        "user" -> it.copy(user = typed.trim().ifEmpty { null })
                        else -> it.copy(pass = typed.ifEmpty { null })
                    }
                }
            },
            onCancel = { editing = null }, tag = "opensubtitles_dialog", password = field != "user",
            keyboardType = if (field == "user") androidx.compose.ui.text.input.KeyboardType.Text else androidx.compose.ui.text.input.KeyboardType.Password,
            clearable = true,
        )
    }
}

/** The account (and, without the app's own, the API key), step by step (also in docs/API_KEYS.md). */
@Composable
private fun OpenSubtitlesGuide(appKey: Boolean) {
    Column(
        Modifier.fillMaxWidth().background(Tokens.Cell, Tokens.corners(RoundedCornerShape(24.dp))).padding(20.dp).testTag("opensubtitles_guide_text"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val step = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize)
        Text(t("1. Create a free account on opensubtitles.com."), style = step)
        if (appKey) {
            Text(t("2. Enter your username (not the email address) and password here, then press Test."), style = step)
        } else {
            Text(t("2. Signed in there, open opensubtitles.com/consumers, add a consumer (any name, anonymous downloads on) and enter its API key under Connected services."), style = step)
            Text(t("3. Enter your username (not the email address) and password here, then press Test."), style = step)
        }
        Caption(t("Downloads count on your account and are limited per day."))
    }
}

/** Subtitles translated or made by the viewer's AI service; without a service, one row that leads to choosing it. */
@Composable
private fun AiSubtitleRows(settings: AppSettings, onChooseLanguage: () -> Unit) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val service = settings.aiService
    Heading(t("AI assistant"))
    if (service != app.dayiplayer.data.ai.AiService.OFF) {
        // AI subtitles: their own switch, off until turned on (owner: "give option to on off ai subtitle").
        ToggleRow(
            t("Translate subtitles with AI"), settings.aiSubtitles,
            { scope.launch { graph.settings.update { it.copy(aiSubtitles = !it.aiSubtitles) } } },
            tag = "setting_ai_subtitles",
            caption = t("Subtitles that are on are translated as they appear. Each new line is one short question to the AI service, so a quick, cheap model is best. Subtitles sent as pictures stay as they are."),
        )
        if (settings.aiSubtitles) ToggleRow(
            t("Show the original above the translation"), settings.aiSubtitlesBilingual,
            { scope.launch { graph.settings.update { it.copy(aiSubtitlesBilingual = !it.aiSubtitlesBilingual) } } },
            tag = "setting_ai_subtitles_bilingual",
        )
        ToggleRow(
            t("Live subtitles from the sound (test)"), settings.aiLiveSubtitles,
            { scope.launch { graph.settings.update { it.copy(aiLiveSubtitles = !it.aiLiveSubtitles) } } },
            tag = "setting_ai_live_subtitles",
            caption = t("Turns what's said into subtitles, a few seconds behind the speech. While it's on, the channel's sound goes to the AI service's speech-to-text (OpenAI, Groq, or another that offers it; Claude has none)."),
        )
        if (settings.aiLiveSubtitles) {
            if (service.isClaude) InfoRow(t("Claude has no speech-to-text: choose OpenAI, Groq or another service for live subtitles."), color = Tokens.Danger)
            else {
                var speech by remember(settings.aiSpeechModel) { mutableStateOf(settings.aiSpeechModel.orEmpty()) }
                TvTextField(
                    t("Speech model"), speech, { v -> speech = v; scope.launch { graph.settings.update { it.copy(aiSpeechModel = v.trim().ifEmpty { null }) } } },
                    Modifier.fillMaxWidth(), tag = "ai_speech_model", hint = app.dayiplayer.data.ai.speechModelFor(settings.copy(aiSpeechModel = null)) ?: "whisper-1",
                )
            }
        }
        if (settings.aiSubtitles) {
            ValueRow(
                t("Translate into"),
                app.dayiplayer.ui.I18n.LANGUAGES.firstOrNull { it.first == (settings.aiSubtitleLanguage ?: app.dayiplayer.ui.I18n.current) }?.second ?: (settings.aiSubtitleLanguage ?: app.dayiplayer.ui.I18n.current),
                "setting_ai_subtitle_language",
            ) { onChooseLanguage() }
        }
        return
    }
    NavRow(t("Translate subtitles with AI"), { settingsOpenSection(Section.API_KEYS.english, "setting_ai_service") }, tag = "setting_ai_subtitles", caption = t("Choose an AI service first, in Settings → Connected services and AI."))
}

/** Viewing → Rewind, films and series. */
@Composable
internal fun ArchivePage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    SectionColumn {
        ToggleRow(t("Rewind live TV"), settings.liveRewind, { update { it.copy(liveRewind = !it.liveRewind) } }, tag = "setting_live_rewind")
        if (settings.liveRewind) {
            ValueRow(t("Keep the last"), tf("%d min", settings.liveRewindMinutes), "setting_live_rewind_minutes") {
                update { it.copy(liveRewindMinutes = listOf(15, 30, 60, 120).after(it.liveRewindMinutes)) }
            }
        }
        Caption(t("Pause and go back on any live channel: Dayı Player keeps the last minutes on the device while you watch (about 1 GB an hour in HD). Channels take a moment longer to start."))
        // GitHub #53: how far Left/Right skip in the archive (to jump past adverts).
        ValueRow(t("Skip with Left/Right in the archive"), settings.archiveSkipSec.let { if (it < 60) tf("%d s", it) else tf("%d min", it / 60) }, "setting_archive_skip",
            caption = t("Also while live TV is paused or rewound."),
        ) {
            update { it.copy(archiveSkipSec = listOf(5, 10, 15, 30, 60, 120, 300).after(it.archiveSkipSec)) }
        }
        // GitHub #105 (Denio-7): the corner badge while the archive plays can go.
        ToggleRow(t("Show \"Catch-up\" in the corner while the archive plays"), settings.catchupBadge, { update { it.copy(catchupBadge = !it.catchupBadge) } }, tag = "setting_catchup_badge")
        ToggleRow(t("Try catch-up even when the playlist says nothing about it"), settings.catchupGuess, { update { it.copy(catchupGuess = !it.catchupGuess) } }, tag = "setting_catchup_guess")
    }
}

/** Films, sports and radio → Films and series. */
@Composable
internal fun FilmsPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    var pickLanguage by remember { mutableStateOf(false) }
    if (pickLanguage) {
        androidx.activity.compose.BackHandler { pickLanguage = false }
        fun pick(tag: String?) {
            pickLanguage = false
            update { it.copy(online = it.online.copy(infoLanguage = tag)) }
        }
        app.dayiplayer.ui.player.ChoiceDialog(
            title = t("Language of film and series information"),
            choices = listOf(app.dayiplayer.ui.player.Choice(t("Same as the app"), settings.online.infoLanguage == null) { pick(null) }) +
                app.dayiplayer.ui.I18n.LANGUAGES.map { (tag, name) -> app.dayiplayer.ui.player.Choice(name, settings.online.infoLanguage == tag) { pick(tag) } },
            tag = "info_language_dialog",
            onDismiss = { pickLanguage = false },
        )
        return
    }
    SectionColumn {
        var pickLists by remember { mutableStateOf(false) }
        val playlists by graph.playlists.playlists.collectAsStateWithLifecycle(emptyList())
        val picked = playlists.filter { it.enabled && it.id.toString() in settings.library.playlists }
        ValueRow(
            t("Playlists for films and series"),
            when {
                settings.library.allPlaylists -> t("All playlists")
                picked.size > 1 -> tf("%s playlists", picked.size)
                else -> picked.firstOrNull()?.name ?: t("The playlist in use")
            },
            "setting_library_playlists",
            caption = t("Films and series from one, several or all of your playlists, and sources to choose from."),
        ) { pickLists = true }
        if (pickLists) app.dayiplayer.ui.library.LibraryPlaylistDialog(settings) { pickLists = false }
        ToggleRow(t("Merge copies of a film or series"), settings.library.mergeCopies, { update { it.copy(library = it.library.copy(mergeCopies = !it.library.mergeCopies)) } }, tag = "setting_library_merge", caption = t("The same title in 4K and HD, or in two playlists, shows once. Pick the source on its page."))
        ValueRow(
            t("Language of film and series information"),
            settings.online.infoLanguage?.let { tag -> app.dayiplayer.ui.I18n.LANGUAGES.firstOrNull { it.first == tag }?.second } ?: t("Same as the app"),
            "setting_info_language",
            caption = t("Descriptions, genres and cast from TMDB, with your TMDB key. What your provider sends stays as it is."),
        ) { pickLanguage = true }
        ToggleRow(t("Play the next episode automatically"), settings.autoNextEpisode, { update { it.copy(autoNextEpisode = !it.autoNextEpisode) } }, tag = "setting_auto_next")
        ToggleRow(t("Skip intro times from IntroDB"), settings.playback.introDb, { update { it.copy(playback = it.playback.copy(introDb = !it.playback.introDb)) } }, tag = "setting_intro_db", caption = t("Episodes offer Skip intro, Skip recap and, at the credits, Next episode, from times viewers share on introdb.app. To find the series, IntroDB gets its IMDb id (looked up with your TMDB key), season and episode. Your own \"Intro ends here\" comes first."))
        ToggleRow(t("Speed button for films and episodes"), settings.filmSpeed, { update { it.copy(filmSpeed = !it.filmSpeed) } }, tag = "setting_film_speed", caption = t("Play films and episodes from 0.5× to 2×. Live channels always play at normal speed."))
        ToggleRow(t("Collect film genres"), settings.menu.filmGenres, { update { it.copy(menu = it.menu.copy(filmGenres = !it.menu.filmGenres)) } }, tag = "setting_film_genres", caption = t("Most providers give a film's genre only film by film. Dayi Player asks for them slowly in the background, which can take hours for a big list. Genres appear on the Movies page as they arrive."))
        ValueRow(t("Series: Recently added shows updates from"), if (settings.seriesRecentDays == 0) t("All") else tf("The last %d days", settings.seriesRecentDays), "setting_series_recent_days") {
            scope.launch { graph.settings.update { it.copy(seriesRecentDays = listOf(0, 7, 30, 90).after(it.seriesRecentDays)) } }
        }
    }
}

/** Viewing → Advanced: decoders and the connection. */
@Composable
internal fun AdvancedPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    var ua by remember(settings.defaultUserAgent) { mutableStateOf(settings.defaultUserAgent.orEmpty()) }
    val uaPicker = rememberUserAgentPicker(ua)
    if (uaPicker.open) {
        UserAgentDialog(uaPicker, ua, { ua = it })
        return
    }
    SectionColumn {
        Heading(t("Freezing and loading"))
        val label = settings.bufferPreset.label
        ValueRow(t("Buffer size"), label, "setting_buffer", caption = t("A bigger buffer helps if channels often pause to load; a smaller one changes channels faster on a good connection.")) {
            update { it.copy(bufferPreset = nextPreset(it.bufferPreset)) }
        }
        // Reddit (azione1992): another player restarts a stream stuck loading after 5–30 s, the viewer's choice.
        ValueRow(t("Restart a channel stuck loading after"), tf("%d s", settings.stuckRestartSec), "setting_stuck_restart") {
            update { it.copy(stuckRestartSec = listOf(5, 10, 15, 20, 30).after(it.stuckRestartSec)) }
        }
        Heading(t("When a channel can't play"))
        ToggleRow(t("Play from another playlist when a channel can't play"), settings.failoverToOtherPlaylists, { update { it.copy(failoverToOtherPlaylists = !it.failoverToOtherPlaylists) } }, tag = "setting_failover")
        ToggleRow(t("Play a channel's repeats as its sources"), settings.repeatsAsSources, { update { it.copy(repeatsAsSources = !it.repeatsAsSources) } }, tag = "setting_repeats_as_sources", caption = t("Multi-source lists (one channel listed with several links) show one row; the player's Sources option picks a link."))
        // Only with repeats as sources: the player looks up a channel's other links then.
        if (settings.repeatsAsSources) {
            ToggleRow(t("Try the channel's other sources in the same list"), settings.failoverWithinPlaylist, { update { it.copy(failoverWithinPlaylist = !it.failoverWithinPlaylist) } }, tag = "setting_failover_siblings", caption = t("Multi-source lists (one channel listed with several links) play the next link when one fails."))
        }
        Heading(t("Picture or sound problem"))
        // For a channel that plays without sound or a picture that turns green: most never need these.
        ToggleRow(t("Compatible video mode"), settings.compatVideo, { update { it.copy(compatVideo = !it.compatVideo) } }, tag = "setting_compat_video", caption = t("Turn on if the picture freezes or stutters while the sound goes on (seen on Google TV Streamer): reads the stream the plain way and leaves the picture's size to the TV."))
        ToggleRow(t("Prefer software video decoder"), settings.preferSoftwareDecoder, { update { it.copy(preferSoftwareDecoder = !it.preferSoftwareDecoder) } }, tag = "setting_software")
        ToggleRow(t("Prefer software audio decoder"), settings.preferSoftwareAudio, { update { it.copy(preferSoftwareAudio = !it.preferSoftwareAudio) } }, tag = "setting_software_audio", caption = t("Turn on if a channel plays without sound or the sound stutters."))
        ToggleRow(t("Tunneled playback"), settings.tunneling, { update { it.copy(tunneling = !it.tunneling) } }, tag = "setting_tunneling")
        ToggleRow(t("Use TextureView for the video"), settings.videoTextureView, { update { it.copy(videoTextureView = !it.videoTextureView) } }, tag = "setting_texture_view", caption = t("Keeps the last picture on screen while switching (some TVs turn green without it); may cost HDR or overlays on others."))
        ToggleRow(
            t("Sync DVB subtitles to the picture (beta)"), settings.playback.syncDvbSubtitles, { update { it.copy(playback = it.playback.copy(syncDvbSubtitles = !it.playback.syncDvbSubtitles)) } }, tag = "setting_sync_dvb_subs",
            caption = t("On: subtitle pages from providers that send them on another clock are put back on the stream's clock. Off keeps the player exactly as before."),
        )
        ToggleRow(
            t("Whole pictures for the video decoder"), settings.playback.wholePictures, { update { it.copy(playback = it.playback.copy(wholePictures = !it.playback.wholePictures)) } }, tag = "setting_whole_pictures",
            caption = t("On: a .ts channel's picture reaches the decoder in one piece. Turn it off if a channel that played well doesn't any more."),
        )
        ToggleRow(
            t("Every sound track on HLS channels"), settings.playback.hlsAllAudio,
            { update { it.copy(playback = it.playback.copy(hlsAllAudio = !it.playback.hlsAllAudio)) } },
            tag = "setting_hls_all_audio",
            caption = t("For live channels that show one sound track where other players show more. Not while Rewind live TV is on."),
        )
        // Released builds have no libVLC: ExoPlayer is the only engine, so there is nothing to choose.
        if (app.dayiplayer.BuildConfig.VLC) {
            ValueRow(t("Player engine"), when (settings.playerEngine) {
                PlayerEngineChoice.EXOPLAYER -> t("ExoPlayer")
                PlayerEngineChoice.AUTO -> t("Automatic (ExoPlayer, then VLC)")
                PlayerEngineChoice.VLC -> t("VLC")
            }, "setting_player_engine") {
                update { it.copy(playerEngine = PlayerEngineChoice.entries.after(it.playerEngine)) }
            }
            Caption(t("ExoPlayer suits most channels. VLC plays some streams ExoPlayer can't; Automatic tries VLC when ExoPlayer gives up. Protected (DRM) channels and Multi-view always use ExoPlayer, and VLC has no live rewind or quality list."))
        }
        Heading(t("Connection"))
        UserAgentField(uaPicker, t("Default User-Agent (optional)"), ua, { ua = it }, tag = "setting_ua", hint = t("Leave empty to use Dayı Player's"))
        ActionButton(t("Save User-Agent"), { update { it.copy(defaultUserAgent = ua.trim().ifEmpty { null }) } })
        var udpProxy by remember(settings.udpProxy) { mutableStateOf(settings.udpProxy.orEmpty()) }
        app.dayiplayer.ui.components.PhoneKeyEntry(app.dayiplayer.data.PhoneLink.Form.UDP_PROXY) { f -> f["value"]?.let { udpProxy = it; update { s -> s.copy(udpProxy = it) } } }
        TvTextField(t("UDP proxy (optional)"), udpProxy, { udpProxy = it }, tag = "setting_udp_proxy", hint = "192.168.1.1:4022")
        Caption(t("For udp:// and rtp:// multicast channels: the address of a udpxy proxy on your network."))
        ActionButton(t("Save proxy"), { update { it.copy(udpProxy = udpProxy.trim().ifEmpty { null }) } }, tag = "setting_udp_proxy_save")
    }
}

private fun nextPreset(p: BufferPreset) = BufferPreset.entries[(p.ordinal + 1) % BufferPreset.entries.size]
