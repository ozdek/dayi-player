package app.dayiplayer.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.DisplayMode
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.LocalRowHelp
import app.dayiplayer.ui.components.RowHelpHost
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.phone.PhoneTab
import app.dayiplayer.ui.player.VideoSlot
import app.dayiplayer.ui.player.tryFocus
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.pageBackground
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Spacer
import app.dayiplayer.ui.theme.glassEdge

/**
 * Settings: every page as a card in its category's column, with a search over all of them; a card opens its page. On a
 * phone (narrower than 600 dp) the cards are tiles, two a row.
 */
@Composable
fun SettingsScreen(playInSettings: Boolean) {
    val graph = LocalGraph.current
    // [playInSettings] comes from AppRoot, which already has it: read here, the first frame said "off" while AppRoot had
    // stopped drawing the background, so the video showed through Settings for a moment (Reddit, Cool_Preference4053).
    val current by graph.player.current.collectAsStateWithLifecycle()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    var videoRect by remember { mutableStateOf<Rect?>(null) }
    val withVideo = playInSettings && current != null
    BoxWithConstraints(
        // With the channel playing, Settings paints its own background around the picture (AppRoot leaves it see-through).
        Modifier.fillMaxSize().then(if (playInSettings) Modifier.pageBackground({ videoRect.takeIf { withVideo } }) else Modifier),
    ) {
        val video: (@Composable (Modifier) -> Unit)? = if (!withVideo) null else { m ->
            VideoSlot(DisplayMode.FIT, 100, m.testTag("settings_video"), onBounds = { videoRect = it })
        }
        SettingsFrame(settings, phone = maxWidth < 600.dp, video)
    }
}

/** Settings without the app around it, so that a test can show it. */
@Composable
internal fun SettingsFrame(settings: AppSettings, phone: Boolean, video: (@Composable (Modifier) -> Unit)? = null) {
    CompositionLocalProvider(LocalOpenSection provides { SettingsPlace.open(it) }) {
        if (phone) PhoneSettings(settings) else WideSettings(settings, video)
    }
}

/**
 * Where the viewer is in Settings. It outlives the screen: Settings reopens on the page they left it on (GitHub #116:
 * Back, Save or Cancel on Edit playlist came back to the first screen, not to Playlists), and a phone turned sideways
 * keeps its page (discussion #69).
 */
internal object SettingsPlace {
    /** The page that is open; null on the first screen. */
    var page by mutableStateOf<Section?>(null)
        private set
    /** The row to go to on [page]: the search result picked, or the one last used. */
    var row: String? = null
    /** The card or search result (its key) the first screen gives the focus to. */
    var card: String? = null
        private set
    var query by mutableStateOf("")
    /** [page] was picked from the pills over another page: the focus stays there. */
    var fromPill = false
        private set
    /** The row was picked in the search: a touch screen frames it for a moment. */
    var found = false

    fun open(section: Section, row: String? = null, card: String = section.tag) {
        this.row = row
        this.card = card
        found = row != null
        fromPill = false
        page = section
    }

    fun switch(section: Section) {
        if (section == page) return
        open(section)
        fromPill = true
    }

    fun close() {
        page = null
        row = null
        fromPill = false
        found = false
    }
}

/** Settings opens on API keys: the films' "free TMDB key" hint (sofiane, 11 Dec: TMDB was there but hard to find). */
fun settingsOnApiKeys() = settingsOpenSection(Section.API_KEYS.english)

/** Settings opens on sync: a code scanned with the phone's camera, or "I have a code" on the first screen. */
fun settingsOnSync() = settingsOpenSection(Section.SYNC.english)

/** Settings opens on the page named [english], at its row [id]: the assistant's "Open it". */
fun settingsOpenSection(english: String, id: String? = null) {
    Section.named(english)?.let {
        SettingsPlace.query = ""
        SettingsPlace.open(it, id)
    }
}

/** Settings opens on the playlists: the account window's "Edit lists", and "Add list" with the focus on the ways to add one. */
fun settingsOpenPlaylists(add: Boolean) = settingsOpenSection(Section.PLAYLISTS.english, "add_m3u".takeIf { add })

/** Settings opens on the assistant's model row: "Choose another model" on an answer whose model is gone. */
fun settingsPickModel() = settingsOpenSection(Section.API_KEYS.english, "setting_ai_model")

/** Opens another page from inside one ("Choose an AI service first"). */
internal val LocalOpenSection = staticCompositionLocalOf<(Section) -> Unit> { {} }

