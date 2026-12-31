// Settings pages: Theme, Background, Channel list, Logos and names, Info bar and clock, Menus and groups.
package app.dayiplayer.ui.settings

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.data.OpenOn
import app.dayiplayer.BuildConfig
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.BarSide
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.usesPhoneLayout
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The logo: inside the app at once, the launcher icon once Dayi Player leaves the screen (see AppIcons). */
@Composable
private fun AppIconPicker() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val shown = remember { app.dayiplayer.AppIcons.current(context) }
    var picked by remember { mutableStateOf(app.dayiplayer.AppIcons.pending(context) ?: shown) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        app.dayiplayer.AppIcons.all.forEach { c ->
            val selected = c == picked
            FocusSurface(
                onClick = { app.dayiplayer.AppIcons.choose(context, c); picked = c },
                modifier = Modifier.testTag("app_icon_${c.key}")
                    .then(if (selected) Modifier.border(1.5.dp, Tokens.Cyan, Tokens.SmallShape) else Modifier),
                container = if (selected) Tokens.Selected else Tokens.Cell,
                shape = Tokens.SmallShape,
            ) {
                Column(Modifier.width(96.dp).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(c.preview), contentDescription = null, modifier = Modifier.size(64.dp))
                    Text(
                        t(c.label), maxLines = 2, minLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = if (selected) Tokens.Cyan else Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                    )
                }
            }
        }
    }
    if (picked != shown) Caption(t("The new icon appears after you leave Dayı Player."))
}

/** Appearance → Theme and colours: how the whole app looks. */
@Composable
internal fun ThemePage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    SectionColumn {
        var themesOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        ValueRow(t("Theme"), settings.theme.label, "setting_theme") { themesOpen = !themesOpen }
        if (themesOpen) ThemePicker(settings.theme) { picked -> update { it.withTheme(picked) } }
        var accentsOpen by remember { mutableStateOf(false) }
        ValueRow(t("Accent colour"), settings.accent.label, "setting_accent", swatch = app.dayiplayer.ui.theme.accentOf(settings.accent, settings.theme)) { accentsOpen = true }
        // A drop-down list over the page, in its own window: the settings list scrolls.
        if (accentsOpen) androidx.compose.ui.window.Dialog(
            { accentsOpen = false },
            androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            androidx.compose.runtime.CompositionLocalProvider(app.dayiplayer.ui.components.LocalRowLeft provides null) {
                app.dayiplayer.ui.player.ChoiceDialog(
                    t("Accent colour"),
                    app.dayiplayer.data.AccentColor.entries.map { colour ->
                        app.dayiplayer.ui.player.Choice(colour.label, colour == settings.accent, swatch = app.dayiplayer.ui.theme.accentOf(colour, settings.theme)) {
                            accentsOpen = false
                            update { it.copy(accent = colour) }
                        }
                    },
                    tag = "accent_dialog",
                    onDismiss = { accentsOpen = false },
                )
            }
        }
        ValueRow(t("Font size"), settings.fontSize.label, "setting_font_size") { update { it.copy(fontSize = app.dayiplayer.data.FontSize.entries.after(it.fontSize)) } }
        ToggleRow(t("Animations"), settings.animations, { update { it.copy(animations = !it.animations) } }, tag = "setting_animations")
        ToggleRow(t("Loading spinner"), settings.loadingSpinner, { update { it.copy(loadingSpinner = !it.loadingSpinner) } }, tag = "setting_loading_spinner", caption = t("The spinning wheel while a channel opens or changes."))
        // The Play build has its own single icon (TVphile's); the picker's choices are Dayi Player's.
        if (!BuildConfig.PLAY) {
            // Discussion #83: set once, so folded away.
            Folded(t("App icon"), "setting_app_icon_group") { AppIconPicker() }
        }
    }
}

