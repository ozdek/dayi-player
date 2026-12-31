// Settings pages: Profiles and Parental control.
package app.dayiplayer.ui.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.data.Parental
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.PinDialog
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Household profiles (off by default): each person's own favourites, recent channels, Continue watching, My list and
 * teams; a kids profile sees only the groups chosen for it, and leaving it needs the PIN.
 */
@Composable
internal fun ProfilesSection() {
    val graph = LocalGraph.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val profiles by graph.profiles.observe().collectAsStateWithLifecycle(emptyList())
    var naming by remember { mutableStateOf<Boolean?>(null) } // a new profile: true = for kids
    var acting by remember { mutableStateOf<app.dayiplayer.data.db.ProfileEntity?>(null) }
    var renaming by remember { mutableStateOf<app.dayiplayer.data.db.ProfileEntity?>(null) }
    var choosing by remember { mutableStateOf<app.dayiplayer.data.db.ProfileEntity?>(null) }
    // The PIN first (switching to a profile that asks for it, or no longer asking): then [pinThen].
    var pinThen by remember { mutableStateOf<(() -> Unit)?>(null) }
    pinThen?.let { then ->
        PinDialog(t("Enter the PIN"), onPin = { pin -> app.dayiplayer.data.Parental.matches(settings, pin).also { if (it) { pinThen = null; then() } } }, onCancel = { pinThen = null })
        return
    }
    SectionColumn {
        ToggleRow(t("Profiles"), settings.profiles, {
            scope.launch { if (settings.profiles) graph.profiles.disable() else graph.profiles.enable(t("Me")) }
        }, tag = "setting_profiles", caption = t("Everyone who watches gets their own favourites, recent channels, Continue watching, My list and teams; Dayı Player asks who's watching when it starts. A kids profile shows only the groups you choose, and leaving it needs the PIN."))
        if (settings.profiles) {
            profiles.forEach { p ->
                val pinned = settings.pinHash != null && p.id.toString() in settings.lockedProfiles
                val note = listOfNotNull(t("Kids").takeIf { p.kids }, t("PIN").takeIf { pinned }, t("Watching").takeIf { p.id == settings.activeProfileId }).joinToString(" · ")
                ValueRow(p.name, note, "setting_profile_${p.id}") { acting = p }
            }
            NavRow(t("Add profile"), { naming = false }, tag = "setting_add_profile")
            NavRow(t("Add kids profile"), {
                if (settings.pinHash == null) android.widget.Toast.makeText(context, t("Set a PIN first: Settings → Parental control"), android.widget.Toast.LENGTH_LONG).show()
                else naming = true
            }, tag = "setting_add_kids_profile")
        }
    }
    naming?.let { kids ->
        app.dayiplayer.ui.organise.TextInputDialog(if (kids) t("Add kids profile") else t("Add profile"), t("Name"), "", onSave = { name ->
            naming = null
            scope.launch {
                val id = graph.profiles.add(name.trim().ifEmpty { t("Profile") }, kids, emptySet())
                if (kids) choosing = graph.db.profiles().get(id)
            }
        }, onCancel = { naming = null }, tag = "profile_name_dialog")
    }
    renaming?.let { p ->
        app.dayiplayer.ui.organise.TextInputDialog(t("Rename profile"), t("Name"), p.name, onSave = { name ->
            renaming = null
            scope.launch { graph.profiles.rename(p.id, name.trim().ifEmpty { p.name }) }
        }, onCancel = { renaming = null }, tag = "profile_name_dialog")
    }
    acting?.let { p ->
        androidx.activity.compose.BackHandler { acting = null }
        val watching = p.id == settings.activeProfileId
        app.dayiplayer.ui.player.ChoiceDialog(
            p.name,
            buildList {
                if (!watching) add(app.dayiplayer.ui.player.Choice(t("Watch as this profile"), false) {
                    acting = null
                    val switch = { graph.appScope.launch { app.dayiplayer.ui.profiles.switchProfile(graph, p) }; Unit }
                    val active = profiles.firstOrNull { it.id == settings.activeProfileId }
                    if (app.dayiplayer.data.Profiles.needsPin(settings, active, p)) pinThen = switch else switch()
                })
                // A grown-up profile that asks for the PIN before anyone switches to it.
                if (!p.kids) {
                    val pinned = p.id.toString() in settings.lockedProfiles
                    add(app.dayiplayer.ui.player.Choice(if (pinned) t("Remove the PIN") else t("Ask for the PIN"), false) {
                        acting = null
                        val change = { scope.launch { graph.settings.update { it.copy(lockedProfiles = if (pinned) it.lockedProfiles - p.id.toString() else it.lockedProfiles + p.id.toString()) } }; Unit }
                        when {
                            settings.pinHash == null -> android.widget.Toast.makeText(context, t("Set a PIN first: Settings → Parental control"), android.widget.Toast.LENGTH_LONG).show()
                            pinned -> pinThen = change
                            else -> change()
                        }
                    })
                }
                add(app.dayiplayer.ui.player.Choice(t("Rename"), false) { acting = null; renaming = p })
                if (p.kids) add(app.dayiplayer.ui.player.Choice(t("Choose groups"), false) { acting = null; choosing = p })
                if (!watching) add(app.dayiplayer.ui.player.Choice(t("Delete"), false) { acting = null; scope.launch { graph.profiles.delete(p.id) } })
            },
            tag = "profile_menu", onDismiss = { acting = null },
        )
    }
    choosing?.let { p -> KidsGroupsDialog(p, onDone = { choosing = null }) }
}

