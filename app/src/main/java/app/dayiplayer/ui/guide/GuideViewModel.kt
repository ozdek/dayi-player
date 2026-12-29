package app.dayiplayer.ui.guide

import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.paging.PagingData
import androidx.paging.cachedIn
import app.dayiplayer.AppGraph
import app.dayiplayer.data.Category
import app.dayiplayer.data.openListIds
import app.dayiplayer.data.db.CategoryRow
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.ProgrammeEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class GuideViewModel(private val graph: AppGraph) : ViewModel() {

    private val repo = graph.channels

    private val _playlist = MutableStateFlow<PlaylistEntity?>(null)
    val playlist: StateFlow<PlaylistEntity?> = _playlist

    private val _category = MutableStateFlow<Category>(Category.All)
    val category: StateFlow<Category> = _category

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    /** Row of the playing channel when the guide opened. */
    var initialRow = 0
        private set

    /** Row of [channel] in the current playlist and category, for screens that position themselves. */
    suspend fun rowOf(channel: ChannelEntity?): Int {
        val p = _playlist.value ?: return 0
        return channel?.let { repo.positionOf(p.id, _category.value, it) } ?: 0
    }

    val playlists: StateFlow<List<PlaylistEntity>> = graph.playlists.playlists
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val customGroups: StateFlow<List<app.dayiplayer.data.db.CustomGroupEntity>> = _playlist.filterNotNull()
        .flatMapLatest { repo.customGroupsIn(it.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val groups: StateFlow<List<CategoryRow>> = _playlist.filterNotNull()
        .flatMapLatest { repo.groups(it.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val channels: Flow<PagingData<ChannelEntity>> = combine(_playlist, _category) { p, c -> p to c }
        .flatMapLatest { (p, c) -> if (p == null) emptyFlow() else repo.page(p.id, c) }
        .cachedIn(viewModelScope)

    /** Programmes per guide reference, loaded for the rows on screen and the window around the view. */
    val programmes = mutableStateMapOf<String, List<ProgrammeEntity>>()
    private val loadedFrom = HashMap<String, Long>()
    private val loadedTo = HashMap<String, Long>()

    /** Called each time the guide opens: picks up the active playlist, group and playing channel. */
    fun open() {
        _ready.value = false
        viewModelScope.launch {
            val settings = graph.settings.settings.first()
            val pid = settings.activePlaylistId ?: return@launch
            val p = graph.playlists.get(pid) ?: return@launch
            val shown = openListIds(settings, graph.playlists.playlists.first(), pid) { graph.player.unlocked.value }
            _category.value = if (settings.favoritesOnly) Category.Favorites else repo.restoreGroup(pid, settings.lastGroup, shown)
            savedGroup = settings.lastGroup
            _playlist.value = p
            // Nothing starts by itself: the guide opens on the playing channel, or the last watched one; OK plays it.
            // A channel still playing from another playlist (kept while browsing this one) isn't in this list.
            val listPid = repo.playlistOf(_category.value, pid)
            val focusOn = graph.player.current.value?.takeIf { it.playlistId == listPid || it.playlistId in shown } ?: settings.lastChannelKey?.let { repo.byKey(listPid, it) }
            // Played from Search or Sports, the channel can be in another group than the one the guide reopens on (owner,
            // 15 Dec: Back from a news channel showed Movies' first row): the guide opens on its own group then, else on All.
            if (focusOn != null && (focusOn.playlistId == pid || focusOn.playlistId in shown) && !settings.favoritesOnly && !repo.contains(pid, _category.value, focusOn)) {
                val own = focusOn.groupName?.takeIf { it.isNotBlank() }?.let { Category.Group(it, focusOn.playlistId.takeIf { id -> id != pid }) }
                listOfNotNull(own, Category.All).firstOrNull { repo.contains(pid, it, focusOn) }?.let { _category.value = it }
            }
            initialRow = focusOn?.let { repo.positionOf(pid, _category.value, it) } ?: 0
            // Guide about to run out (provider publishes day by day): fetch it again in the background.
            graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { graph.playlists.refreshGuideIfRunningOut(pid) }
            _ready.value = true
            app.dayiplayer.data.EventLog.note("Guide", "playlist $pid open, first row $initialRow")
        }
    }

    init {
        // A guide refresh swapped in new programmes: reload what is on screen, in place.
        viewModelScope.launch {
            repo.guideVersion().drop(1).collect {
                // Timed for reports: the app stopped answering a few seconds after such a refresh (reports 132, 133).
                val started = android.os.SystemClock.uptimeMillis()
                var channels = 0
                var count = 0
                for ((window, refs) in loadedFrom.keys.groupBy { loadedFrom.getValue(it) to loadedTo.getValue(it) }) {
                    val loaded = repo.programmes(refs, window.first, window.second)
                    for (ref in refs) programmes[ref] = loaded[ref].orEmpty()
                    channels += refs.size
                    count += loaded.values.sumOf { it.size }
                }
                if (channels > 0) app.dayiplayer.data.EventLog.note("Guide", "new guide on screen: $channels channels, $count programmes read in ${android.os.SystemClock.uptimeMillis() - started} ms")
            }
        }
    }

    /** Loads programmes for [refs] so that [fromMs, toMs] is covered, with a margin for scrolling. */
    fun ensureProgrammes(refs: Collection<String>, fromMs: Long, toMs: Long) {
        if (loadedFrom.size > 300) {
            // Long scrolls kept every channel's programmes in memory; keep the rows on screen.
            val keep = refs.toSet()
            loadedFrom.keys.retainAll(keep); loadedTo.keys.retainAll(keep); programmes.keys.retainAll(keep)
        }
        val need = refs.filter { ref -> (loadedFrom[ref] ?: Long.MAX_VALUE) > fromMs || (loadedTo[ref] ?: Long.MIN_VALUE) < toMs }
        if (need.isEmpty()) return
        val from = fromMs - 2 * HOUR
        val to = toMs + 4 * HOUR
        need.forEach { loadedFrom[it] = from; loadedTo[it] = to }
        viewModelScope.launch {
            val loaded = repo.programmes(need, from, to)
            for (ref in need) programmes[ref] = loaded[ref].orEmpty()
        }
    }

    /** [save] = false while the viewer is only moving through the groups; [rememberGroup] saves it later. */
    fun selectCategory(c: Category, save: Boolean = true) {
        _category.value = c
        initialRow = 0
        if (save) rememberGroup()
    }

    private var savedGroup: String? = null

    fun rememberGroup() {
        val g = Category.remember(_category.value)
        if (g == savedGroup) return
        savedGroup = g
        viewModelScope.launch { graph.settings.update { it.copy(lastGroup = g) } }
    }

    private val prefetched = mutableSetOf<Long>()

    /** Logos of this playlist's channels, fetched in the background once per run. */
    fun prefetchLogos(context: android.content.Context, sizePx: Int) {
        val pid = _playlist.value?.id ?: return
        if (!prefetched.add(pid)) return
        viewModelScope.launch {
            val channels = repo.list(pid, Category.All, limit = 600)
            app.dayiplayer.ui.components.prefetchLogos(context, channels, sizePx)
        }
    }

    /** The channel's own playlist (Favorites from all playlists lists other playlists' channels too). */
    private fun playlistOf(channel: ChannelEntity) = _playlist.value?.takeIf { it.id == channel.playlistId } ?: playlists.value.firstOrNull { it.id == channel.playlistId }

    fun tune(channel: ChannelEntity) = graph.player.tune(channel, playlistOf(channel)?.userAgent)

    /** A programme that already aired, from the channel's archive; false when it has none. */
    fun playCatchup(channel: ChannelEntity, block: FocusBlock): Boolean =
        graph.player.playCatchup(channel, playlistOf(channel), block.programme?.title, block.startMs, block.stopMs)

    /** Shows another playlist: the old channel keeps playing and nothing of the new list starts until the viewer picks a channel. */
    fun switchPlaylist(id: Long) {
        if (graph.player.needsPlaylistPin(id) { switchPlaylist(id) }) return
        app.dayiplayer.data.EventLog.note("Guide", "switching to playlist $id")
        // At once, before anything can save the old playlist's group for the new one.
        _category.value = Category.All
        savedGroup = Category.remember(Category.All)
        viewModelScope.launch {
            // Opens on the new playlist's first group, not on "All channels" (a list of 100,000 channels in some playlists).
            val first = repo.firstGroup(id)
            savedGroup = first
            graph.settings.update { it.copy(activePlaylistId = id, lastChannelKey = null, lastGroup = first) }
            app.dayiplayer.data.EventLog.note("Guide", "playlist $id saved as active")
            open()
            if (graph.settings.settings.first().let { it.openPlaylistOn == app.dayiplayer.data.OpenOn.FAVORITES || it.favoritesOnly }) selectCategory(Category.Favorites)
        }
    }

    companion object {
        private const val HOUR = 3_600_000L
        fun factory(graph: AppGraph): ViewModelProvider.Factory = viewModelFactory { initializer { GuideViewModel(graph) } }
    }
}