/** Appearance → Background and transparency: what stands behind the pages of any theme, and how much shows through. */
@Composable
internal fun BackgroundPage() {
    val graph = LocalGraph.current
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    val onTv = LocalFormFactor.current == FormFactor.TV
    var note by remember { mutableStateOf<String?>(null) }
    fun usePhoto(uri: android.net.Uri) {
        scope.launch { note = if (useBackgroundPhoto(context, graph) { context.contentResolver.openInputStream(uri) }) null else t("This picture can't be opened.") }
    }
    val openPicker = rememberPhotoPicker(::usePhoto) { note = t("This device can't pick a file.") }
    var browsing by remember { mutableStateOf(false) }
    if (browsing) PhotoBrowserDialog({ browsing = false; usePhoto(it) }, { browsing = false }) { browsing = false; openPicker() }
    val kind = settings.backgroundKind
    val picture = kind.asset != null || (kind == app.dayiplayer.data.BackgroundKind.PHOTO && settings.backgroundPhoto != 0L)
    SectionColumn {
        var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
        ValueRow(t("Background"), kind.label, "setting_background", caption = t("Behind the pages of every theme. Dark enough for the texts by itself.")) { open = !open }
        if (open) BackgroundPicker(settings) { picked -> update { it.copy(backgroundKind = picked) } }
        if (kind == app.dayiplayer.data.BackgroundKind.COLOUR) {
            ColourPicker(settings.backgroundColour) { picked -> update { it.copy(backgroundColour = picked) } }
            ValueRow(t("Colour style"), settings.backgroundStyle.label, "setting_background_style") { update { it.copy(backgroundStyle = app.dayiplayer.data.BackgroundStyle.entries.after(it.backgroundStyle)) } }
        }
        if (onTv) {
            var sending by remember { mutableStateOf(false) }
            NavRow(t("Send a photo or colour from your phone"), { sending = !sending; note = null }, tag = "setting_background_phone", caption = t("From a phone on the same Wi-Fi: scan the code, choose a photo and send it."))
            if (sending) app.dayiplayer.ui.components.PhonePanel(app.dayiplayer.data.PhoneLink.Form.BACKGROUND, { fields -> note = if (useSentBackground(context, graph, fields)) null else t("This picture can't be opened.") })
        }
        NavRow(t("Choose a photo"), { note = null; if (onTv) browsing = true else openPicker() }, tag = "setting_background_photo", caption = t("From this device. It stays here: backups and sync leave it out."))
        note?.let { Caption(it) }
        if (picture) {
            ValueRow(t("Photo position"), settings.backgroundPlacement.label, "setting_background_placement") { update { it.copy(backgroundPlacement = app.dayiplayer.data.BackgroundPlacement.entries.after(it.backgroundPlacement)) } }
            ValueRow(t("Darken the photo"), if (settings.backgroundDarkness < 0) t("Automatic") else "${settings.backgroundDarkness} %", "setting_background_darkness", caption = t("Automatic: as much as the texts need to be readable.")) { update { it.copy(backgroundDarkness = listOf(-1, 0, 20, 40, 60, 80).after(it.backgroundDarkness)) } }
            ValueRow(t("Blur the photo"), if (settings.backgroundBlur == 0) t("Off") else "${settings.backgroundBlur} / 3", "setting_background_blur") { update { it.copy(backgroundBlur = listOf(0, 1, 2, 3).after(it.backgroundBlur)) } }
        }
        if (settings.backgroundPhoto != 0L) NavRow(t("Remove your photo"), {
            scope.launch {
                graph.settings.update { it.copy(backgroundPhoto = 0, backgroundKind = if (it.backgroundKind == app.dayiplayer.data.BackgroundKind.PHOTO) app.dayiplayer.data.BackgroundKind.THEME else it.backgroundKind) }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.dayiplayer.data.BackgroundPhoto.keepOnly(context, 0) }
            }
        }, tag = "setting_background_remove", danger = true)
        Heading(t("Transparency"))
        ValueRow(t("Card transparency"), if (settings.cardTransparency < 0) t("Automatic") else "${settings.cardTransparency} %", "setting_card_transparency", caption = t("Cards and rows on the pages, over a background of yours or a glass theme.")) { update { it.copy(cardTransparency = listOf(-1, 0, 20, 40, 60, 80, 100).after(it.cardTransparency)) } }
        ValueRow(t("Panel transparency"), "${settings.panelTransparency} %", "setting_transparency", caption = t("The lists and menus over the video.")) { update { it.copy(panelTransparency = listOf(0, 20, 40, 60).after(it.panelTransparency)) } }
    }
}