/** A kids profile's groups, from every playlist that is on: OK adds or removes one, Done keeps them. */
@Composable
private fun KidsGroupsDialog(profile: app.dayiplayer.data.db.ProfileEntity, onDone: () -> Unit) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    var picked by remember(profile.id) { mutableStateOf(app.dayiplayer.data.Profiles.decode(profile.allowed)) }
    val groups by produceState(emptyList<Pair<String, String>>()) {
        val playlists = graph.playlists.playlists.first().filter { it.enabled }
        value = playlists.flatMap { pl ->
            graph.db.profiles().groups(pl.id).map { g -> app.dayiplayer.data.Profiles.groupKey(pl.id, g) to if (playlists.size > 1) "${pl.name} · $g" else g }
        }
    }
    androidx.activity.compose.BackHandler(onBack = onDone)
    app.dayiplayer.ui.player.ChoiceDialog(
        tf("Groups for %s", profile.name),
        listOf(app.dayiplayer.ui.player.Choice(tf("Done (%d chosen)", picked.size), false) {
            scope.launch { graph.profiles.setAllowed(profile.id, picked); onDone() }
        }) + groups.map { (key, label) ->
            app.dayiplayer.ui.player.Choice(label, key in picked) { picked = if (key in picked) picked - key else picked + key }
        },
        empty = t("Loading channels…"), tag = "kids_groups", onDismiss = onDone,
    )
}

private enum class PinStep { NEW, CONFIRM, CHECK_THEN_NEW, CHECK_THEN_OFF }

