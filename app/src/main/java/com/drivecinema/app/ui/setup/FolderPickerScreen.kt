package com.drivecinema.app.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.model.DriveFolder
import com.drivecinema.app.core.model.FolderPickerSections
import com.drivecinema.app.core.network.FolderValidationResult
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcBanner
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcConfirmDialog
import com.drivecinema.app.ui.design.DcFocusRoom
import com.drivecinema.app.ui.design.DcFocusRoomScrolling
import com.drivecinema.app.ui.design.DcGroupDivider
import com.drivecinema.app.ui.design.DcPill
import com.drivecinema.app.ui.design.DcStatusChip
import com.drivecinema.app.ui.design.DcStatusKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.naming.FolderYellow
import com.drivecinema.app.ui.naming.NamingCard
import com.drivecinema.app.ui.naming.NamingRow
import com.drivecinema.app.ui.settings.SIGN_OUT_QUESTION
import com.drivecinema.app.ui.tv.TvInitialFocus
import com.drivecinema.app.ui.tv.rememberTvReturnFocus
import kotlinx.coroutines.delay

/**
 * "Choose your library" (FEAT-012). A folder is picked first and shows what is inside; the phone then has a button to
 * use it, on the TV the focused folder is the picked one and OK uses it.
 */
@Composable
fun FolderPickerScreen(
    folders: List<DriveFolder>,
    isLoading: Boolean,
    isValidating: Boolean,
    errorMessage: String? = null,
    onFolderSelected: (DriveFolder) -> Unit,
    onRefreshClick: () -> Unit,
    onSignOutClick: () -> Unit,
    modifier: Modifier = Modifier,
    currentFolderId: String? = null,
    busyMessage: String? = null,
    /** Only while switching: at first setup there is nothing to go back to. */
    onCancelClick: (() -> Unit)? = null,
    onOpenGuideClick: (() -> Unit)? = null,
    lookInside: suspend (DriveFolder) -> FolderValidationResult? = { null }
) {
    val sections = remember(folders) { FolderPickerSections.from(folders) }
    var pickedId by rememberSaveable(folders) { mutableStateOf(sections.suggested(currentFolderId)?.id) }
    val picked = remember(sections, pickedId) { (sections.mine + sections.shared).firstOrNull { it.id == pickedId } }
    // By folder id; a null value is a folder Drive couldn't show, asked again when it is picked again.
    val inside = remember(folders) { mutableStateMapOf<String, FolderValidationResult?>() }
    LaunchedEffect(picked, inside) {
        if (picked == null || inside[picked.id] != null) return@LaunchedEffect
        delay(LOOK_DELAY_MS)
        inside[picked.id] = lookInside(picked)
    }
    var askSignOut by rememberSaveable { mutableStateOf(false) }
    val busy = when {
        isValidating -> busyMessage ?: "Checking the folder…"
        isLoading -> "Loading your Drive folders…"
        else -> null
    }
    val state = FolderPickerState(sections, picked, inside, busy, isLoading, errorMessage, currentFolderId)
    val actions = FolderPickerActions(
        pick = { if (!isValidating) pickedId = it.id },
        use = { if (!isValidating) onFolderSelected(it) },
        refresh = onRefreshClick,
        signOut = { askSignOut = true },
        cancel = onCancelClick,
        openGuide = onOpenGuideClick
    )
    if (DcTheme.formFactor.isTv) TvFolderPicker(state, actions, modifier) else PhoneFolderPicker(state, actions, modifier)

    if (askSignOut) {
        DcConfirmDialog(
            title = "Sign out?",
            text = SIGN_OUT_QUESTION,
            confirmLabel = FolderPickerTexts.SIGN_OUT,
            onConfirm = {
                askSignOut = false
                onSignOutClick()
            },
            onDismiss = { askSignOut = false }
        )
    }
}

/** The remote runs past folders on its way; only the one it stays on is asked about. */
private const val LOOK_DELAY_MS = 250L