/** Appearance → Channel list: what the list over the video shows and when it closes. */
@Composable
internal fun ChannelListPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    // Where the Live screen is the guide (TV, tablet held sideways), the buttons are its two tabs.
    val portrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    val phoneLayout = usesPhoneLayout(LocalFormFactor.current, portrait)
    SectionColumn {
        Heading(t("Behaviour"))
        ToggleRow(
            t("Buttons above the channel list"), settings.menu.listButtons, { update { it.copy(menu = it.menu.copy(listButtons = !it.menu.listButtons)) } }, tag = "setting_list_buttons",
            caption = if (!phoneLayout) t("The \"TV guide\" and \"This channel\" tabs above the guide. Hold OK on a channel for its programmes.")
            else t("The playlist, views, search and groups under the video. Off leaves small Groups and Search buttons beside the channel's name."),
        )
        ToggleRow(t("Channel list with a small video window"), settings.listPreview, { update { it.copy(listPreview = !it.listPreview) } }, tag = "setting_list_preview")
        ToggleRow(t("Stay on the channel list after switching"), settings.stayOnList, { update { it.copy(stayOnList = !it.stayOnList) } }, tag = "setting_stay_on_list")
        ValueRow(t("Play the channel you stop on in the list"), if (settings.autoplayDelaySec == 0) t("Off") else "after ${settings.autoplayDelaySec} s", "setting_autoplay") {
            update { it.copy(autoplayDelaySec = listOf(0, 1, 2, 3).after(it.autoplayDelaySec)) }
        }
        ValueRow(
            t("Close the channel list and options after"),
            if (settings.panelTimeoutSec == 0) t("Never") else "${settings.panelTimeoutSec} s",
            "setting_panel_timeout",
        ) { update { it.copy(panelTimeoutSec = listOf(0, 10, 20, 30).after(it.panelTimeoutSec)) } }
        Heading(t("Programme info"))
        ToggleRow(t("Show what's on in the channel list"), settings.listShowProgramme, { update { it.copy(listShowProgramme = !it.listShowProgramme) } }, tag = "setting_list_programme")
        ToggleRow(t("Show descriptions in the channel list"), settings.listShowDescription, { update { it.copy(listShowDescription = !it.listShowDescription) } }, tag = "setting_list_description")
        ToggleRow(t("The channel's programmes beside the list"), settings.programmesBesideList, { update { it.copy(programmesBesideList = !it.programmesBesideList) } }, tag = "setting_programmes_beside_list",
            caption = if (LocalFormFactor.current == FormFactor.TV) t("Right goes to them: OK plays an aired one from the archive, the one on now, or sets a reminder for a later one.")
            else t("The › beside a channel shows them: tap an aired one to play it from the archive, or a later one for a reminder. Hold one for its description."))
        // Discussion #131 (baloo2): with both off, the Channels action shows the list alone.
        ToggleRow(t("The channel's details beside the list"), settings.detailsBesideList, { update { it.copy(detailsBesideList = !it.detailsBesideList) } }, tag = "setting_details_beside_list", caption = t("What's on and next beside the list when its programmes aren't shown. With both off, only the channel list opens."))
    }
}