/** The open page's pill above its rows, where Left goes from them (see LocalRowLeft). */
internal val LocalOpenPill = compositionLocalOf<FocusRequester?> { null }

/**
 * Phones: what a page's scroll starts with (its big title, so the title scrolls away with the rows instead of standing
 * above them), set by [PhoneSettings] and read by [SectionColumn].
 */
internal val LocalSectionTop = compositionLocalOf<(@Composable () -> Unit)?> { null }

/** Page titles in Settings (design A): big and bold, like the welcome screen's. */
private val BigTitle get() = TextStyle(color = Tokens.Text, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)
private val CategoryTitle get() = TextStyle(color = Tokens.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)

// ---- TVs, tablets and phones held sideways ----

@Composable
private fun WideSettings(settings: AppSettings, video: (@Composable (Modifier) -> Unit)?) {
    val page = SettingsPlace.page
    BackHandler(enabled = page != null) { SettingsPlace.close() }
    Box(Modifier.fillMaxSize().padding(horizontal = Tokens.SafeMargin).testTag("settings_screen")) {
        if (page == null) WideHome(settings, video) else WidePage(page, settings, video)
    }
}

/**
 * The first screen on a wide screen, master and detail: the categories down the left, the pages of the one under the
 * remote on the right, the everyday ones as cards and the rest one line each.
 */
@Composable
private fun WideHome(settings: AppSettings, video: (@Composable (Modifier) -> Unit)?) {
    val tv = LocalFormFactor.current == FormFactor.TV
    val query = SettingsPlace.query
    val hits = remember(query, tv, settings.language) { searchSettings(query, tv) }
    val sections = remember(settings.settingsSectionOrder, tv) { Section.ordered(settings.settingsSectionOrder) }
    // The page the viewer came back from (none on the first opening), or the search result.
    val back = sections.firstOrNull { it.tag == SettingsPlace.card }
    val hit = SettingsPlace.card.takeIf { c -> hits.any { it.key == c } } ?: hits.firstOrNull()?.key
    var category by rememberSaveable(SettingsPlace.card) { mutableStateOf(back?.category ?: Category.entries.first()) }
    val rail = remember { Category.entries.associateWith { FocusRequester() } }
    val top = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    // Laid out a moment after this starts: ask until something has the focus.
    LaunchedEffect(Unit) { repeat(60) { if (first.tryFocus()) return@LaunchedEffect; delay(16) } }
    BackHandler(enabled = query.isNotEmpty()) { SettingsPlace.query = "" }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(t("Settings"), style = BigTitle, modifier = Modifier.padding(start = 4.dp))
            Box(Modifier.weight(1f)) { SettingsSearchField(if (query.isNotBlank() && hit == null) Modifier.focusRequester(first) else Modifier) }
            video?.invoke(Modifier.width(160.dp).aspectRatio(16f / 9f))
        }
        if (query.isNotBlank()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    // Inside the scroll: room for the focused card's zoom and ring, which the scroll's clip would cut flat.
                    .padding(top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { SearchResults(hits, settings, query, columns = 2, hit, first) }
            return@Column
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val railWidth = minOf(290.dp, maxWidth * 0.36f)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.width(railWidth).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Category.entries.forEach { c ->
                        CategoryRow(
                            c, sections.count { it.category == c }, c == category,
                            Modifier.focusRequester(rail.getValue(c))
                                .then(if (back == null && c == category) Modifier.focusRequester(first) else Modifier)
                                // Right always goes to the first page of the category, not to whichever is level with it.
                                .focusProperties { right = top }
                                .onFocusChanged { if (it.isFocused) category = c },
                        ) {
                            category = c
                            if (tv) top.tryFocus()
                        }
                    }
                }
                // Each category starts at its own top.
                key(category) {
                    val shown = sections.filter { it.category == category }
                    val (main, rest) = shown.partition { it.primary }
                    // Left from the right pane goes back to its own category, not to the one level with the row.
                    val left = rail.getValue(category)
                    fun place(s: Section) = Modifier
                        .then(if (s == (main + rest).first()) Modifier.focusRequester(top) else Modifier)
                        .then(if (s == back) Modifier.focusRequester(first) else Modifier)
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        main.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEachIndexed { i, s ->
                                    SectionCard(s, place(s).then(if (i == 0) Modifier.focusProperties { this.left = left } else Modifier).weight(1f).fillMaxHeight())
                                }
                                if (pair.size == 1) Box(Modifier.weight(1f))
                            }
                        }
                        if (rest.isNotEmpty()) {
                            Divider(Modifier.padding(vertical = 4.dp))
                            rest.forEach { s -> SectionLine(s, place(s).focusProperties { this.left = left }) }
                        }
                    }
                }
            }
        }
    }
}

