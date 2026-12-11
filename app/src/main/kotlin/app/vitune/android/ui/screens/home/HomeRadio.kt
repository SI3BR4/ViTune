package app.vitune.android.ui.screens.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vitune.android.LocalPlayerAwareWindowInsets
import app.vitune.android.LocalPlayerServiceBinder
import app.vitune.android.R
import androidx.media3.common.MediaItem
import app.vitune.android.Database
import app.vitune.android.query
import app.vitune.android.internal
import app.vitune.android.radio.findRadioSong
import app.vitune.android.radio.parseRadioTitle
import app.vitune.android.service.PrecacheService
import app.vitune.android.utils.thumbnail
import app.vitune.android.utils.toast
import kotlinx.coroutines.flow.flowOf
import app.vitune.android.radio.RadioBrowser
import app.vitune.android.radio.RadioCategory
import app.vitune.android.radio.RadioController
import app.vitune.android.radio.RadioLibrary
import app.vitune.android.radio.RadioStation
import app.vitune.android.utils.medium
import app.vitune.android.utils.semiBold
import app.vitune.core.ui.LocalAppearance
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import kotlin.math.absoluteValue
import kotlin.time.Duration.Companion.minutes

private val stationColors = listOf(
    Color(0xffc2410c), Color(0xff0e7490), Color(0xff7c3aed), Color(0xffb91c1c),
    Color(0xff15803d), Color(0xff1d4ed8), Color(0xffbe185d), Color(0xff4d7c0f)
)

private fun RadioStation.color() = stationColors[id.hashCode().absoluteValue % stationColors.size]

@Composable
private fun RadioCategory.label() = stringResource(
    when (this) {
        RadioCategory.Brazil -> R.string.radio_category_brazil
        RadioCategory.World -> R.string.radio_category_world
        RadioCategory.Sertanejo -> R.string.radio_category_sertanejo
        RadioCategory.Pop -> R.string.radio_category_pop
        RadioCategory.Rock -> R.string.radio_category_rock
        RadioCategory.Gospel -> R.string.radio_category_gospel
        RadioCategory.News -> R.string.radio_category_news
        RadioCategory.Mpb -> R.string.radio_category_mpb
        RadioCategory.Jazz -> R.string.radio_category_jazz
        RadioCategory.Electronic -> R.string.radio_category_electronic
    }
)

/** The Radio tab: browse the Radio Browser catalogue (as Shortwave does) and keep favourite stations. */
@Composable
internal fun HomeRadio() {
    val context = LocalContext.current
    val (palette, typography) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current
    val padding = LocalPlayerAwareWindowInsets.current.asPaddingValues()
    remember(context) { RadioLibrary.init(context) }

    var showSaved by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf(RadioCategory.Brazil) }
    var query by rememberSaveable { mutableStateOf("") }
    var stations by remember { mutableStateOf<List<RadioStation>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    val saved by RadioLibrary.saved.collectAsState()

    LaunchedEffect(category, query, reload) {
        if (query.isNotBlank()) delay(450)
        stations = null
        failed = false
        try {
            stations = if (query.isBlank()) RadioBrowser.category(category) else RadioBrowser.search(name = query)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }

    fun play(station: RadioStation, list: List<RadioStation>) {
        binder?.player?.pause()
        RadioController.play(context, station, list)
    }

    val current = RadioController.current

    Box(Modifier.fillMaxSize().background(palette.background0)) {
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + if (current != null) 88.dp else 16.dp
            ),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "tabs") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    SegmentButton(stringResource(R.string.radio_discover), !showSaved, Modifier.weight(1f)) { showSaved = false }
                    SegmentButton(stringResource(R.string.radio_my_stations), showSaved, Modifier.weight(1f)) { showSaved = true }
                }
            }

            if (showSaved) {
                if (saved.isEmpty()) item(key = "empty") { Message(stringResource(R.string.radio_empty_saved)) }
                items(saved, key = { "saved-" + it.id }) { station ->
                    StationRow(station, current?.id == station.id, true) { play(station, saved) }
                }
            } else {
                item(key = "search") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .heightIn(min = 48.dp)
                            .background(palette.background1, RoundedCornerShape(24.dp))
                            .padding(horizontal = 16.dp)
                    ) {
                        Image(painterResource(R.drawable.search), null, colorFilter = ColorFilter.tint(palette.textSecondary),
                            modifier = Modifier.size(20.dp))
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) BasicText(stringResource(R.string.radio_search_hint),
                                style = typography.xs.copy(color = palette.textSecondary), maxLines = 1)
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = typography.xs.copy(color = palette.text),
                                cursorBrush = SolidColor(palette.text),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (query.isNotEmpty()) Image(painterResource(R.drawable.close), stringResource(R.string.radio_close),
                            colorFilter = ColorFilter.tint(palette.textSecondary),
                            modifier = Modifier.size(20.dp).clickable { query = "" })
                    }
                }
                if (query.isBlank()) item(key = "chips") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        modifier = Modifier.padding(vertical = 6.dp)
                    ) {
                        items(RadioCategory.entries) { item ->
                            val selected = item == category
                            BasicText(
                                item.label(),
                                style = typography.xxs.copy(color = if (selected) palette.background0 else palette.text),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (selected) palette.text else Color.Transparent)
                                    .border(1.dp, palette.background2, RoundedCornerShape(18.dp))
                                    .clickable(role = Role.Tab) { category = item }
                                    .padding(horizontal = 16.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
                item(key = "title") {
                    BasicText(
                        if (query.isBlank()) stringResource(R.string.radio_most_listened) + " · " + category.label()
                        else stringResource(R.string.radio_results),
                        style = typography.s.medium.copy(color = palette.text),
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp)
                    )
                }
                val list = stations
                when {
                    failed -> item(key = "error") {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Message(stringResource(R.string.radio_load_error))
                            SegmentButton(stringResource(R.string.radio_try_again), true, Modifier.padding(top = 4.dp)) { reload++ }
                        }
                    }
                    list == null -> items(6, key = { "loading-$it" }) { StationPlaceholder() }
                    list.isEmpty() -> item(key = "none") { Message(stringResource(R.string.radio_no_results)) }
                    else -> items(list, key = { it.id }) { station ->
                        StationRow(station, current?.id == station.id, saved.any { it.id == station.id }) { play(station, list) }
                    }
                }
            }
        }

        if (current != null) RadioMiniPlayer(
            station = current,
            onOpen = { playerOpen = true },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = padding.calculateBottomPadding() + 8.dp, start = 10.dp, end = 10.dp)
        )
    }

    if (playerOpen && current != null) {
        BackHandler { playerOpen = false }
        RadioNowPlaying(current, saved.any { it.id == current.id }, onClose = { playerOpen = false })
    }
    if (current == null && playerOpen) playerOpen = false
}