/** Appearance → Logos and names: how a channel looks in the lists. */
@Composable
internal fun LogosPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    SectionColumn {
        Heading(t("Names"))
        ToggleRow(t("Tidier channel names"), settings.plainChannelNames, {
            val on = !settings.plainChannelNames
            scope.launch { graph.settings.update { it.copy(plainChannelNames = on) }; graph.playlists.applyPlainNames(on) }
        }, tag = "setting_plain_names", caption = t("Styled letters such as ⓋⒾⓅ or ᴿᴬᵂ become plain, symbols go, and rows like \"##### UK SPORTS #####\" that only separate the list are hidden."))
        ToggleRow(t("Two-line channel names"), settings.twoLineNames, { update { it.copy(twoLineNames = !it.twoLineNames) } }, tag = "setting_two_line_names", caption = t("When off, a name that doesn't fit scrolls while its row is selected."))
        ToggleRow(t("Playlist abbreviation beside channel names"), settings.menu.listNames, { update { it.copy(menu = it.menu.copy(listNames = !it.menu.listNames)) } }, tag = "setting_list_names", caption = t("A short mark shows which playlist a channel, or a film or series group, is from. Needs two or more playlists."))
        Heading(t("Logos"))
        ToggleRow(t("Bigger channel logos"), settings.bigLogos, { update { it.copy(bigLogos = !it.bigLogos) } }, tag = "setting_big_logos")
        ValueRow(t("Logo style"), settings.logoStyle.label, "setting_logo_style") { update { it.copy(logoStyle = app.dayiplayer.data.LogoStyle.entries.after(it.logoStyle)) } }
        ToggleRow(t("Prefer the guide's channel logos"), settings.guideLogosFirst, { update { it.copy(guideLogosFirst = !it.guideLogosFirst) } }, tag = "setting_guide_logos_first", caption = t("Off: the playlist's logo comes first and the guide's icon fills in where it has none."))
        val logoContext = androidx.compose.ui.platform.LocalContext.current
        var folderNote by remember { mutableStateOf<String?>(null) }
        val folderPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                runCatching { logoContext.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                update { it.copy(logoFolder = uri.toString()) }
            }
        }
        NavRow(
            if (settings.logoFolder == null) t("Choose a logos folder") else t("Change the logos folder"),
            { runCatching { folderPicker.launch(null) }.onFailure { folderNote = t("This device can't pick a folder.") } },
            tag = "setting_logo_folder",
            caption = folderNote ?: t("Pictures named like a channel (for example \"BBC One.png\") replace its logo."),
        )
        if (settings.logoFolder != null) NavRow(t("Stop using the folder"), { update { it.copy(logoFolder = null) } }, tag = "setting_logo_folder_off")
        // Logos and posters load again from the provider: for pictures that changed or broke.
        var cacheCleared by remember { mutableStateOf(false) }
        NavRow(if (cacheCleared) t("Picture cache cleared") else t("Clear picture cache"), {
            coil3.SingletonImageLoader.get(logoContext).let { it.memoryCache?.clear(); it.diskCache?.clear() }
            cacheCleared = true
        }, tag = "setting_clear_images")
    }
}

