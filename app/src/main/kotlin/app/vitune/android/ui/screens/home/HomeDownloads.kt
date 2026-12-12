package app.vitune.android.ui.screens.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.vitune.core.ui.LocalAppearance
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.vitune.android.Database
import app.vitune.android.R
import app.vitune.android.utils.DeviceDownloads
import app.vitune.core.data.enums.SongSortBy
import app.vitune.core.data.enums.SortOrder
import app.vitune.core.ui.utils.enumSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

/**
 * Songs saved as real files in the phone's Music folder ("Baixar para o celular").
 * Songs only kept in the player's cache live in the Offline tab instead.
 */
@Composable
internal fun HomeDownloads(onSearchClick: () -> Unit) {
    val (palette) = LocalAppearance.current
    val context = LocalContext.current.applicationContext
    var sortBy by rememberSaveable(stateSaver = enumSaver()) { mutableStateOf(SongSortBy.DateAdded) }
    var sortOrder by rememberSaveable(stateSaver = enumSaver()) { mutableStateOf(SortOrder.Descending) }
    val running by DeviceDownloads.pending.collectAsState()

    // A file deleted in the file manager disappears from the list.
    LaunchedEffect(Unit) { DeviceDownloads.prune(context) }

    val provider = remember(sortBy, sortOrder) {
        {
            combine(
                Database.songs(sortBy, sortOrder),
                DeviceDownloads.saved,
                DeviceDownloads.pending
            ) { songs, saved, pending ->
                songs.filter { it.id in saved || it.id in pending }
            }.flowOn(Dispatchers.IO)
        }
    }
    HomeSongs(
        onSearchClick = onSearchClick,
        songProvider = provider,
        sortBy = sortBy,
        setSortBy = { sortBy = it },
        sortOrder = sortOrder,
        setSortOrder = { sortOrder = it },
        title = stringResource(R.string.navigation_downloads),
        persistKey = "home/device-downloads",
        showHeaderTitle = false,
        headerDescription = stringResource(R.string.device_downloads_header),
        headerDetail = stringResource(R.string.device_downloads_header_detail),
        showDuration = false,
        songTrailingContent = { song ->
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                if (song.id in running) androidx.compose.material3.CircularProgressIndicator(
                    color = palette.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                ) else Box(
                    Modifier.size(24.dp).background(palette.accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painterResource(R.drawable.navigation_check),
                        stringResource(R.string.device_downloads_on_phone),
                        colorFilter = ColorFilter.tint(palette.onAccent),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    )
}
