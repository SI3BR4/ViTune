package app.vitune.android.ui.screens.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import app.vitune.android.Database
import app.vitune.android.LocalPlayerServiceBinder
import app.vitune.android.models.Song
import app.vitune.android.radio.RadioController
import app.vitune.android.radio.RadioLibrary
import app.vitune.android.utils.asMediaItem
import app.vitune.android.utils.forcePlay
import app.vitune.android.utils.thumbnail
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.LocalContext
import app.vitune.android.utils.semiBold
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.vitune.android.utils.medium
import app.vitune.android.R
import app.vitune.android.ui.screens.searchRoute
import app.vitune.core.ui.LocalAppearance
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** IDs keep the meaning of the existing home tabs (1, the old Explore tab, is retired). No library migration. */
internal enum class HomeDestination(val id: Int, val title: Int, val icon: Int) {
    Home(0, R.string.navigation_home, R.drawable.navigation_home),
    Playlists(3, R.string.playlists, R.drawable.playlist),
    Artists(4, R.string.artists, R.drawable.person),
    Albums(5, R.string.albums, R.drawable.disc),
    Local(6, R.string.navigation_local, R.drawable.navigation_folder),
    History(7, R.string.history, R.drawable.history),
    Favorites(8, R.string.favorites, R.drawable.heart),
    Downloads(9, R.string.navigation_downloads, R.drawable.navigation_downloads),
    Settings(10, R.string.navigation_settings, R.drawable.settings),
    Offline(11, R.string.offline, R.drawable.airplane),
    Radio(12, R.string.navigation_radio, R.drawable.radio);

    companion object {
        val primary = listOf(Home, Radio, Offline, Settings)
        val library = listOf(Favorites, History, Playlists, Artists, Albums, Local)
    }
}

internal class HomeNavigationState(
    val selected: MutableState<Int>
) {
    val destination get() = HomeDestination.entries.firstOrNull { it.id == selected.value } ?: HomeDestination.Home
    // Content height only. System navigation padding is accounted for separately.
    var barHeight by mutableStateOf(72.dp)
    var toolbarHeight by mutableStateOf(80.dp)
    var closeRoute: (() -> Unit)? = null
    var homeRootVisible by mutableStateOf(false)
    var drawerFraction by mutableFloatStateOf(0f)
    var openPlaylist: ((Long) -> Unit)? = null
    var openDrawer: (() -> Unit)? = null
    /** Everything under the bars, blurred by the bottom bar and the drawer. */
    val haze = HazeState()
    /** The current tab's content, blurred by the top toolbar. */
    val toolbarHaze = HazeState()
    fun select(destination: HomeDestination) {
        closeRoute?.invoke()
        if (selected.value != destination.id) selected.value = destination.id
    }
}

@Composable
internal fun rememberHomeNavigationState(): HomeNavigationState {
    val selected = rememberSaveable { mutableStateOf(HomeDestination.Home.id) }
    return remember(selected) { HomeNavigationState(selected) }
}