/** Appearance → Info bar and clock. */
@Composable
internal fun InfoBarPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    SectionColumn {
        Heading(t("Player screen"))
        val nav = LocalNavigator.current
        NavRow(t("Player layout"), { nav.push(Screen.InfoBarLayout) }, tag = "setting_info_bar_layout", caption = t("The order and place of everything in the live TV info bar and the film player."))
        Heading(t("Info bar"))
        val seconds = settings.bannerTimeoutMs / 1000
        ValueRow(t("Info bar stays for"), "$seconds s", "setting_banner_timeout") { update { it.copy(bannerTimeoutMs = nextBanner(it.bannerTimeoutMs)) } }
        ToggleRow(t("Solid black info bar"), settings.solidInfoBar, { update { it.copy(solidInfoBar = !it.solidInfoBar) } }, tag = "setting_solid_info_bar")
        ToggleRow(t("Show video and sound details"), settings.showStreamBadges, { update { it.copy(showStreamBadges = !it.showStreamBadges) } }, tag = "setting_stream_badges", caption = t("The resolution, frame rate, codecs and sound format in the info bar."))
        ToggleRow(t("Show playlist and group name in the info bar"), settings.infoBar.showSource, { update { it.copy(infoBar = it.infoBar.copy(showSource = !it.infoBar.showSource)) } }, tag = "setting_show_source")
        ToggleRow(t("Show the real picture size (1920×1080) in the info bar"), settings.showPixelResolution, { update { it.copy(showPixelResolution = !it.showPixelResolution) } }, tag = "setting_pixel_resolution")
        ToggleRow(t("Show network speed (Mb/s) while playing"), settings.showNetworkSpeed, { update { it.copy(showNetworkSpeed = !it.showNetworkSpeed) } }, tag = "setting_network_speed")
        Heading(t("Clock"))
        ToggleRow(t("Show clock"), settings.showClock, { update { it.copy(showClock = !it.showClock) } }, tag = "setting_show_clock")
        ValueRow(t("Clock size"), settings.clockSize.label, "setting_clock_size") { update { it.copy(clockSize = app.dayiplayer.data.ClockSize.entries.after(it.clockSize)) } }
        ToggleRow(t("Show the date"), settings.clockShowDate, { update { it.copy(clockShowDate = !it.clockShowDate) } }, tag = "setting_clock_date")
        ToggleRow(t("Also show the clock on movies and series"), settings.clockOnVod, { update { it.copy(clockOnVod = !it.clockOnVod) } }, tag = "setting_clock_on_vod", caption = t("Uses the corner chosen below; the top right when it is off."))
        ValueRow(t("Clock text colour"), settings.clockTextColor.label, "setting_clock_text_color") { update { it.copy(clockTextColor = app.dayiplayer.data.ClockTextColor.entries.after(it.clockTextColor)) } }
        ValueRow(t("Clock background"), settings.clockBackground.label, "setting_clock_background") { update { it.copy(clockBackground = app.dayiplayer.data.ClockBackground.entries.after(it.clockBackground)) } }
        ValueRow(t("Clock on the video"), settings.clockCorner.label, "setting_clock_corner") { update { it.copy(clockCorner = app.dayiplayer.data.ClockCorner.entries.after(it.clockCorner)) } }
    }
}

