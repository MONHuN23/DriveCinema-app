package com.drivecinema.app.ui.tv.lists

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.lists.UserLists
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.TmdbImages
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.mobile.home.AccountUiState
import com.drivecinema.app.ui.tv.TvInitialFocus
import com.drivecinema.app.ui.tv.home.TvSideMargin
import com.drivecinema.app.ui.tv.home.TvTab
import com.drivecinema.app.ui.tv.home.TvTopBar
import com.drivecinema.app.ui.tv.rememberTvReturnFocus
import com.drivecinema.app.ui.tv.search.CLEAR
import com.drivecinema.app.ui.tv.search.DELETE
import com.drivecinema.app.ui.tv.search.LetterBoard
import com.drivecinema.app.ui.tv.search.SPACE
import com.drivecinema.app.ui.tv.search.TvTypedField
import com.drivecinema.app.ui.tv.search.typedKey

/** A list's name after [key] of the letter board: each word starts with a capital. */
internal fun typedName(name: String, key: String): String = when (key) {
    CLEAR -> ""
    DELETE -> name.dropLast(1)
    SPACE -> if (name.isBlank() || name.endsWith(' ')) name else "$name "
    else -> name + if (name.isEmpty() || name.endsWith(' ')) key.uppercase() else key.lowercase()
}.take(UserLists.MAX_NAME_LENGTH)

/** Names a list with search's letter board: a new one, which gets [card] at once, or [currentName]'s new name. */
@Composable
fun TvListNameScreen(
    card: TitleCard?,
    currentName: String?,
    onSave: (name: String) -> Unit,
    onCancel: () -> Unit,
    onTab: (TvTab) -> Unit,
    modifier: Modifier = Modifier,
    account: AccountUiState = AccountUiState(),
    onAccountClick: (() -> Unit)? = null
) {
    var name by rememberSaveable { mutableStateOf(currentName.orEmpty()) }
    val returnFocus = rememberTvReturnFocus()
    val tabFocus = remember { FocusRequester() }
    val keysFocus = remember { FocusRequester() }
    val saveFocus = remember { FocusRequester() }
    TvInitialFocus(returnFocus) { runCatching { keysFocus.requestFocus() } }

    Box(
        modifier.fillMaxSize().background(DcColors.Canvas)
            .onKeyEvent { event -> typedKey(event)?.let { name = typedName(name, it); true } ?: false }
    ) {
        TvTopBar(TvTab.MY_LISTS, account, returnFocus, tabFocus, onTab, onAccountClick, Modifier.focusProperties { down = keysFocus })
        Column(Modifier.padding(start = TvSideMargin, top = 90.dp).width(294.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TvTypedField(name, "List name")
            LetterBoard(
                { name = typedName(name, it) },
                Modifier
                    .focusProperties {
                        onExit = {
                            when (requestedFocusDirection) {
                                FocusDirection.Up -> tabFocus.requestFocus()
                                // Without a name the button can't have the focus.
                                FocusDirection.Right -> if (name.isBlank()) cancelFocusChange() else saveFocus.requestFocus()
                                FocusDirection.Down, FocusDirection.Left -> cancelFocusChange()
                            }
                        }
                    }
                    .focusGroup()
                    .focusRequester(keysFocus)
                    .focusRestorer()
                    .focusGroup()
            )
        }
        Column(Modifier.padding(start = 420.dp, top = 90.dp, end = TvSideMargin)) {
            Text(if (currentName == null) "New list" else "Rename list", style = DcTheme.type.headline.copy(fontSize = 28.sp, lineHeight = 36.sp), color = DcColors.Text1)
            if (card != null) {
                Text(
                    "This ${if (card.isSeries) "series" else "film"} will be added to it right away.", style = DcTheme.type.body, color = DcColors.Text2,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        TmdbImages.poster(card.posterPath), contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(100.dp, 150.dp).clip(RoundedCornerShape(12.dp)).background(DcColors.Surface2)
                    )
                    Column {
                        Text(card.title, style = DcTheme.type.title, color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(card.facts, style = DcTheme.type.body, color = DcColors.Text2, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            Row(
                Modifier
                    .padding(top = 26.dp)
                    .focusProperties {
                        onExit = {
                            when (requestedFocusDirection) {
                                FocusDirection.Left -> keysFocus.requestFocus()
                                FocusDirection.Up -> tabFocus.requestFocus()
                                FocusDirection.Down, FocusDirection.Right -> cancelFocusChange()
                            }
                        }
                    }
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                DcButton(
                    if (currentName == null) "Create list" else "Save", onClick = { onSave(name) }, enabled = name.isNotBlank(), icon = AppIcons.Check,
                    modifier = Modifier.focusRequester(saveFocus).testTag("tv_list_save")
                )
                DcButton("Cancel", onClick = onCancel, kind = DcButtonKind.Secondary, modifier = Modifier.testTag("tv_list_cancel"))
            }
        }
    }
}