@Composable
internal fun HomeNavigationHost(
    state: HomeNavigationState,
    chromeVisible: Boolean,
    content: @Composable BoxScope.() -> Unit
) {
    val (palette, typography) = LocalAppearance.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val menuVisible = app.vitune.android.ui.components.LocalMenuState.current.isDisplayed
    var settleJob by remember { mutableStateOf<Job?>(null) }
    fun settleDrawer(open: Boolean) {
        settleJob?.cancel()
        settleJob = scope.launch {
            animate(state.drawerFraction, if (open) 1f else 0f, animationSpec = tween(180)) { value, _ ->
                state.drawerFraction = value.coerceIn(0f, 1f)
            }
        }
    }
    SideEffect { state.openDrawer = { settleDrawer(true) } }
    BackHandler(enabled = state.destination != HomeDestination.Home && state.drawerFraction == 0f) {
        state.select(HomeDestination.Home)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val drawerWidth = minOf(320.dp, (maxWidth - 56.dp).coerceAtLeast(0.dp))
        val drawerWidthPx = with(density) { drawerWidth.toPx() }.coerceAtLeast(1f)
        fun Modifier.drawerDrag(): Modifier = pointerInput(drawerWidthPx) {
            detectHorizontalDragGestures(
                onDragStart = { settleJob?.cancel() },
                onDragCancel = { settleDrawer(state.drawerFraction >= 0.5f) },
                onDragEnd = { settleDrawer(state.drawerFraction >= 0.5f) }
            ) { change, amount ->
                state.drawerFraction = (state.drawerFraction + amount / drawerWidthPx).coerceIn(0f, 1f)
                change.consume()
            }
        }
        content()
        if (chromeVisible && !menuVisible) {
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .glass(state.haze, palette.background1).navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().onSizeChanged {
                        state.barHeight = with(density) { it.height.toDp() }
                    }.heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically) {
                        HomeDestination.primary.forEach { destination ->
                            val selected = destination == state.destination
                            val label = stringResource(destination.title)
                            val interaction = remember { MutableInteractionSource() }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                                modifier = Modifier.weight(1f).heightIn(min = 72.dp)
                                    .semantics { contentDescription = label }
                                    .selectable(selected, interactionSource = interaction, indication = null,
                                        role = Role.Tab, onClick = { state.select(destination) })
                                    .padding(horizontal = 1.dp, vertical = 8.dp)
                            ) {
                                Box(Modifier.size(width = 56.dp, height = 32.dp)
                                    .background(if (selected) palette.accent else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(16.dp)),
                                    contentAlignment = Alignment.Center) {
                                    Image(painterResource(destination.icon), null,
                                        colorFilter = ColorFilter.tint(if (selected) palette.onAccent else palette.text),
                                        modifier = Modifier.size(22.dp))
                                }
                                BasicText(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                                    style = typography.xxs.copy(color = palette.text, fontSize = 10.sp, lineHeight = 12.sp))
                            }
                        }
                    }
                }
        }
        // Swipe from the left edge (beside Android's Back region) to open; the toolbar's menu button also opens it.
        if (chromeVisible && !menuVisible && state.destination == HomeDestination.Home && state.homeRootVisible) {
            val gestureLeft = with(density) { WindowInsets.systemGestures.getLeft(density, LocalLayoutDirection.current).toDp() }
            Box(Modifier.align(Alignment.CenterStart).padding(start = gestureLeft)
                .padding(top = state.toolbarHeight, bottom = state.barHeight + 96.dp)
                .width(24.dp).fillMaxHeight().drawerDrag())
        }
        if (state.drawerFraction > 0f && chromeVisible && !menuVisible) {
            Box(Modifier.fillMaxSize()
                .background(palette.background0.copy(alpha = 0.65f * state.drawerFraction))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { settleDrawer(false) })
            ModalDrawerSheet(
                drawerContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                drawerContentColor = palette.text,
                drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
                modifier = Modifier.drawerDrag()
                    .offset { IntOffset((drawerWidthPx * (state.drawerFraction - 1f)).roundToInt(), 0) }
                    .width(drawerWidth).fillMaxHeight()
                    .clip(RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp))
                    .glass(state.haze, palette.background1)
            ) {
                LibraryDrawerContent(state, onClose = { settleDrawer(false) })
            }
        }
    }
    // Register after nested route handlers so Back closes an open drawer first.
    BackHandler(enabled = state.drawerFraction > 0f) { settleDrawer(false) }
}