/** Appearance → Menus and groups: the groups list, the top bar and the order of these pages. */
@Composable
internal fun MenusPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    SectionColumn {
        val nav = LocalNavigator.current
        Heading(t("Sections in the menu"))
        Caption(t("Turn off what you don't use and it leaves the menus. Nothing is deleted, and you can turn it back on here."))
        ToggleRow(t("Show the home page"), settings.showHome, { update { it.copy(showHome = !it.showHome) } }, tag = "setting_show_home", caption = t("Home in the menu: what's on now, soon and tonight on your favourites and the channels you watched last, and films to go on with."))
        NavRow(t("Home page sections"), { nav.push(Screen.HomeSections) }, tag = "setting_home_sections", caption = t("Choose what the home page shows and in what order; add lists from TMDB."))
        WeatherCityRow(settings) { update(it) }
        ToggleRow(
            t("Show the TV guide"), settings.menu.guide, { update { it.copy(menu = it.menu.copy(guide = !it.menu.guide)) } }, tag = "setting_show_guide",
            caption = t("When off, the TV guide leaves the top and bottom bars. You can still open it from live TV."),
        )
        ToggleRow(t("Show Sports"), settings.showSports, { update { it.copy(showSports = !it.showSports) } }, tag = "setting_show_sports", caption = t("Off takes Sports out of the menus and the games out of an empty Search. Turn it back on here."))
        ToggleRow(t("Show Radar"), settings.menu.radar, { update { it.copy(menu = it.menu.copy(radar = !it.menu.radar)) } }, tag = "setting_show_radar")
        ToggleRow(t("Show Radio"), settings.menu.radio, { update { it.copy(menu = it.menu.copy(radio = !it.menu.radio)) } }, tag = "setting_show_radio")
        ToggleRow(t("Show Movies & Series"), settings.menu.library, { update { it.copy(menu = it.menu.copy(library = !it.menu.library)) } }, tag = "setting_show_library")
        ToggleRow(t("Show Recordings"), settings.menu.recordings, { update { it.copy(menu = it.menu.copy(recordings = !it.menu.recordings)) } }, tag = "setting_show_recordings")
        Heading(t("Order and layout"))
        // Phones have Movies and Series in the bottom bar, each its own tab.
        if (LocalFormFactor.current != FormFactor.PHONE) {
            ToggleRow(t("Movies and series in one entry"), settings.libraryTogether, { update { it.copy(library = it.library.copy(together = !it.library.together)) } }, tag = "setting_library_together", caption = t("One entry in the menu, with a tab for each. When off, Movies and Series each have their own."))
        }
        NavRow(t("Button order"), { nav.push(Screen.RailOrder) }, tag = "setting_order_rail")
        NavRow(t("Top and bottom bar buttons"), { nav.push(Screen.BarPlaces) }, tag = "setting_bar_places")
        val phone = LocalFormFactor.current == FormFactor.PHONE
        // A phone's, unset: left on the home page, the right end beside the Live screen's title (without a home page).
        // A TV's or tablet's, unset ("Standard"): the menu in the middle, the buttons after it.
        val side = if (phone) settings.menu.phoneTopSide ?: if (settings.showHome) BarSide.LEFT else BarSide.RIGHT else settings.menu.tvTopSide
        val sides: List<BarSide?> = if (phone) BarSide.entries else listOf(null) + BarSide.entries
        val value = when (side) {
            null -> t("Standard")
            BarSide.LEFT -> t("Left")
            BarSide.CENTER -> t("Center")
            BarSide.RIGHT -> t("Right")
        }
        ValueRow(t("Top bar alignment"), value, "setting_top_side") {
            val next = sides[(sides.indexOf(side) + 1) % sides.size]
            update { it.copy(menu = if (phone) it.menu.copy(phoneTopSide = next) else it.menu.copy(tvTopSide = next)) }
        }
        // Where the weather and date are (on TVs and tablets the clock too); unset, a phone's are away from its top buttons.
        val dayLeft = (settings.menu.daySide ?: if (phone && side == BarSide.RIGHT) BarSide.LEFT else BarSide.RIGHT) == BarSide.LEFT
        ValueRow(t("Weather and date"), if (settings.menu.dayBottom) t("Bottom") else t("Top"), "setting_day_place") {
            update { it.copy(menu = it.menu.copy(dayBottom = !it.menu.dayBottom)) }
        }
        ValueRow(t("Weather and date side"), if (dayLeft) t("Left") else t("Right"), "setting_day_side") {
            update { it.copy(menu = it.menu.copy(daySide = if (dayLeft) BarSide.RIGHT else BarSide.LEFT)) }
        }
        NavRow(t("Order of the settings menu"), { nav.push(Screen.SettingsOrder) }, tag = "setting_order_sections")
        ToggleRow(t("Continue watching on the TV's home screen"), settings.homeWatchNext, { update { it.copy(homeWatchNext = !it.homeWatchNext) } }, tag = "setting_home_watch_next", caption = t("Films and episodes you haven't finished appear in the home screen's Watch Next row (Android TV, not Fire TV)."))
    }
}