@Composable
private fun SegmentButton(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val (palette, typography) = LocalAppearance.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) palette.accent else palette.background1)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp)
    ) {
        val style = typography.xs.medium.copy(color = if (selected) palette.onAccent else palette.text)
        // Shrinks instead of cutting the label when the phone uses a large font.
        BasicText(text, maxLines = 1, style = style,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize))
    }
}

@Composable
private fun Message(text: String) {
    val (palette, typography) = LocalAppearance.current
    BasicText(
        text,
        style = typography.xs.copy(color = palette.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 32.dp)
    )
}

@Composable
internal fun StationArt(station: RadioStation, size: Dp, corner: Dp, fontSize: Int) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(RoundedCornerShape(corner)).background(station.color())
    ) {
        BasicText(station.initials, style = androidx.compose.ui.text.TextStyle(
            color = Color.White, fontSize = fontSize.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
        if (station.favicon != null) {
            var loaded by remember(station.favicon) { mutableStateOf(false) }
            AsyncImage(
                model = station.favicon,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                modifier = Modifier.fillMaxSize().background(if (loaded) Color.White else Color.Transparent)
            )
        }
    }
}

@Composable
private fun StationRow(station: RadioStation, playing: Boolean, saved: Boolean, onClick: () -> Unit) {
    val (palette, typography) = LocalAppearance.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (playing) palette.background1 else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp)
    ) {
        StationArt(station, 48.dp, 12.dp, 15)
        Column(Modifier.weight(1f)) {
            BasicText(station.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = typography.xs.copy(color = if (playing) palette.accent else palette.text))
            if (station.details.isNotEmpty()) BasicText(station.details, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = typography.xxs.copy(color = palette.textSecondary))
        }
        HeartButton(saved) { RadioLibrary.toggle(station) }
    }
}

@Composable
private fun HeartButton(saved: Boolean, onClick: () -> Unit) {
    val (palette) = LocalAppearance.current
    val label = stringResource(if (saved) R.string.radio_saved else R.string.radio_save)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(48.dp).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null,
            role = Role.Checkbox, onClickLabel = label, onClick = onClick
        )
    ) {
        Image(
            painterResource(if (saved) R.drawable.heart else R.drawable.heart_outline), label,
            colorFilter = ColorFilter.tint(if (saved) palette.red else palette.textSecondary),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun StationPlaceholder() {
    val (palette) = LocalAppearance.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Box(Modifier.size(48.dp).background(palette.background1, RoundedCornerShape(12.dp)))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.height(12.dp).widthIn(min = 160.dp).background(palette.background1, RoundedCornerShape(4.dp)))
            Box(Modifier.height(10.dp).widthIn(min = 100.dp).background(palette.background1, RoundedCornerShape(4.dp)))
        }
    }
}