internal class FolderPickerState(
    val sections: FolderPickerSections,
    val picked: DriveFolder?,
    val inside: Map<String, FolderValidationResult?>,
    /** What the app is doing; the folders can't be used meanwhile. */
    val busy: String?,
    /** The folders themselves are still being listed. */
    val isLoading: Boolean,
    val errorMessage: String?,
    val currentFolderId: String?
) {
    /** The line under a folder's name. */
    fun supporting(folder: DriveFolder): String? = listOfNotNull(
        FolderPickerTexts.CURRENT.takeIf { folder.id == currentFolderId },
        if (folder.ownedByMe) null else FolderPickerTexts.sharedBy(folder.ownerName),
        FolderPickerTexts.line(inside[folder.id]).takeIf { folder.id in inside }
    ).joinToString(" · ").ifEmpty { null }
}

internal class FolderPickerActions(
    val pick: (DriveFolder) -> Unit,
    val use: (DriveFolder) -> Unit,
    val refresh: () -> Unit,
    val signOut: () -> Unit,
    val cancel: (() -> Unit)?,
    val openGuide: (() -> Unit)?
)

/** "Films folder found", with a green dot. */
@Composable
internal fun FolderFinding(text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(8.dp).background(DcColors.SuccessDot, CircleShape))
        Text(text, style = if (DcTheme.formFactor.isTv) DcTheme.type.body else DcTheme.type.caption, color = DcColors.Success)
    }
}

internal const val NO_FOLDERS_HELP = "Create a folder named 'Streaming' in your Google Drive with 'Films' and 'Series' folders inside, or ask " +
    "the owner of a library to share their folder with this account. Then press Refresh."

/** The TV: the folders on the left, what is inside the focused one on the right. */
@Composable
private fun TvFolderPicker(state: FolderPickerState, actions: FolderPickerActions, modifier: Modifier = Modifier) {
    val returnFocus = rememberTvReturnFocus()
    val firstFocus = remember { FocusRequester() }
    val refreshFocus = remember { FocusRequester() }
    val folders = state.sections
    val firstId = (folders.mine + folders.shared).firstOrNull()?.id
    TvInitialFocus(returnFocus, ready = !state.isLoading) {
        runCatching { (if (firstId != null) firstFocus else refreshFocus).requestFocus() }
    }
    Column(modifier.fillMaxSize().background(DcColors.Canvas).padding(start = 48.dp - DcFocusRoom, end = 48.dp - DcFocusRoom, top = 26.dp)) {
        Row(Modifier.padding(horizontal = DcFocusRoom), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(FolderPickerTexts.TITLE, style = DcTheme.type.headline, color = DcColors.Text1, modifier = Modifier.semantics { heading() })
                Text(FolderPickerTexts.INTRO, style = DcTheme.type.body, color = DcColors.Text2)
            }
            DcPill(FolderPickerTexts.REFRESH, onClick = actions.refresh, icon = AppIcons.Refresh, height = 40.dp, modifier = Modifier.focusRequester(refreshFocus))
            actions.openGuide?.let { open ->
                DcPill(FolderPickerTexts.SETUP_GUIDE, onClick = { returnFocus.opened(GUIDE_KEY); open() }, height = 40.dp, modifier = returnFocus.modifierFor(GUIDE_KEY))
            }
            DcPill(FolderPickerTexts.SIGN_OUT, onClick = actions.signOut, bare = true, height = 40.dp)
        }
        state.errorMessage?.takeIf { it.isNotEmpty() }?.let {
            DcBanner(it, Modifier.padding(start = DcFocusRoom, end = DcFocusRoom, top = 14.dp), kind = DcBannerKind.Error)
        }
        when {
            state.isLoading -> TvMessage { FolderPickerBusy(state.busy.orEmpty()) }
            folders.isEmpty -> TvMessage {
                Text("No folders found", style = DcTheme.type.title, color = DcColors.Text1)
                Text(NO_FOLDERS_HELP, style = DcTheme.type.body, color = DcColors.Text2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp).widthIn(max = 520.dp))
            }
            else -> Row(Modifier.fillMaxSize().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(32.dp - DcFocusRoom)) {
                DcFocusRoomScrolling {
                    LazyColumn(
                        contentPadding = PaddingValues(start = DcFocusRoom, end = DcFocusRoom, top = DcFocusRoom, bottom = 30.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight().testTag("folder_picker_list")
                    ) {
                        tvSection(title = null, folders.mine, state, actions, firstId, firstFocus)
                        tvSection(FolderPickerTexts.SHARED_WITH_YOU, folders.shared, state, actions, firstId, firstFocus)
                    }
                }
                TvInside(state, Modifier.padding(top = DcFocusRoom, end = DcFocusRoom).width(300.dp))
            }
        }
    }
}