/** A category on the first screen's left: its pages show on the right while it has the focus. */
@Composable
private fun CategoryRow(category: Category, pages: Int, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    FocusSurface(
        onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("category_${category.name.lowercase()}"),
        container = if (open) Tokens.Selected else Tokens.Cell, shape = Tokens.Shape, scale = 1.02f,
    ) {
        Row(Modifier.fillMaxWidth().align(Alignment.CenterStart).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Badge(category.icon, 34.dp, lit = open)
            Column(Modifier.weight(1f)) {
                Text(category.label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = if (open) Tokens.Cyan else Tokens.Text, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold))
                Text(tf("%d pages", pages), maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = 11.sp))
            }
        }
    }
}

/** An everyday page: its name and what is on it. */
@Composable
private fun SectionCard(s: Section, modifier: Modifier) {
    FocusSurface(onClick = { SettingsPlace.open(s) }, modifier = modifier.heightIn(min = 68.dp).testTag(s.tag), shape = Tokens.Shape, scale = 1.02f) {
        Row(Modifier.fillMaxWidth().align(Alignment.CenterStart).padding(horizontal = 11.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            SectionBadge(s, 36.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(s.label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold))
                Text(s.hint, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = 11.sp, lineHeight = 14.sp))
            }
        }
    }
}

/** A page that is opened less often: one line. */
@Composable
private fun SectionLine(s: Section, modifier: Modifier) {
    FocusSurface(onClick = { SettingsPlace.open(s) }, modifier = modifier.fillMaxWidth().heightIn(min = 44.dp).testTag(s.tag), shape = Tokens.Shape, scale = 1.01f) {
        Row(Modifier.fillMaxWidth().align(Alignment.CenterStart).padding(horizontal = 11.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Icon(s.icon, contentDescription = null, tint = Tokens.Cyan, modifier = Modifier.size(20.dp))
            Text(s.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium))
        }
    }
}

@Composable
private fun Divider(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(Tokens.Outline.copy(alpha = 0.4f)))

/** A page's icon in a tonal circle; filled for the page that is open. */
@Composable
private fun SectionBadge(s: Section, size: Dp, lit: Boolean = false) = Badge(s.icon, size, lit)

@Composable
private fun Badge(icon: ImageVector, size: Dp, lit: Boolean = false) {
    Box(
        Modifier.size(size).background(if (lit) Tokens.Cyan else Tokens.Cyan.copy(alpha = 0.16f).compositeOver(Tokens.Surface), Tokens.corners(RoundedCornerShape(50))),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = if (lit) Tokens.Background else Tokens.Cyan, modifier = Modifier.size(size * 0.56f)) }
}

