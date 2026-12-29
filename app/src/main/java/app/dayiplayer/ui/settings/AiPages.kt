// Settings pages: AI assistant and API keys.
package app.dayiplayer.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import androidx.compose.ui.text.input.KeyboardType
import app.dayiplayer.AppGraph
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.Tracker
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.organise.TextInputDialog
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The AI assistant (owner, 21 Dec 2026): which service, the viewer's own key, the model, and whether it may change
 * settings. The key stays on this device (not in backups or sync); it costs the viewer money if it leaks.
 */
@Composable
internal fun AiSection() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val nav = LocalNavigator.current
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val service = settings.aiService
    var key by remember(settings.aiKey) { mutableStateOf(settings.aiKey.orEmpty()) }
    var address by remember(service, settings.aiAddress) { mutableStateOf(settings.aiAddress ?: service.address.orEmpty()) }
    var pickingService by remember { mutableStateOf(false) }
    var models by remember(service) { mutableStateOf<List<String>?>(null) }
    var pickingModel by remember { mutableStateOf(false) }
    var status by remember(service) { mutableStateOf<Pair<String, Boolean>?>(null) }
    var checking by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = pickingService || pickingModel) { pickingService = false; pickingModel = false }

    suspend fun save() = graph.settings.update { s ->
        s.copy(aiKey = key.trim().ifEmpty { null }, aiAddress = address.trim().takeIf { it.isNotEmpty() && it != service.address })
    }
    // The key and address saved, then the service's model list: it proves the key works and gives the choices.
    suspend fun check(): List<String>? {
        checking = true
        save()
        val s = graph.settings.settings.first()
        val where = s.aiAddress ?: service.address.orEmpty()
        val found = try {
            if (service.isClaude) app.dayiplayer.data.ai.ClaudeChat.models(graph.http, s.aiKey.orEmpty(), where)
            else app.dayiplayer.data.ai.OpenAiChat.models(graph.http, s.aiKey, where)
        } catch (e: app.dayiplayer.data.ai.AiException) {
            status = aiProblem(e) to false
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            checking = false
            throw e
        } catch (e: Exception) {
            // Never a crash from what the viewer typed or what a service answered (reports 307, 308, 313).
            status = aiProblem(app.dayiplayer.data.ai.AiException(app.dayiplayer.data.ai.AiException.Kind.OTHER, e.message ?: e.javaClass.simpleName)) to false
            null
        }
        if (found != null) status = tf("The key works: %d models.", found.size) to true
        checking = false
        return found
    }

    SectionColumn {
        Caption(t("Ask Dayı Player in your own words: play a channel, find what's on, record, change a setting, or ask how something works and why a channel won't play. It uses your own AI key, so each question costs a little on that AI account."))
        ValueRow(t("AI service"), service.label, "setting_ai_service") { pickingService = true }
        if (service != app.dayiplayer.data.ai.AiService.OFF) {
            TvTextField(
                t("Key"), key, { key = it },
                Modifier.fillMaxWidth(), tag = "ai_key", password = true, keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
            )
            service.keyPage?.let { Caption(tf("Get a key at %s", it)) }
            // Long keys are easier to paste on a phone.
            if (LocalFormFactor.current == FormFactor.TV) {
                app.dayiplayer.ui.components.PhonePanel(app.dayiplayer.data.PhoneLink.Form.KEYS, { f ->
                    f["ai"]?.trim()?.ifEmpty { null }?.let { v -> key = v; graph.settings.update { it.copy(aiKey = v) }; check() }
                }, Modifier.fillMaxWidth())
            }
            if (!service.isClaude || settings.aiAddress != null) {
                TvTextField(t("Service address"), address, { address = it }, Modifier.fillMaxWidth(), tag = "ai_address", hint = service.address ?: "http://…/v1")
            }
            ValueRow(t("Model"), settings.aiModel ?: service.defaultModel ?: t("Choose one"), "setting_ai_model") {
                scope.launch {
                    val list = models ?: if (service.isClaude && settings.aiKey.isNullOrBlank()) app.dayiplayer.data.ai.AiService.CLAUDE_MODELS else check()
                    models = list
                    if (list != null) pickingModel = true
                }
            }
            ActionButton(if (checking) t("Checking…") else t("Save and check"), { if (!checking) scope.launch { models = check() } }, primary = true, tag = "ai_check")
            status?.let { (text, ok) -> InfoRow(text, color = if (ok) Tokens.Cyan else Tokens.Danger) }
            ToggleRow(
                t("Let the assistant change settings"), settings.aiChangesSettings,
                { scope.launch { graph.settings.update { it.copy(aiChangesSettings = !it.aiChangesSettings) } } },
                tag = "setting_ai_changes", caption = t("Each change shows Undo. Off: it only says where a setting is."),
            )
            ToggleRow(
                t("Show Ask Dayı Player"), settings.menu.assistant,
                { scope.launch { graph.settings.update { it.copy(menu = it.menu.copy(assistant = !it.menu.assistant)) } } },
                tag = "setting_assistant_shown", caption = t("Off hides its buttons in the top bar, the options, Search and the phone's bar. Your key stays."),
            )
            NavRow(t("Talk to Dayı Player now"), { scope.launch { save(); nav.push(Screen.Assistant) } }, tag = "setting_ai_open")
            Caption(t("What goes to the AI service: your questions, and the names of the channels, programmes, films and settings Dayı Player looks up to answer them. Never your logins, playlist links or PIN. The key stays on this device and isn't in backups."))
        }
    }
    if (pickingService) {
        app.dayiplayer.ui.player.ChoiceDialog(
            t("AI service"),
            app.dayiplayer.data.ai.AiService.entries.map { s ->
                app.dayiplayer.ui.player.Choice(s.label, s == service) {
                    pickingService = false
                    // A new service starts with its own address and default model.
                    scope.launch { graph.settings.update { it.copy(aiService = s, aiModel = null, aiAddress = null) } }
                }
            },
            tag = "ai_service_dialog", onDismiss = { pickingService = false },
        )
    }
    if (pickingModel) {
        app.dayiplayer.ui.player.ChoiceDialog(
            t("Model"),
            models.orEmpty().map { m ->
                app.dayiplayer.ui.player.Choice(m, m == (settings.aiModel ?: service.defaultModel)) {
                    pickingModel = false
                    scope.launch { graph.settings.update { it.copy(aiModel = m) } }
                }
            },
            empty = t("No models found"), tag = "ai_model_dialog", onDismiss = { pickingModel = false },
        )
    }
}