private const val GUIDE_KEY = "guide"

@Composable
private fun ColumnScope.TvMessage(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally, content = content)
}

private fun LazyListScope.tvSection(
    title: String?,
    folders: List<DriveFolder>,
    state: FolderPickerState,
    actions: FolderPickerActions,
    firstId: String?,
    firstFocus: FocusRequester
) {
    if (folders.isEmpty()) return
    if (title != null) {
        item(key = "title_$title") {
            Text(title, style = DcTheme.type.body.copy(fontWeight = FontWeight.SemiBold), color = DcColors.Text2, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp).semantics { heading() })
        }
    }
    itemsIndexed(folders, key = { _, folder -> folder.id }) { index, folder ->
        Box(Modifier.background(DcColors.Surface1, groupShape(index, folders.lastIndex))) {
            NamingRow(
                onClick = { actions.use(folder) },
                minHeight = if (state.supporting(folder) != null) 64.dp else 56.dp,
                modifier = Modifier
                    .then(if (folder.id == firstId) Modifier.focusRequester(firstFocus) else Modifier)
                    .onFocusChanged { if (it.isFocused) actions.pick(folder) },
                leading = { Icon(AppIcons.Folder, contentDescription = null, tint = DcColors.Text2, modifier = Modifier.size(24.dp)) },
                trailing = if (FolderPickerSections.isRecommended(folder)) ({ DcStatusChip(FolderPickerTexts.RECOMMENDED, kind = DcStatusKind.Success) }) else null
            ) {
                Text(folder.name, style = DcTheme.type.rowTitle, color = DcColors.Text1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                state.supporting(folder)?.let { Text(it, style = DcTheme.type.caption, color = DcColors.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** The corners of row [index] in a group whose rows are lazy items of their own. */
internal fun groupShape(index: Int, last: Int): RoundedCornerShape {
    val top = if (index == 0) DcTokens.Radius.CARD.dp else 0.dp
    val bottom = if (index == last) DcTokens.Radius.CARD.dp else 0.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
private fun TvInside(state: FolderPickerState, modifier: Modifier) {
    val folder = state.picked
    NamingCard(modifier = modifier.testTag("folder_picker_inside")) {
        if (folder == null) {
            Text(FolderPickerTexts.PICK_ONE, style = DcTheme.type.body, color = DcColors.Text2)
            return@NamingCard
        }
        val inside = state.inside[folder.id]
        val found = FolderPickerTexts.folders(inside)
        Text(FolderPickerTexts.INSIDE, style = DcTheme.type.caption.copy(fontWeight = FontWeight.Medium), color = DcColors.Text2)
        Text(folder.name, style = DcTheme.type.title.copy(fontSize = 24.sp, lineHeight = 32.sp), color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 10.dp))
        found.forEach {
            Row(Modifier.heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(AppIcons.Folder, contentDescription = null, tint = FolderYellow, modifier = Modifier.size(23.dp))
                Text(it, style = DcTheme.type.rowTitle, color = DcColors.Text1)
            }
        }
        if (found.isNotEmpty()) Box(Modifier.padding(vertical = 14.dp)) { DcGroupDivider(startInset = 0.dp) }
        val findings = FolderPickerTexts.findings(inside)
        when {
            folder.id !in state.inside -> Text(FolderPickerTexts.LOOKING, style = DcTheme.type.body, color = DcColors.Text2)
            findings.isEmpty() -> Text(FolderPickerTexts.line(inside), style = DcTheme.type.body, color = DcColors.Text2)
            else -> findings.forEach { FolderFinding(it, Modifier.padding(bottom = 6.dp)) }
        }
        Box(Modifier.padding(top = 14.dp)) {
            if (state.busy != null) FolderPickerBusy(state.busy)
            else if (inside !is FolderValidationResult.Invalid) Text(FolderPickerTexts.TV_USE, style = DcTheme.type.body, color = DcColors.Text2)
        }
    }
}

@Composable
internal fun FolderPickerBusy(message: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(color = DcColors.Text1, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        Text(message, style = DcTheme.type.body, color = DcColors.Text2)
    }
}
