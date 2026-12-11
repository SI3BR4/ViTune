package app.vitune.android.ui.screens.search

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vitune.android.Database
import app.vitune.android.LocalPlayerAwareWindowInsets
import app.vitune.android.R
import app.vitune.android.models.SearchQuery
import app.vitune.android.preferences.DataPreferences
import app.vitune.android.query
import app.vitune.android.ui.components.themed.FloatingActionsContainerWithScrollToTop
import app.vitune.android.utils.semiBold
import app.vitune.compose.persist.persist
import app.vitune.compose.persist.persistList
import app.vitune.core.ui.LocalAppearance
import app.vitune.providers.innertube.Innertube
import app.vitune.providers.innertube.models.bodies.SearchSuggestionsBody
import app.vitune.providers.innertube.requests.searchSuggestions
import io.ktor.http.Url
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.time.Duration.Companion.milliseconds

/** Styles to explore when nothing is typed yet: tapping one searches for it. */
private val genres = listOf(
    R.string.search_genre_sertanejo to listOf(Color(0xFFC2410C), Color(0xFFF59E0B)),
    R.string.search_genre_pop to listOf(Color(0xFFBE185D), Color(0xFF8B5CF6)),
    R.string.search_genre_funk to listOf(Color(0xFF15803D), Color(0xFF84CC16)),
    R.string.search_genre_rock to listOf(Color(0xFF991B1B), Color(0xFF1F2937)),
    R.string.search_genre_gospel to listOf(Color(0xFF1D4ED8), Color(0xFF06B6D4)),
    R.string.search_genre_chill to listOf(Color(0xFF0F766E), Color(0xFF4F46E5))
)

@Composable
fun OnlineSearch(
    textFieldValue: TextFieldValue,
    onTextFieldValueChange: (TextFieldValue) -> Unit,
    onSearch: (String) -> Unit,
    onViewPlaylist: (String) -> Unit,
    modifier: Modifier = Modifier
) = Box(modifier = modifier) {
    val (palette, typography) = LocalAppearance.current

    var history by persistList<SearchQuery>("search/online/history")
    var suggestionsResult by persist<Result<List<String>?>?>("search/online/suggestionsResult")
    val typed = textFieldValue.text.trim()

    LaunchedEffect(textFieldValue.text) {
        if (DataPreferences.pauseSearchHistory) return@LaunchedEffect

        Database.queries("%${textFieldValue.text}%")
            .distinctUntilChanged { old, new -> old.size == new.size && old.map { it.id } == new.map { it.id } }
            .collect { history = it.toImmutableList() }
    }

    LaunchedEffect(textFieldValue.text) {
        if (textFieldValue.text.isBlank()) {
            suggestionsResult = null
            return@LaunchedEffect
        }

        delay(400.milliseconds)
        suggestionsResult = Innertube.searchSuggestions(
            body = SearchSuggestionsBody(input = textFieldValue.text)
        )
    }

    val playlistId = remember(textFieldValue.text) {
        runCatching {
            Url(textFieldValue.text).takeIf {
                it.host.endsWith("youtube.com", ignoreCase = true) &&
                    it.segments.lastOrNull()?.equals("playlist", ignoreCase = true) == true
            }?.parameters?.get("list")
        }.getOrNull()
    }

    fun fill(text: String) = onTextFieldValueChange(TextFieldValue(text = text, selection = TextRange(text.length)))

    val lazyListState = rememberLazyListState()

    LazyColumn(
        state = lazyListState,
        contentPadding = LocalPlayerAwareWindowInsets.current
            .only(WindowInsetsSides.Bottom)
            .asPaddingValues(),
        modifier = Modifier.fillMaxSize()
    ) {
        if (playlistId != null) item(key = "playlist") {
            val isAlbum = playlistId.startsWith("OLAK5uy_")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.accent)
                    .clickable(role = Role.Button) { onViewPlaylist(textFieldValue.text) }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Image(painterResource(R.drawable.playlist), null, colorFilter = ColorFilter.tint(palette.onAccent), modifier = Modifier.size(20.dp))
                BasicText(
                    stringResource(if (isAlbum) R.string.view_album else R.string.view_playlist),
                    style = typography.xs.semiBold.copy(color = palette.onAccent)
                )
            }
        }

        if (typed.isEmpty()) {
            if (history.isNotEmpty()) {
                item(key = "recent-title") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp)
                    ) {
                        SectionTitle(stringResource(R.string.search_recent), Modifier.weight(1f))
                        BasicText(
                            text = stringResource(R.string.search_clear_all),
                            style = typography.xs.copy(color = palette.accent),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(role = Role.Button) { query { Database.clearQueries() } }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
                item(key = "recent-chips") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    ) {
                        history.take(12).forEach { searchQuery -> RecentChip(searchQuery, onSearch) }
                    }
                }
            }

            item(key = "genres-title") {
                SectionTitle(stringResource(R.string.search_explore_genres), Modifier.padding(start = 20.dp, top = 24.dp, bottom = 10.dp))
            }
            item(key = "genres") {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        genres.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEach { (name, colors) ->
                                    val label = stringResource(name)
                                    Box(
                                        contentAlignment = Alignment.BottomStart,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 64.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(Brush.linearGradient(colors))
                                            .clickable(role = Role.Button) { onSearch(label) }
                                            .padding(12.dp)
                                    ) {
                                        BasicText(label, maxLines = 1, style = typography.xs.semiBold.copy(color = Color.White))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val matches = history.filter { it.query.trim() != typed }.take(3)
            items(items = matches, key = { "h" + it.id }) { searchQuery ->
                SuggestionRow(
                    text = searchQuery.query,
                    typed = typed,
                    icon = R.drawable.time,
                    onClick = { onSearch(searchQuery.query) },
                    onFill = { fill(searchQuery.query) }
                )
            }

            suggestionsResult?.getOrNull()?.let { suggestions ->
                if (suggestions.isNotEmpty()) item(key = "suggestions-title") {
                    SectionTitle(stringResource(R.string.search_suggestions), Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp))
                }
                items(items = suggestions, key = { "s$it" }) { suggestion ->
                    SuggestionRow(
                        text = suggestion,
                        typed = typed,
                        icon = R.drawable.search,
                        onClick = { onSearch(suggestion) },
                        onFill = { fill(suggestion) }
                    )
                }
            } ?: suggestionsResult?.exceptionOrNull()?.let {
                item(key = "error") {
                    BasicText(
                        text = stringResource(R.string.error_message),
                        style = typography.xs.copy(color = palette.textSecondary),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
                    )
                }
            }
        }
    }

    FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    val (palette, typography) = LocalAppearance.current
    BasicText(
        text = text.uppercase(),
        style = typography.xxs.copy(color = palette.textSecondary, letterSpacing = 1.sp),
        modifier = modifier
    )
}