@Composable
internal fun ParentalSection() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    var step by remember { mutableStateOf<PinStep?>(null) }
    var firstPin by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var settingWord by remember { mutableStateOf(false) }
    if (settingWord) {
        app.dayiplayer.ui.organise.TextInputDialog(t("Recovery word"), t("A word only grown-ups know (empty: none)"), "", onSave = { word ->
            settingWord = false
            scope.launch { graph.settings.update { it.copy(pinRecoveryHash = word.takeIf(String::isNotBlank)?.let(Parental::recoveryHash)) } }
            note = if (word.isBlank()) t("Recovery word removed") else t("Recovery word saved")
        }, onCancel = { settingWord = false }, tag = "pin_recovery_dialog")
        return
    }
    SectionColumn {
        Caption(t("A 4-digit PIN locks the channels and groups you choose. Long-press OK on a channel (or in a group) and pick Lock. Locked channels ask for the PIN before they play."))
        Caption(t("The same PIN can lock Settings too, so nobody changes them without it (Lock Settings too, once a PIN is set)."))
        if (settings.pinHash == null) {
            NavRow(t("Set a PIN"), { note = null; step = PinStep.NEW }, tag = "setting_pin_set")
        } else {
            Caption(tf("Locked: %1\$d channels, %2\$d groups", settings.lockedChannels.size, settings.lockedGroups.size))
            ToggleRow(t("Lock Settings too"), settings.lockSettings, {
                scope.launch { graph.settings.update { it.copy(lockSettings = !it.lockSettings) } }
            }, tag = "setting_lock_settings")
            ValueRow(
                t("Stay unlocked"),
                when (settings.unlockMinutes) {
                    0 -> t("Until you leave Dayı Player")
                    app.dayiplayer.data.UNLOCK_EVERY_TIME -> t("Ask every time")
                    else -> tf("%d min", settings.unlockMinutes)
                },
                "setting_unlock_minutes",
            ) {
                scope.launch { graph.settings.update { it.copy(unlockMinutes = listOf(0, app.dayiplayer.data.UNLOCK_EVERY_TIME, 10, 30, 60, 120).after(it.unlockMinutes)) } }
            }
            ValueRow(
                t("Close the PIN screen after"),
                when (val sec = settings.pinTimeoutSec) { 0 -> t("Off"); in 1..59 -> tf("%d s", sec); else -> tf("%d min", sec / 60) },
                "setting_pin_timeout",
            ) {
                scope.launch { graph.settings.update { it.copy(pinTimeoutSec = listOf(0, 30, 60, 120).after(it.pinTimeoutSec)) } }
            }
            ValueRow(
                t("Ask for the PIN for titles rated"), if (settings.pin.ageLimit == 0) t("Off") else "${settings.pin.ageLimit}+", "setting_pin_age",
                caption = t("Films and series rated for this age or older ask for the PIN first. The ratings come from TMDB (Settings → Connected services and AI); titles without one aren't asked about."),
            ) { scope.launch { graph.settings.update { it.copy(pin = it.pin.copy(ageLimit = listOf(0, 12, 16, 18).after(it.pin.ageLimit))) } } }
            ToggleRow(t("Pause the PIN after 5 wrong tries"), settings.pin.lockout, { scope.launch { graph.settings.update { it.copy(pin = it.pin.copy(lockout = !it.pin.lockout)) } } }, tag = "setting_pin_lockout")
            NavRow(t("Change PIN"), { note = null; step = PinStep.CHECK_THEN_NEW }, tag = "setting_pin_change")
            ValueRow(t("Recovery word"), if (settings.pinRecoveryHash != null) t("Set") else t("None"), "setting_pin_recovery", caption = t("If the PIN is forgotten, the PIN pad's Forgot PIN? takes this word instead: it opens the lock and removes the PIN, to choose a new one.")) { settingWord = true }
            NavRow(t("Turn off parental control"), { note = null; step = PinStep.CHECK_THEN_OFF }, tag = "setting_pin_off", danger = true)
        }
        ToggleRow(
            t("Hide adult films and series"), settings.hideAdult, { scope.launch { graph.settings.update { it.copy(hideAdult = !it.hideAdult) } } }, tag = "setting_hide_adult",
            caption = t("The ones the provider marks for adults, and the ones whose name or group says XXX, 18+ or Adult, in every group. Providers send no age ratings, so some may still show."),
        )
        note?.let { Caption(it) }
    }
    when (step) {
        PinStep.NEW -> PinDialog(t("Choose a 4-digit PIN"), onPin = { pin -> firstPin = pin; step = PinStep.CONFIRM; true }, onCancel = { step = null })
        PinStep.CONFIRM -> PinDialog(t("Enter the same PIN again"), onPin = { pin ->
            if (pin == firstPin) {
                scope.launch { graph.settings.update { it.copy(pinHash = Parental.hash(pin)) } }
                graph.player.unlock()
                note = t("PIN saved")
            } else {
                note = t("The PINs didn't match. Try again.")
            }
            step = null
            true
        }, onCancel = { step = null })
        PinStep.CHECK_THEN_NEW, PinStep.CHECK_THEN_OFF -> PinDialog(t("Enter the current PIN"), onPin = { pin ->
            Parental.matches(settings, pin).also { ok ->
                if (!ok) return@also
                if (step == PinStep.CHECK_THEN_NEW) {
                    step = PinStep.NEW
                } else {
                    scope.launch { graph.settings.update { it.copy(pinHash = null, pinRecoveryHash = null, lockedChannels = emptySet(), lockedGroups = emptySet(), lockSettings = false, pin = it.pin.copy(lockedPlaylists = emptySet())) } }
                    note = t("Parental control is off")
                    step = null
                }
            }
        }, onCancel = { step = null })
        null -> Unit
    }
}