@Composable
private fun StatusLine(station: RadioStation, showSong: Boolean = true) {
    val (palette, typography) = LocalAppearance.current
    val text = when {
        RadioController.hasError -> stringResource(R.string.radio_stream_error)
        RadioController.isBuffering -> stringResource(R.string.radio_connecting)
        else -> RadioController.nowPlaying?.takeIf { showSong } ?: stringResource(R.string.radio_live)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!RadioController.hasError && !RadioController.isBuffering) Box(
            Modifier.size(7.dp).background(if (RadioController.isPlaying) palette.red else palette.textDisabled, CircleShape)
        )
        BasicText(text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = typography.xxs.copy(color = if (RadioController.hasError) palette.red else palette.textSecondary))
    }
}

@Composable
private fun RadioMiniPlayer(station: RadioStation, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val (palette, typography) = LocalAppearance.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.background2)
            .clickable(onClick = onOpen)
            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
    ) {
        StationArt(station, 44.dp, 10.dp, 13)
        Column(Modifier.weight(1f)) {
            BasicText(station.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = typography.xs.copy(color = palette.text))
            StatusLine(station)
        }
        RoundIcon(
            if (RadioController.isPlaying) R.drawable.pause else R.drawable.play,
            stringResource(if (RadioController.isPlaying) R.string.radio_pause else R.string.radio_play),
            Color.Transparent, palette.text, 48.dp
        ) { RadioController.togglePlayPause(context) }
        RoundIcon(R.drawable.close, stringResource(R.string.radio_stop), Color.Transparent, palette.textSecondary, 40.dp) {
            RadioController.stop()
        }
    }
}

@Composable
private fun RoundIcon(icon: Int, label: String, background: Color, tint: Color, size: Dp, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(CircleShape).background(background)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
    ) {
        Image(painterResource(icon), label, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(size * 0.42f))
    }
}