@Composable
private fun RecentChip(searchQuery: SearchQuery, onSearch: (String) -> Unit) {
    val (palette, typography) = LocalAppearance.current
    val remove = stringResource(R.string.search_remove_recent, searchQuery.query)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(palette.background1)
            .clickable(role = Role.Button) { onSearch(searchQuery.query) }
            .padding(start = 12.dp)
    ) {
        Image(painterResource(R.drawable.time), null, colorFilter = ColorFilter.tint(palette.textSecondary), modifier = Modifier.size(15.dp))
        BasicText(
            text = searchQuery.query,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = typography.xs.copy(color = palette.text),
            modifier = Modifier.padding(start = 8.dp).widthIn(max = 220.dp)
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = remove) { query { Database.delete(searchQuery) } }
                .semantics { contentDescription = remove }
        ) {
            Image(painterResource(R.drawable.close), null, colorFilter = ColorFilter.tint(palette.textSecondary), modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun SuggestionRow(text: String, typed: String, icon: Int, onClick: () -> Unit, onFill: () -> Unit) {
    val (palette, typography) = LocalAppearance.current
    val fill = stringResource(R.string.search_use_suggestion, text)
    // The part already typed stays bold, the rest of the suggestion lighter.
    val label = remember(text, typed) {
        buildAnnotatedString {
            if (text.startsWith(typed, ignoreCase = true) && typed.isNotEmpty()) {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text.take(typed.length)) }
                append(text.drop(typed.length))
            } else append(text)
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 8.dp)
    ) {
        Image(painterResource(icon), null, colorFilter = ColorFilter.tint(palette.textSecondary), modifier = Modifier.size(18.dp))
        BasicText(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = typography.s.copy(color = palette.text),
            modifier = Modifier.weight(1f)
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = fill, onClick = onFill)
                .semantics { contentDescription = fill }
        ) {
            Image(
                painterResource(R.drawable.arrow_forward), null,
                colorFilter = ColorFilter.tint(palette.textSecondary),
                modifier = Modifier.rotate(225f).size(20.dp)
            )
        }
    }
}