/** An assistant problem in plain words (also on its screen). */
internal fun aiProblem(e: app.dayiplayer.data.ai.AiException): String = when (e.kind) {
    app.dayiplayer.data.ai.AiException.Kind.KEY -> t("The AI service didn't accept the key. Check it in Settings → AI assistant.")
    // Report 320: OpenRouter's paid models need credits on the account; its ":free" ones don't.
    app.dayiplayer.data.ai.AiException.Kind.CREDIT -> if ("openrouter" in e.detail.lowercase() && "credit" in e.detail.lowercase()) {
        t("OpenRouter needs credits on your account for this model. Models ending in :free work without credits: choose one in Settings → AI assistant → Model.")
    } else {
        t("The AI service says there's no credit left or too many questions at once. Try again later, or check your account there.")
    }
    app.dayiplayer.data.ai.AiException.Kind.BUSY -> t("The AI service is busy. Try again in a moment.")
    app.dayiplayer.data.ai.AiException.Kind.MODEL -> t("That model isn't available. Choose another in Settings → AI assistant.")
    app.dayiplayer.data.ai.AiException.Kind.NETWORK -> t("Couldn't reach the AI service. Check the internet connection and the service address.")
    app.dayiplayer.data.ai.AiException.Kind.REFUSED -> t("The AI declined to answer that one.")
    app.dayiplayer.data.ai.AiException.Kind.OTHER -> tf("Something went wrong: %s", e.detail.take(160))
}