@Composable
private fun RadioNowPlaying(station: RadioStation, saved: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val (palette, typography) = LocalAppearance.current
    var sleepMenu by remember { mutableStateOf(false) }
    // Stays between the app's top toolbar and the bottom bar, which are drawn over this tab.
    val insets = LocalPlayerAwareWindowInsets.current.asPaddingValues()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background0)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
            .padding(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding())
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            RoundIcon(R.drawable.chevron_down, stringResource(R.string.radio_close), Color.Transparent, palette.text, 48.dp, onClose)
            BasicText(stringResource(R.string.radio_listening), style = typography.xxs.copy(color = palette.textSecondary,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center), modifier = Modifier.weight(1f))
            Spacer(Modifier.size(48.dp))
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth(0.6f).aspectRatio(1f)) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp))) { StationArtFill(station) }
        }
        Spacer(Modifier.height(28.dp))
        BasicText(station.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = typography.l.semiBold.copy(color = palette.text, textAlign = androidx.compose.ui.text.style.TextAlign.Center))
        if (station.details.isNotEmpty()) BasicText(station.details, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = typography.xxs.copy(color = palette.textSecondary), modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(14.dp))
        Box(Modifier.clip(RoundedCornerShape(16.dp)).background(palette.background1).padding(horizontal = 14.dp, vertical = 6.dp)) {
            StatusLine(station, showSong = false)
        }
        RadioController.nowPlaying?.let { song -> RadioSongCard(song) }
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            RoundIcon(R.drawable.play_skip_back, stringResource(R.string.radio_previous), Color.Transparent, palette.text, 52.dp) {
                RadioController.previous(context)
            }
            RoundIcon(
                if (RadioController.isPlaying) R.drawable.pause else R.drawable.play,
                stringResource(if (RadioController.isPlaying) R.string.radio_pause else R.string.radio_play),
                palette.accent, palette.onAccent, 76.dp
            ) { RadioController.togglePlayPause(context) }
            RoundIcon(R.drawable.play_skip_forward, stringResource(R.string.radio_next), Color.Transparent, palette.text, 52.dp) {
                RadioController.next(context)
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(
                icon = if (saved) R.drawable.heart else R.drawable.heart_outline,
                iconTint = if (saved) palette.red else palette.text,
                text = stringResource(if (saved) R.string.radio_saved else R.string.radio_save)
            ) { RadioLibrary.toggle(station) }
            val sleepAt = RadioController.sleepAtMillis
            Pill(
                icon = R.drawable.alarm,
                iconTint = if (sleepAt != null) palette.accent else palette.text,
                text = sleepAt?.let { stringResource(R.string.radio_sleep_at, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it))) }
                    ?: stringResource(R.string.radio_sleep)
            ) { sleepMenu = !sleepMenu }
        }
        if (sleepMenu) FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        ) {
            listOf(15, 30, 60, 0).forEach { minutes ->
                Pill(
                    icon = null, iconTint = palette.text,
                    text = if (minutes == 0) stringResource(R.string.radio_sleep_off) else stringResource(R.string.radio_sleep_minutes, minutes)
                ) {
                    RadioController.sleepAfter(if (minutes == 0) null else minutes.minutes)
                    sleepMenu = false
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StationArtFill(station: RadioStation) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().background(station.color())) {
        BasicText(station.initials, style = androidx.compose.ui.text.TextStyle(
            color = Color.White, fontSize = 64.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
        if (station.favicon != null) {
            var loaded by remember(station.favicon) { mutableStateOf(false) }
            AsyncImage(
                model = station.favicon,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onSuccess = { loaded = true },
                modifier = Modifier.fillMaxSize().background(if (loaded) Color.White else Color.Transparent).padding(24.dp)
            )
        }
    }
}

@Composable
private fun Pill(icon: Int?, iconTint: Color, text: String, onClick: () -> Unit) {
    val (palette, typography) = LocalAppearance.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(palette.background1)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp)
    ) {
        if (icon != null) Image(painterResource(icon), null, colorFilter = ColorFilter.tint(iconTint), modifier = Modifier.size(16.dp))
        BasicText(text, maxLines = 1, style = typography.xxs.copy(color = palette.text))
    }
}

/** The song the station announces, found in the app's own catalog so it can be liked or downloaded. */
@Composable
private fun RadioSongCard(raw: String) {
    val context = LocalContext.current
    val (palette, typography) = LocalAppearance.current
    val announced = remember(raw) { parseRadioTitle(raw) }
    var match by remember(raw) { mutableStateOf<MediaItem?>(null) }
    var searching by remember(raw) { mutableStateOf(true) }
    LaunchedEffect(raw) {
        searching = true
        // Stations often send the title a moment before the song starts; wait so quick changes do not search twice.
        delay(800)
        match = announced?.let { runCatching { findRadioSong(it) }.getOrNull() }
        searching = false
    }
    val likedAt by remember(match?.mediaId) { match?.mediaId?.let { Database.likedAt(it) } ?: flowOf(null) }.collectAsState(initial = null)
    val notFound = stringResource(R.string.radio_song_not_found)
    val stillSearching = stringResource(R.string.radio_song_searching)
    fun withMatch(action: (MediaItem) -> Unit) {
        when {
            match != null -> action(match!!)
            searching -> context.toast(stillSearching)
            else -> context.toast(notFound)
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(palette.background1).border(1.dp, palette.accent, RoundedCornerShape(18.dp))
            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(palette.background2), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.musical_notes), null, colorFilter = ColorFilter.tint(palette.textSecondary), modifier = Modifier.size(20.dp))
            match?.mediaMetadata?.artworkUri?.let {
                AsyncImage(model = it.thumbnail(144), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Column(Modifier.weight(1f)) {
            BasicText(stringResource(R.string.radio_playing_now), style = typography.xxs.copy(color = palette.textSecondary))
            BasicText(announced?.title ?: raw, maxLines = 2, overflow = TextOverflow.Ellipsis, style = typography.xs.medium.copy(color = palette.text))
            announced?.artist?.let {
                BasicText(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = typography.xxs.copy(color = palette.textSecondary))
            }
        }
        val liked = likedAt != null
        RoundIcon(
            if (liked) R.drawable.heart else R.drawable.heart_outline,
            stringResource(if (liked) R.string.radio_song_unlike else R.string.radio_song_like),
            palette.accent, if (liked) palette.red else palette.onAccent, 44.dp
        ) {
            withMatch { media ->
                query {
                    Database.internal.runInTransaction {
                        Database.insert(media)
                        Database.like(media.mediaId, if (liked) null else System.currentTimeMillis())
                    }
                }
                if (!liked) context.toast(context.getString(R.string.radio_song_liked))
            }
        }
        RoundIcon(R.drawable.download, stringResource(R.string.radio_song_download), palette.background2, palette.text, 44.dp) {
            withMatch { media ->
                runCatching {
                    PrecacheService.scheduleCache(context.applicationContext, media)
                    context.toast(context.getString(R.string.pre_cache_requested))
                }.onFailure { context.toast(context.getString(R.string.error_pre_cache)) }
            }
        }
    }
}
