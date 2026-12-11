package app.vitune.android.ui.screens.search

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vitune.android.LocalPlayerAwareWindowInsets
import app.vitune.android.R
import app.vitune.android.ui.screens.GlobalRoutes
import app.vitune.android.ui.screens.Route
import app.vitune.compose.persist.PersistMapCleanup
import app.vitune.compose.routing.RouteHandler
import app.vitune.core.ui.LocalAppearance
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@Route
@Composable
fun SearchScreen(
    initialTextInput: String,
    onSearch: (String) -> Unit,
    onViewPlaylist: (String) -> Unit
) {
    val saveableStateHolder = rememberSaveableStateHolder()

    val [tabIndex, onTabChanged] = rememberSaveable { mutableIntStateOf(0) }

    val [textFieldValue, onTextFieldValueChanged] = rememberSaveable(
        initialTextInput,
        stateSaver = TextFieldValue.Saver
    ) {
        mutableStateOf(
            TextFieldValue(
                text = initialTextInput,
                selection = TextRange(initialTextInput.length)
            )
        )
    }

    PersistMapCleanup(prefix = "search/")

    RouteHandler {
        GlobalRoutes()

        Content {
            val (palette) = LocalAppearance.current
            val focusRequester = remember { FocusRequester() }
            val focused = child == null

            LaunchedEffect(focused) {
                if (!focused) return@LaunchedEffect
                delay(300.milliseconds)
                runCatching { focusRequester.requestFocus() }
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .background(palette.background0)
                    .windowInsetsPadding(
                        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    )
            ) {
                SearchBar(
                    value = textFieldValue,
                    onValueChange = onTextFieldValueChanged,
                    online = tabIndex == 0,
                    onBack = pop,
                    onSearch = { if (tabIndex == 0 && textFieldValue.text.isNotBlank()) onSearch(textFieldValue.text.trim()) },
                    focusRequester = focusRequester
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
                ) {
                    SearchChip(stringResource(R.string.online), R.drawable.globe, tabIndex == 0) { onTabChanged(0) }
                    SearchChip(stringResource(R.string.search_in_library), R.drawable.library, tabIndex == 1) { onTabChanged(1) }
                }

                saveableStateHolder.SaveableStateProvider(tabIndex) {
                    when (tabIndex) {
                        0 -> OnlineSearch(
                            textFieldValue = textFieldValue,
                            onTextFieldValueChange = onTextFieldValueChanged,
                            onSearch = onSearch,
                            onViewPlaylist = onViewPlaylist,
                            modifier = Modifier.weight(1f)
                        )

                        else -> LocalSongSearch(
                            textFieldValue = textFieldValue,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchBar(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    online: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    focusRequester: FocusRequester
) {
    val (palette, typography) = LocalAppearance.current
    val interaction = remember { MutableInteractionSource() }
    val fieldFocused by interaction.collectIsFocusedAsState()
    val back = stringResource(R.string.navigation_back)
    val clear = stringResource(R.string.clear)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 8.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = back, onClick = onBack)
                .semantics { contentDescription = back }
        ) {
            Image(painterResource(R.drawable.chevron_back), null, colorFilter = ColorFilter.tint(palette.text), modifier = Modifier.size(22.dp))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 50.dp)
                .clip(RoundedCornerShape(25.dp))
                .background(palette.background1)
                .border(
                    width = if (fieldFocused) 2.dp else 1.dp,
                    color = if (fieldFocused) palette.accent else palette.text.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(25.dp)
                )
                .padding(start = 16.dp, end = 6.dp)
        ) {
            Image(painterResource(R.drawable.search), null, colorFilter = ColorFilter.tint(palette.textSecondary), modifier = Modifier.size(20.dp))
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = typography.s.copy(color = palette.text),
                singleLine = true,
                maxLines = 1,
                interactionSource = interaction,
                keyboardOptions = KeyboardOptions(imeAction = if (online) ImeAction.Search else ImeAction.Done),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                cursorBrush = SolidColor(palette.accent),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.text.isEmpty()) BasicText(
                            text = stringResource(R.string.search_hint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = typography.s.copy(color = palette.textSecondary)
                        )
                        inner()
                    }
                },
                modifier = Modifier.weight(1f).padding(vertical = 12.dp).focusRequester(focusRequester)
            )
            if (value.text.isNotEmpty()) Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = clear) { onValueChange(TextFieldValue()) }
                    .semantics { contentDescription = clear }
            ) {
                Box(Modifier.size(30.dp).background(palette.background2, CircleShape), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.close), null, colorFilter = ColorFilter.tint(palette.text), modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun SearchChip(text: String, icon: Int, selected: Boolean, onClick: () -> Unit) {
    val (palette, typography) = LocalAppearance.current
    val tint = if (selected) palette.onAccent else palette.text
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) palette.accent else palette.background1)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp)
    ) {
        Image(painterResource(icon), null, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(16.dp))
        BasicText(text, maxLines = 1, style = typography.xs.copy(color = tint))
    }
}