/**
 * The viewer's own free keys for Movies & Series extras: TMDB, OMDb, OpenSubtitles. Saved as typed, shown as dots,
 * checked with a request that costs nothing; a guide says how to get each one.
 * OpenSubtitles is left out where the app has its own key: the sign-in is on the Subtitles page.
 */
@Composable
internal fun ApiKeysSection() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val appKey = app.dayiplayer.data.MetaEndpoints.openSubtitlesAppKey.isNotEmpty()
    var tmdb by remember(settings.tmdbKey) { mutableStateOf(settings.tmdbKey.orEmpty()) }
    var omdb by remember(settings.omdbKey) { mutableStateOf(settings.omdbKey.orEmpty()) }
    var openSubtitles by remember(settings.openSubtitles.key) { mutableStateOf(settings.openSubtitles.key.orEmpty()) }
    var results by remember { mutableStateOf<Map<app.dayiplayer.data.MetaRepository.Service, app.dayiplayer.data.MetaRepository.KeyCheck>>(emptyMap()) }
    var checking by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf<Tracker?>(null) }
    var ownId by remember { mutableStateOf<Tracker?>(null) }
    SectionColumn {
        Caption(if (appKey) t("Optional. With your own free keys, Movies & Series add IMDb and Rotten Tomatoes ratings, cast, Top 10 today and Because you watched. Without keys, Dayı Player shows what your provider sends.") else t("Optional. With your own free keys, Movies & Series add IMDb and Rotten Tomatoes ratings, cast, Top 10 today, Because you watched and subtitles from the internet. Without keys, Dayı Player shows what your provider sends."))
        NavRow(if (guide) t("Hide the guide") else t("How to get the keys"), { guide = !guide }, tag = "apikeys_guide")
        if (guide) ApiKeysGuide(appKey)
        // Long keys are easier to paste on a phone.
        if (LocalFormFactor.current == FormFactor.TV) {
            app.dayiplayer.ui.components.PhonePanel(app.dayiplayer.data.PhoneLink.Form.KEYS, { f ->
                fun given(name: String) = f[name]?.trim()?.ifEmpty { null }
                graph.settings.update { it.copy(tmdbKey = given("tmdb") ?: it.tmdbKey, omdbKey = given("omdb") ?: it.omdbKey, openSubtitles = it.openSubtitles.copy(key = given("opensubtitles") ?: it.openSubtitles.key), aiKey = given("ai") ?: it.aiKey) }
                given("trakt_id")?.let { setClientId(graph, Tracker.TRAKT, it) }
                given("simkl_id")?.let { setClientId(graph, Tracker.SIMKL, it) }
                checking = true
                results = app.dayiplayer.data.MetaRepository.Service.entries.associateWith { graph.meta.check(it) }
                checking = false
            }, Modifier.fillMaxWidth())
        }
        val services = app.dayiplayer.data.MetaRepository.Service.entries
        listOf(
            Triple("TMDB", t("Descriptions, pictures, cast, Top 10 and recommendations"), tmdb to { v: String -> tmdb = v }),
            Triple("OMDb", t("IMDb and Rotten Tomatoes ratings (with TMDB)"), omdb to { v: String -> omdb = v }),
            Triple("OpenSubtitles", t("Subtitles from the internet in the film player"), openSubtitles to { v: String -> openSubtitles = v }),
        ).take(if (appKey && settings.openSubtitles.key.isNullOrEmpty()) 2 else 3).forEachIndexed { i, (name, what, field) ->
            val service = services[i]
            // Design A: one panel per key: what it adds and its state on top, the field under them.
            Column(Modifier.fillMaxWidth().background(Tokens.Cell, Tokens.corners(RoundedCornerShape(24.dp))).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    app.dayiplayer.ui.components.RowText(name, what, Modifier.weight(1f))
                    results[service]?.let { r ->
                        val (text, color) = when (r) {
                            app.dayiplayer.data.MetaRepository.KeyCheck.Works -> t("Key works") to Tokens.Cyan
                            app.dayiplayer.data.MetaRepository.KeyCheck.Rejected -> t("Key not accepted") to Tokens.Danger
                            app.dayiplayer.data.MetaRepository.KeyCheck.Missing -> t("No key") to Tokens.TextSecondary
                            is app.dayiplayer.data.MetaRepository.KeyCheck.Failed -> tf("Couldn't check: %s", r.message) to Tokens.Danger
                        }
                        StatePill(text, color, "apikeys_result_${service.name.lowercase()}")
                    }
                }
                TvTextField(t("Paste or type the key"), field.first, field.second, tag = "apikeys_${service.name.lowercase()}", hint = name, password = true)
            }
        }
        ActionButton(if (checking) t("Checking…") else t("Save and check"), {
            if (checking) return@ActionButton
            checking = true
            scope.launch {
                graph.settings.update {
                    it.copy(tmdbKey = tmdb.trim().ifEmpty { null }, omdbKey = omdb.trim().ifEmpty { null }, openSubtitles = it.openSubtitles.copy(key = openSubtitles.trim().ifEmpty { null }))
                }
                results = services.associateWith { graph.meta.check(it) }
                checking = false
            }
        }, primary = true, tag = "apikeys_check")
        Caption(t("This product uses the TMDB API but is not endorsed or certified by TMDB."))
        TrackerRows(settings, onConnect = { if (it.clientId(settings) == null) ownId = it else connecting = it }, onOwnId = { ownId = it })
    }
    connecting?.let { TrackerConnectDialog(it) { connecting = null } }
    ownId?.let { tracker ->
        TextInputDialog(tf("Your own %s client ID", tracker.label), if (tracker.hasBuiltInId) t("Client ID (empty: Dayı Player's own)") else t("Client ID"), tracker.ownClientId(settings).orEmpty(), onSave = { typed ->
            ownId = null
            val id = typed.trim().ifEmpty { null }
            scope.launch {
                setClientId(graph, tracker, id)
                // Entered to connect: go on to the code.
                if (id != null && tracker.account(graph.settings.settings.first()) == null) connecting = tracker
            }
        }, onCancel = { ownId = null }, tag = "tracker_client_id_dialog", keyboardType = KeyboardType.Text, clearable = true)
    }
}