/** Channels and guide → Groups: what the group list shows, how it looks and what happens in it. */
@Composable
internal fun GroupsPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    SectionColumn {
        val nav = LocalNavigator.current
        Heading(t("What the group list shows"))
        ToggleRow(t("Show \"All channels\""), settings.showAllChannels, { update { it.copy(showAllChannels = !it.showAllChannels) } }, tag = "setting_show_all")
        // Every enabled playlist's channels in one group (with two playlists or more).
        ToggleRow(t("Show \"All channels in all playlists\""), settings.allPlaylistsChannels, { update { it.copy(allPlaylistsChannels = !it.allPlaylistsChannels) } }, tag = "setting_all_playlists_channels")
        ToggleRow(t("Show \"Favorites\""), settings.showFavoritesGroup, { update { it.copy(showFavoritesGroup = !it.showFavoritesGroup) } }, tag = "setting_show_favorites")
        ToggleRow(t("Show \"Recent\""), settings.showRecentGroup, { update { it.copy(showRecentGroup = !it.showRecentGroup) } }, tag = "setting_show_recent")
        ToggleRow(t("Show \"Catch-up\": every channel with an archive"), settings.showCatchupGroup, { update { it.copy(showCatchupGroup = !it.showCatchupGroup) } }, tag = "setting_show_catchup")
        ToggleRow(t("Show Favorites only"), settings.favoritesOnly, { update { it.copy(favoritesOnly = !it.favoritesOnly) } }, tag = "setting_favorites_only", caption = t("The groups list offers only your favorites, and every playlist opens on them."))
        Heading(t("Look"))
        ToggleRow(t("Channel counts beside the groups"), settings.groupCounts, { update { it.copy(groupCounts = !it.groupCounts) } }, tag = "setting_group_counts")
        ToggleRow(t("Playlists as sections in the groups"), settings.playlistSections, { update { it.copy(playlistSections = !it.playlistSections) } }, tag = "setting_playlist_sections")
        ToggleRow(t("Two-line group names"), settings.twoLineGroups, { update { it.copy(twoLineGroups = !it.twoLineGroups) } }, tag = "setting_two_line_groups", caption = t("When off, a name that doesn't fit scrolls while its row is selected."))
        Heading(t("Editing"))
        // Hide, show and order the playlist's groups (also in a channel's menu): where people coming from other players look.
        settings.activePlaylistId?.let { pid ->
            NavRow(t("Manage groups"), { nav.push(Screen.ManageGroups(pid)) }, tag = "setting_manage_groups")
        }
        ValueRow(t("Open a playlist on"), settings.openPlaylistOn.label, "setting_open_on") {
            scope.launch { graph.settings.update { it.copy(openPlaylistOn = OpenOn.entries.after(it.openPlaylistOn)) } }
        }
        ToggleRow(t("Number every group 1, 2, 3…"), settings.numberEachGroup, { scope.launch { graph.settings.update { it.copy(numberEachGroup = !it.numberEachGroup) } } }, tag = "setting_number_each_group", caption = t("Each group counts its channels from 1, and the number keys pick from the group you are in. All channels keeps the playlist's numbers."))
        ToggleRow(t("Don't load hidden groups"), settings.skipHiddenGroups, {
            scope.launch {
                graph.settings.update { it.copy(skipHiddenGroups = !it.skipHiddenGroups) }
                graph.appScope.launch { graph.playlists.syncAll() } // the change shows after a reload
            }
        }, tag = "setting_skip_hidden", caption = t("Hidden groups are left out when a playlist loads, guide included: much faster with very big playlists. Showing a group again reloads the playlist."))
        Heading(t("Recently watched"))
        ValueRow(t("Channels to keep"), "${settings.recentCount}", "setting_recent_count") {
            scope.launch { graph.settings.update { it.copy(recentCount = listOf(20, 50, 100).after(it.recentCount)) } }
        }
        ValueRow(t("Add a channel after watching for"), "${settings.recentDelaySec} s", "setting_recent_delay") {
            scope.launch { graph.settings.update { it.copy(recentDelaySec = listOf(3, 5, 10, 30).after(it.recentDelaySec)) } }
        }
    }
}

private fun nextBanner(ms: Int): Int = listOf(3_000, 4_000, 6_000, 8_000).let { list -> list[(list.indexOf(ms).coerceAtLeast(0) + 1) % list.size] }
