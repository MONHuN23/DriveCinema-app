package com.drivecinema.app.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.lists.ListMenu
import com.drivecinema.app.core.lists.UserLists
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.design.DcTextField
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.mobile.PhoneMargin

/** A title's page and the lists. */
class ListMenuActions(
    val menu: ListMenu,
    val onSet: (listId: String, onList: Boolean) -> Unit,
    /** Makes a list with the title on it. The TV names it on a page of its own and ignores [name]. */
    val onNewList: (name: String) -> Unit
)

internal val ListMenu.icon: ImageVector get() = if (isOnAny) AppIcons.Bookmark else AppIcons.BookmarkBorder

/** The phone's round button that opens [ListSheet]; filled while the title is on a list. */
@Composable
internal fun PhoneListButton(lists: ListMenuActions, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(
        modifier.size(48.dp).clip(CircleShape).background(DcColors.Surface2).clickable(role = Role.Button) { open = true }
            .semantics { contentDescription = lists.menu.label }.testTag("details_lists"),
        contentAlignment = Alignment.Center
    ) {
        Icon(lists.menu.icon, contentDescription = null, tint = DcColors.Text1, modifier = Modifier.size(24.dp))
    }
    if (open) ListSheet(lists, onClose = { open = false })
}

/** Every list with a check on those the title is on; a tap changes it and the sheet stays. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ListSheet(lists: ListMenuActions, onClose: () -> Unit) {
    var isNaming by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = DcColors.Surface1,
        contentWindowInsets = { WindowInsets.navigationBars.union(WindowInsets.ime) }
    ) {
        val rowText = DcTheme.type.rowTitle.copy(fontSize = 17.sp)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = PhoneMargin, end = PhoneMargin, bottom = 12.dp).testTag("list_sheet")) {
            Text("Add to list", style = DcTheme.type.title, color = DcColors.Text1, modifier = Modifier.padding(bottom = 6.dp).semantics { heading() })
            lists.menu.options.forEach { option ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(option.isOn, role = Role.Checkbox) { lists.onSet(option.listId, it) }
                        .testTag("list_option_${option.listId}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(option.name, style = rowText, color = DcColors.Text1, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Box(
                        Modifier.size(28.dp).then(if (option.isOn) Modifier.background(DcColors.Success, CircleShape) else Modifier.border(2.dp, DcColors.Text3, CircleShape)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (option.isOn) Icon(AppIcons.Check, contentDescription = null, tint = DcColors.Ink, modifier = Modifier.size(20.dp))
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = DcColors.Outline)
            if (isNaming) {
                ListNameField("", "Add", onSave = { isNaming = false; lists.onNewList(it) })
            } else {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button) { isNaming = true }.testTag("list_sheet_new"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(AppIcons.Add, contentDescription = null, tint = DcColors.Text1, modifier = Modifier.size(24.dp))
                    Text("New list", style = rowText, color = DcColors.Text1)
                }
            }
        }
    }
}

/** A list's name with its save button; the keyboard opens at once and its Done saves too. */
@Composable
internal fun ListNameField(currentName: String, saveLabel: String, onSave: (name: String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(currentName) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DcTextField(
            name, { name = it.take(UserLists.MAX_NAME_LENGTH) }, "List name", Modifier.weight(1f).focusRequester(focus).testTag("list_name"),
            capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done, onImeAction = { if (name.isNotBlank()) onSave(name) }
        )
        DcButton(saveLabel, onClick = { onSave(name) }, enabled = name.isNotBlank(), modifier = Modifier.testTag("list_name_save"))
    }
}