@Composable
internal fun HomeToolbar(state: HomeNavigationState) {
    val (palette, typography) = LocalAppearance.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    DisposableEffect(state) {
        state.homeRootVisible = true
        onDispose { state.homeRootVisible = false }
    }
    Row(Modifier.fillMaxWidth().onSizeChanged { state.toolbarHeight = with(density) { it.height.toDp() } }
        .glass(state.toolbarHaze, palette.background0).statusBarsPadding()
        .heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        NavigationIcon(R.drawable.navigation_menu, stringResource(R.string.navigation_open_menu)) { state.openDrawer?.invoke() }
        BasicText(stringResource(if (state.destination == HomeDestination.Home) R.string.quick_picks else state.destination.title), maxLines = 1, overflow = TextOverflow.Ellipsis, style = typography.l.medium.copy(color = palette.text),
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
        NavigationIcon(R.drawable.search, stringResource(R.string.navigation_search)) { scope.launch { searchRoute.ensureGlobal("") } }
    }
}

@Composable
private fun NavigationIcon(icon: Int, label: String, onClick: () -> Unit) {
    val (palette) = LocalAppearance.current
    Box(Modifier.size(48.dp).clickable(interactionSource = remember { MutableInteractionSource() },
        indication = null, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Image(painterResource(icon), label, colorFilter = ColorFilter.tint(palette.text),
            modifier = Modifier.size(24.dp))
    }
}

/** Frosted glass: blurs what is behind (Android 12+); older phones get a translucent fill. */
@Composable
internal fun Modifier.glass(state: HazeState, tint: Color): Modifier {
    val style = remember(tint) {
        HazeBlurStyle {
            backgroundColor(tint)
            blurRadius(24.dp)
            noiseFactor(0f)
            colorEffects(listOf(HazeColorEffect.tint(tint.copy(alpha = 0.62f))))
            fallbackColorEffect(HazeColorEffect.tint(tint.copy(alpha = 0.94f)))
        }
    }
    return hazeBlur(HazeInput.Sources(state), style)
}

@Composable
private fun LibraryDrawerContent(state: HomeNavigationState, onClose: () -> Unit) {
    val (palette, typography) = LocalAppearance.current
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    remember(context) { RadioLibrary.init(context) }
    val recentSongs by remember { Database.history(3) }.collectAsState(initial = emptyList())
    val radios by RadioLibrary.saved.collectAsState()
    // At least the drawer's height, so Downloads sits at the bottom; scrolls with large fonts.
    BoxWithConstraints(Modifier.fillMaxSize()) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .heightIn(min = maxHeight)
            .statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).background(palette.accent, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.musical_notes), null, colorFilter = ColorFilter.tint(palette.onAccent),
                    modifier = Modifier.size(20.dp))
            }
            BasicText(stringResource(R.string.navigation_library), style = typography.m.semiBold.copy(color = palette.text))
        }

        // Wide, short tiles: they keep their shape; the sections below use the rest of the height.
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeDestination.library.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                    pair.forEach { destination ->
                        val selected = state.destination == destination
                        val label = stringResource(destination.title)
                        Column(
                            verticalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 72.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) palette.accent else palette.text.copy(alpha = 0.07f))
                                .selectable(selected, role = Role.Tab, onClick = { state.select(destination); onClose() })
                                .semantics { contentDescription = label }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Image(painterResource(destination.icon), null,
                                colorFilter = ColorFilter.tint(if (selected) palette.onAccent else palette.text),
                                modifier = Modifier.size(20.dp))
                            val labelStyle = typography.xs.medium.copy(color = if (selected) palette.onAccent else palette.text)
                            BasicText(label, maxLines = 2, style = labelStyle, modifier = Modifier.padding(top = 6.dp),
                                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = labelStyle.fontSize))
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        if (recentSongs.isNotEmpty()) Column {
            SectionTitle(stringResource(R.string.recent_songs))
            recentSongs.forEach { song ->
                RecentSongRow(song) {
                    binder?.player?.forcePlay(song.asMediaItem)
                    onClose()
                }
            }
        }

        if (radios.isNotEmpty()) Column {
            SectionTitle(stringResource(R.string.favorite_radios))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
                radios.forEach { station ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.width(60.dp).clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button, onClickLabel = station.name) {
                                binder?.player?.pause()
                                RadioController.play(context, station, radios)
                                state.select(HomeDestination.Radio)
                                onClose()
                            }
                            .padding(vertical = 2.dp)
                    ) {
                        StationArt(station, 52.dp, 14.dp, 15)
                        BasicText(station.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = typography.xxs.copy(color = palette.text, fontSize = 10.sp))
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))
        val downloadsSelected = state.destination == HomeDestination.Downloads
        val tint = if (downloadsSelected) palette.onAccent else palette.text
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
                .background(if (downloadsSelected) palette.accent else palette.text.copy(alpha = 0.07f))
                .selectable(downloadsSelected, role = Role.Tab,
                    onClick = { state.select(HomeDestination.Downloads); onClose() })
        ) {
            Image(painterResource(HomeDestination.Downloads.icon), null, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(18.dp))
            BasicText(stringResource(HomeDestination.Downloads.title), style = typography.xs.copy(color = tint))
        }
    }    }
}

@Composable
private fun SectionTitle(text: String) {
    val (palette, typography) = LocalAppearance.current
    BasicText(text.uppercase(), style = typography.xxs.copy(color = palette.textSecondary, letterSpacing = 1.sp),
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
}

@Composable
private fun RecentSongRow(song: Song, onClick: () -> Unit) {
    val (palette, typography) = LocalAppearance.current
    val play = stringResource(R.string.radio_play)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = play, onClick = onClick).padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(palette.text.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.musical_notes), null, colorFilter = ColorFilter.tint(palette.textSecondary),
                modifier = Modifier.size(20.dp))
            song.thumbnailUrl?.let {
                AsyncImage(model = it.thumbnail(132), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Column(Modifier.weight(1f)) {
            BasicText(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = typography.xs.copy(color = palette.text))
            song.artistsText?.let {
                BasicText(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = typography.xxs.copy(color = palette.textSecondary))
            }
        }
        Image(painterResource(R.drawable.play), null, colorFilter = ColorFilter.tint(palette.text), modifier = Modifier.size(18.dp))
    }
}