/** A client ID of the viewer's own for [tracker] (null: none). A sign-in belongs to the client ID that made it, so another ID means connecting again. */
private suspend fun setClientId(graph: AppGraph, tracker: Tracker, id: String?) {
    if (id == tracker.ownClientId(graph.settings.settings.first())) return
    graph.trackers.disconnect(tracker)
    graph.settings.update { tracker.withClientId(it, id) }
}

/** Trakt and Simkl, under their own heading: connect with a code, the account connected, disconnect, and a client ID of the viewer's own. */
@Composable
private fun TrackerRows(settings: AppSettings, onConnect: (Tracker) -> Unit, onOwnId: (Tracker) -> Unit) {
    val graph = LocalGraph.current
    val told by graph.trackers.told.collectAsStateWithLifecycle()
    fun who(tracker: Tracker) = (tracker.account(settings)?.user?.let { tf("Connected as %s", it) } ?: t("Connected")) + told[tracker]?.let {
        "\n" + if (it.known) tf("Last sent: %s", it.media.title) else tf("Not found there: %s. Press Match on its page and pick the right title.", it.media.title)
    }.orEmpty()
    fun disconnect(tracker: Tracker) { graph.appScope.launch { graph.trackers.disconnect(tracker) } }
    fun state(tracker: Tracker) = if (tracker.clientId(settings) == null) t("Needs your own client ID (free): the guide above says how to get it") else t("Not connected")
    fun own(tracker: Tracker) = tracker.ownClientId(settings)?.let { tf("Your own: %s", it.take(10) + "…") } ?: if (tracker.hasBuiltInId) t("Off: Dayı Player's own is used") else t("None")
    Heading(t("Trakt and Simkl"))
    Caption(t("Connect an account: the films and episodes you play here are marked watched there, its watchlist shows in Movies & Series, and what you watched elsewhere shows as watched. Nothing is sent before you connect."))
    if (Tracker.TRAKT.account(settings) == null) NavRow(t("Connect Trakt"), { onConnect(Tracker.TRAKT) }, tag = "setting_trakt", caption = state(Tracker.TRAKT))
    else NavRow(t("Disconnect Trakt"), { disconnect(Tracker.TRAKT) }, tag = "setting_trakt_disconnect", caption = who(Tracker.TRAKT))
    NavRow(t("Use my own Trakt client ID"), { onOwnId(Tracker.TRAKT) }, tag = "setting_trakt_client_id", caption = own(Tracker.TRAKT))
    if (Tracker.SIMKL.account(settings) == null) NavRow(t("Connect Simkl"), { onConnect(Tracker.SIMKL) }, tag = "setting_simkl", caption = state(Tracker.SIMKL))
    else NavRow(t("Disconnect Simkl"), { disconnect(Tracker.SIMKL) }, tag = "setting_simkl_disconnect", caption = who(Tracker.SIMKL))
    NavRow(t("Use my own Simkl client ID"), { onOwnId(Tracker.SIMKL) }, tag = "setting_simkl_client_id", caption = own(Tracker.SIMKL))
    Caption(t("Dayı Player uses Trakt but is not endorsed or certified by Trakt."))
}

