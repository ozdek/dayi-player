// Settings → Menus → Home page sections: which sections the home page shows, their order, and the viewer's own TMDB lists.
package app.dayiplayer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.data.HomeList
import app.dayiplayer.data.HomeSections
import app.dayiplayer.data.MetaRepository
import app.dayiplayer.data.Tracker
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.GroupedRow
import app.dayiplayer.ui.components.PhoneTextDialog
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.home.sectionTitle
import app.dayiplayer.ui.organise.ManagerFrame
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import kotlinx.coroutines.launch

@Composable
fun HomeSectionsScreen() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val services by remember { graph.meta.services }.collectAsStateWithLifecycle(null)
    val sections = settings.menu.home
    val ids = sections.ids()
    fun change(f: (HomeSections) -> HomeSections) {
        scope.launch { graph.settings.update { it.copy(menu = it.menu.copy(home = f(it.menu.home))) } }
    }

    val first = remember { FocusRequester() }
    // A moved row is composed anew at its place, so the button that moved it takes the focus again.
    val again = remember { FocusRequester() }
    var pressed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { focusSoon(first) }
    LaunchedEffect(ids) { if (pressed != null) focusSoon(again) }

    var text by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var onPhone by remember { mutableStateOf(false) }
    fun add(typed: String) {
        val id = HomeSections.listNumber(typed)
        if (id == null) {
            message = t("That isn't a TMDB list link or number.")
            return
        }
        if (busy) return
        busy = true
        message = t("Looking up the list…")
        scope.launch {
            val name = graph.meta.listName(id)
            busy = false
            if (name == null) message = t("Couldn't read that list. Check that it is public and that your TMDB key works.")
            else {
                change { it.add(HomeList(id, name)) }
                text = ""
                message = tf("Added “%s”.", name)
            }
        }
    }

    ManagerFrame(
        t("Home page sections"),
        t("Turn a section on or off, and move it with ▲ ▼. The banner stays at the top."),
        "home_sections",
        actions = {
            ActionButton(t("Back to the default"), {
                pressed = null
                // The viewer's lists stay: only what shows and where goes back.
                change { HomeSections(lists = it.lists) }
            }, tag = "home_sections_reset")
        },
    ) {
        SectionColumn {
            ToggleRow(sectionTitle(sections, HomeSections.BANNER), sections.isOn(HomeSections.BANNER), { change { it.toggle(HomeSections.BANNER) } }, Modifier.focusRequester(first), tag = "home_section_${HomeSections.BANNER}")
            ids.forEach { id ->
                key(id) {
                    val name = sectionTitle(sections, id)
                    Row(Modifier.fillMaxWidth().layoutId(GroupedRow).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToggleRow(
                            name, sections.isOn(id), { pressed = null; change { it.toggle(id) } }, Modifier.weight(1f), tag = "home_section_$id",
                            caption = when {
                                HomeSections.fromTmdb(id) -> t("From TMDB")
                                id in HomeSections.SIMKL -> t("From Simkl")
                                else -> null
                            },
                        )
                        @Composable
                        fun button(symbol: String, label: String, tag: String, onClick: () -> Unit) = ActionButton(
                            symbol, onClick,
                            Modifier.semantics { contentDescription = "$name: $label" }.then(if (pressed == tag) Modifier.focusRequester(again) else Modifier),
                            tag = tag,
                        )
                        button("▲", t("Move up"), "home_up_$id") { pressed = "home_up_$id"; change { it.move(id, -1) } }
                        button("▼", t("Move down"), "home_down_$id") { pressed = "home_down_$id"; change { it.move(id, 1) } }
                        sections.list(id)?.let { list ->
                            button("✕", t("Remove"), "home_remove_$id") {
                                pressed = null
                                change { it.remove(list.id) }
                                scope.launch { focusSoon(first) }
                            }
                        }
                    }
                }
            }

            if (!settings.menu.library) Caption(t("Films and series show here only while Movies & Series is in the menu."))
            if (services?.contains(MetaRepository.Service.TMDB) == false) {
                Caption(t("The lists from TMDB need a free TMDB key (Settings → Connected services and AI)."))
                Row { ActionButton(t("Add a free TMDB key"), { settingsOnApiKeys(); nav.back() }, tag = "home_tmdb_key") }
            }
            if (Tracker.SIMKL.account(settings) == null) {
                Caption(t("The Simkl watchlist rows need your Simkl account (Settings → Connected services and AI). Trending on Simkl works without one."))
                Row { ActionButton(t("Connect Simkl"), { settingsOnApiKeys(); nav.back() }, tag = "home_simkl_connect") }
            }

            Heading(t("Your own lists"))
            Caption(t("Make a list at themoviedb.org, then give its link or number here. It has to be public. Like the other TMDB lists, it shows the titles your playlists have."))
            TvTextField(t("TMDB list link or number"), text, { text = it; message = null }, tag = "home_list_field", hint = "themoviedb.org/list/…")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton(t("Add list"), { add(text) }, tag = "home_list_add", primary = true)
                if (LocalFormFactor.current == FormFactor.TV) ActionButton(t("Add with your phone (QR code)"), { onPhone = true }, tag = "home_list_phone")
            }
            message?.let { Caption(it) }
        }
    }
    if (onPhone) PhoneTextDialog(t("TMDB list link or number"), secret = false, hint = "themoviedb.org/list/…", onValue = { onPhone = false; add(it) }, onDismiss = { onPhone = false })
}