@Composable
private fun WidePage(page: Section, settings: AppSettings, video: (@Composable (Modifier) -> Unit)?) {
    val tv = LocalFormFactor.current == FormFactor.TV
    // The left and right edge the whole page keeps: the panels' own, or, over a see-through theme that draws no
    // panel, the rows' (they stand 6 dp in, see SectionColumn).
    val inset = if (app.dayiplayer.ui.theme.ThemeState.palette.backdrop != null) 6.dp else 0.dp
    val pill = remember { FocusRequester() }
    val rows = remember { FocusRequester() }
    // With a remote the focused row is explained beside the list; by touch nothing has the focus, so the rows keep their help.
    val help = remember(page) { RowHelpHost(beside = tv, goTo = SettingsPlace.row.takeIf { tv || SettingsPlace.found }, frame = !tv) { SettingsPlace.row = it }.also { SettingsPlace.found = false } }
    LaunchedEffect(page) {
        if (!tv || SettingsPlace.fromPill) return@LaunchedEffect
        // The row asked for takes the focus itself; a page's own data (the playlists) comes a moment after the page.
        delay(if (help.goTo != null) 400L else 120L)
        repeat(60) {
            if (help.hasFocus || rows.tryFocus()) return@LaunchedEffect
            delay(16)
        }
    }
    Column(Modifier.fillMaxSize()) {
        // Back, the pills, the rows and the help card share the same left and right edges.
        Row(Modifier.padding(start = inset, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BackButton(40.dp)
            Column {
                Text("${t("Settings")} › ${page.category.label}", style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                Text(page.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = BigTitle.copy(fontSize = 26.sp, lineHeight = 30.sp))
            }
        }
        Row(
            // From the rows Up lands on the open page's pill, not on the one that happens to be above the row.
            Modifier.fillMaxWidth().focusProperties { onEnter = { pill.requestFocus() } }.focusGroup().horizontalScroll(rememberScrollState()).padding(horizontal = inset, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Section.ordered(settings.settingsSectionOrder).filter { it.category == page.category }.forEach { s ->
                val open = s == page
                FocusSurface(
                    onClick = { SettingsPlace.switch(s) },
                    modifier = (if (open) Modifier.focusRequester(pill) else Modifier).testTag(s.tag),
                    container = if (open) Tokens.Selected else Tokens.Cell, shape = Tokens.PillShape, scale = 1.02f,
                ) {
                    Row(Modifier.padding(start = 5.dp, end = 13.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionBadge(s, 24.dp, lit = open)
                        Text(s.label, maxLines = 1, style = TextStyle(color = if (open) Tokens.Cyan else Tokens.Text, fontSize = 13.sp, fontWeight = if (open) FontWeight.Bold else FontWeight.Medium))
                    }
                }
            }
        }
        // The rows reach the screen's bottom edge; a padding around them would slice rows off part-way up (see SectionColumn).
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight().focusRequester(rows).focusGroup()) {
                CompositionLocalProvider(LocalOpenPill provides pill, LocalRowHelp provides help) { key(page) { SectionContent(page) } }
            }
            // A column of its own: from the top of the first panel down to the screen's margin, not a box left floating.
            if (tv || video != null) Column(Modifier.width(272.dp).fillMaxHeight().padding(top = 6.dp + inset, end = inset, bottom = Tokens.SafeMargin), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                video?.invoke(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                if (tv) HelpPanel(page, help, Modifier.weight(1f))
            }
        }
    }
}

/** What the focused row does and its value now; on a pill or a field, what the page is about. */
@Composable
private fun HelpPanel(page: Section, host: RowHelpHost, modifier: Modifier = Modifier) {
    val row = host.focused
    Column(
        modifier.fillMaxWidth().background(Tokens.Cell, Tokens.RowShape).glassEdge(Tokens.RowShape).padding(18.dp).testTag("settings_help"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val quiet = TextStyle(color = Tokens.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        Text(row?.label ?: page.label, style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, lineHeight = 22.sp, fontWeight = FontWeight.Bold))
        if (row == null) { Text(page.hint, style = quiet); return@Column }
        row.caption?.let { Text(it, style = quiet) }
        row.value?.takeIf { it.isNotBlank() }?.let {
            Text(tf("Now: %s", it), style = TextStyle(color = Tokens.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold), modifier = Modifier.testTag("settings_help_value"))
        }
        Spacer(Modifier.weight(1f))
        Text(t("OK changes or opens it. Back returns to the categories."), style = quiet.copy(fontSize = Tokens.CaptionSize, lineHeight = 16.sp))
    }
}

@Composable
private fun BackButton(size: Dp) {
    FocusSurface(onClick = { SettingsPlace.close() }, container = Tokens.Cell, shape = Tokens.corners(RoundedCornerShape(50)), scale = 1f, modifier = Modifier.size(size).testTag("settings_back")) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = t("Back"), tint = Tokens.Text, modifier = Modifier.size(size / 2))
        }
    }
}

// ---- The search ----

@Composable
private fun SettingsSearchField(modifier: Modifier = Modifier) {
    TvTextField(
        "", SettingsPlace.query, { SettingsPlace.query = it }, modifier, tag = "settings_search", hint = t("Search settings"),
        keyboardType = KeyboardType.Text, clearable = true, leadingIcon = Icons.Rounded.Search,
    )
}

@Composable
private fun SearchResults(hits: List<SettingHit>, settings: AppSettings, query: String, columns: Int, target: String? = null, first: FocusRequester? = null) {
    if (hits.isEmpty()) {
        Text(tf("Nothing found for “%s”", query.trim()), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize), modifier = Modifier.padding(6.dp).testTag("settings_no_results"))
        return
    }
    Text("${t("Results")}: ${hits.size}", style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize), modifier = Modifier.padding(start = 4.dp))
    hits.chunked(columns).forEach { line ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            line.forEach { hit ->
                FocusSurface(
                    onClick = { SettingsPlace.open(hit.section, hit.row, card = hit.key) },
                    modifier = (if (first != null && hit.key == target) Modifier.focusRequester(first) else Modifier).weight(1f).fillMaxHeight().heightIn(min = 56.dp).testTag("result_${hit.key}"),
                    shape = Tokens.Shape, scale = 1.01f,
                ) {
                    Row(Modifier.fillMaxWidth().align(Alignment.CenterStart).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionBadge(hit.section, 32.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(hit.label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold))
                            Text(
                                hit.section.category.label + if (hit.row != null || hit.label != hit.section.label) " › ${hit.section.label}" else "",
                                maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = 11.5.sp),
                            )
                        }
                        hit.value(settings)?.let { Text(it, maxLines = 1, style = TextStyle(color = Tokens.Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)) }
                    }
                }
            }
            repeat(columns - line.size) { Box(Modifier.weight(1f)) }
        }
    }
}