/** How to get each key, step by step (also in docs/API_KEYS.md). */
@Composable
private fun ApiKeysGuide(appKey: Boolean) {
    val step = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize)
    Column(Modifier.fillMaxWidth().background(Tokens.Cell, Tokens.corners(RoundedCornerShape(24.dp))).padding(20.dp).testTag("apikeys_guide_text"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Caption(t("Use a phone or a computer for the websites; then type each key here once, or paste it on a phone."))
        Text("TMDB", style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
        Text(t("1. Create a free account on themoviedb.org."), style = step)
        Text(t("2. In your account settings, open API and ask for an API key (personal use)."), style = step)
        Text(t("3. Copy the \"API Key\" (the short one, not the long \"Read Access Token\") into TMDB here."), style = step)
        Text("OMDb", style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
        Text(t("1. Open omdbapi.com/apikey.aspx, choose FREE (1,000 lookups a day) and enter your email."), style = step)
        Text(t("2. Open the link in the email to turn the key on, then copy the key into OMDb here."), style = step)
        if (!appKey) {
            Text("OpenSubtitles", style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
            Text(t("1. Create a free account on opensubtitles.com."), style = step)
            Text(t("2. Open opensubtitles.com/consumers, add a consumer (any name) and copy its API key into OpenSubtitles here."), style = step)
            Text(t("3. A free key allows a few subtitle downloads a day."), style = step)
        }
        // Only where the viewer needs a client ID of their own to connect.
        if (!Tracker.TRAKT.hasBuiltInId) {
            Text("Trakt", style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
            Text(tf("1. Create a free account on %s and open %s.", "trakt.tv", "developer.trakt.tv/apps"), style = step)
            Text(tf("2. Create an app and copy its Client ID into \"%s\" here. The client secret isn't needed.", t("Use my own Trakt client ID")), style = step)
        }
        if (!Tracker.SIMKL.hasBuiltInId) {
            Text("Simkl", style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
            Text(tf("1. Create a free account on %s and open %s.", "simkl.com", "simkl.com/settings/developer/new"), style = step)
            Text(tf("2. Create an app and copy its Client ID into \"%s\" here. The client secret isn't needed.", t("Use my own Simkl client ID")) + " " + tf("The app's type: %s.", "TV, devices & command line"), style = step)
        }
        Caption(t("To look titles up, Dayı Player sends their names to these services. Your playlist, logins and viewing history stay on this device."))
    }
}