// ---- Phones ----

/**
 * Phones: the pages as rows in one card per category; a tap opens one full width, Back (or the edge swipe) returns. The big
 * title scrolls with the page; on a page a small bar keeps Back in reach and takes the page's name once the big title has
 * gone under it (a fixed header took a fifth of the screen and cut the rows off flat below it).
 */
@Composable
private fun PhoneSettings(settings: AppSettings) {
    val page = SettingsPlace.page
    BackHandler(enabled = page != null) { SettingsPlace.close() }
    Column(Modifier.fillMaxSize().testTag("settings_screen")) {
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)) {
            if (page == null) PhoneHome(settings, Modifier.weight(1f)) else PhonePageFrame(page, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PhoneHome(settings: AppSettings, modifier: Modifier) {
    val query = SettingsPlace.query
    BackHandler(enabled = query.isNotEmpty()) { SettingsPlace.query = "" }
    val sections = remember(settings.settingsSectionOrder) { Section.ordered(settings.settingsSectionOrder) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 24.dp + app.dayiplayer.ui.phone.LocalBarRoom.current), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(t("Settings"), style = BigTitle.copy(fontSize = 34.sp, lineHeight = 38.sp), modifier = Modifier.padding(start = 4.dp, top = 12.dp))
        SettingsSearchField()
        if (query.isNotBlank()) {
            SearchResults(remember(query, settings.language) { searchSettings(query, tv = false) }, settings, query, columns = 1)
            return@Column
        }
        Category.entries.forEach { category ->
            Text(category.label, style = CategoryTitle.copy(fontSize = 18.sp), modifier = Modifier.padding(start = 4.dp, top = 10.dp))
            Column(Modifier.fillMaxWidth().background(Tokens.Cell, Tokens.RowShape).glassEdge(Tokens.RowShape)) {
                sections.filter { it.category == category }.forEachIndexed { i, s ->
                    if (i > 0) Divider(Modifier.padding(horizontal = 12.dp))
                    FocusSurface(
                        onClick = { SettingsPlace.open(s) }, modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag(s.tag),
                        container = Color.Transparent, shape = Tokens.RowShape, scale = 1f,
                    ) {
                        Row(Modifier.fillMaxWidth().align(Alignment.CenterStart).padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionBadge(s, 36.dp)
                            Column(Modifier.weight(1f)) {
                                Text(s.label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold))
                                Text(s.hint, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = 12.sp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhonePageFrame(page: Section, modifier: Modifier) {
    var barBottom by remember { mutableStateOf(0f) }
    var titleGone by remember(page) { mutableStateOf(false) }
    val shown by animateFloatAsState(if (titleGone) 1f else 0f, label = "bar title")
    val help = remember(page) { RowHelpHost(beside = false, goTo = SettingsPlace.row.takeIf { SettingsPlace.found }, frame = true).also { SettingsPlace.found = false } }
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp)
            .onGloballyPositioned { barBottom = it.positionInRoot().y + it.size.height }
            // A thin line under the bar once the rows go under it.
            .drawBehind { if (shown > 0f) drawLine(Tokens.Outline.copy(alpha = shown), Offset(0f, size.height + 6.dp.toPx()), Offset(size.width, size.height + 6.dp.toPx()), 1.dp.toPx()) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackButton(44.dp)
        Text(
            page.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = shown },
            style = TextStyle(color = Tokens.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold),
        )
    }
    val top = @Composable {
        Column(Modifier.padding(start = 4.dp, top = 4.dp, bottom = 10.dp).onGloballyPositioned { titleGone = it.positionInRoot().y + it.size.height < barBottom }) {
            Text(page.category.label, style = TextStyle(color = Tokens.TextSecondary, fontSize = 14.sp))
            Text(page.label, style = BigTitle.copy(fontSize = 34.sp, lineHeight = 38.sp))
        }
    }
    Box(modifier.fillMaxWidth().padding(top = 6.dp)) {
        CompositionLocalProvider(LocalSectionTop provides top, LocalRowHelp provides help) { key(page) { SectionContent(page) } }
    }
}
