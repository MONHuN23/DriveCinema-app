package com.drivecinema.app.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import com.drivecinema.app.ui.design.DcChevron
import com.drivecinema.app.ui.design.DcGroupDivider
import com.drivecinema.app.ui.design.DcIconButton
import com.drivecinema.app.ui.design.DcPill
import com.drivecinema.app.ui.design.DcTextField
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.naming.FolderYellow

/**
 * The phone's library picker (FEAT-012): the recommended folder on a card of its own, the others in groups, and
 * "Use …" at the bottom for the picked one. Refresh is in the top bar, the setup guide and Sign out in its menu.
 */
@Composable
internal fun PhoneFolderPicker(state: FolderPickerState, actions: FolderPickerActions, modifier: Modifier = Modifier) {
    val form = DcTheme.formFactor
    var query by rememberSaveable { mutableStateOf("") }
    val sections = state.sections
    val shown = remember(sections, query) { sections.filter(query) }
    val recommended = remember(shown) { (shown.mine + shown.shared).filter(FolderPickerSections::isRecommended) }
    val listState = rememberLazyListState()
    // The message is at the top of the list, the button that caused it at the bottom of the screen.
    LaunchedEffect(state.errorMessage) { if (!state.errorMessage.isNullOrEmpty()) listState.scrollToItem(0) }

    Column(modifier = modifier.fillMaxSize().background(DcColors.Canvas)) {
        PickerTopBar(actions)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().testTag("folder_picker_list"),
                contentPadding = PaddingValues(start = form.sideMargin, end = form.sideMargin, top = 4.dp, bottom = 28.dp)
            ) {
                item(key = "intro") { Text(FolderPickerTexts.INTRO, style = DcTheme.type.body.copy(fontSize = 15.sp, lineHeight = 22.sp), color = DcColors.Text2) }
                if (!state.errorMessage.isNullOrEmpty()) {
                    item(key = "error") { DcBanner(state.errorMessage, kind = DcBannerKind.Error, modifier = Modifier.padding(top = 16.dp)) }
                }
                when {
                    state.isLoading || (sections.isEmpty && state.busy != null) -> item(key = "busy") {
                        Box(Modifier.fillMaxWidth().padding(top = 96.dp), contentAlignment = Alignment.Center) { FolderPickerBusy(state.busy.orEmpty()) }
                    }
                    sections.isEmpty -> item(key = "empty") { EmptyState(actions) }
                    else -> {
                        item(key = "search") {
                            DcTextField(
                                value = query,
                                onValueChange = { query = it },
                                label = FolderPickerTexts.SEARCH,
                                icon = AppIcons.Search,
                                imeAction = ImeAction.Search,
                                modifier = Modifier.padding(top = 14.dp)
                            )
                        }
                        if (shown.isEmpty) {
                            item(key = "no_match") {
                                Text(FolderPickerTexts.noMatch(query), style = DcTheme.type.body, color = DcColors.Text3, modifier = Modifier.padding(top = 24.dp))
                            }
                        }
                        if (recommended.isNotEmpty()) {
                            item(key = "title_recommended") { GroupHeading(FolderPickerTexts.RECOMMENDED) }
                            items(recommended, key = { "recommended_${it.id}" }) { RecommendedCard(it, state) { actions.pick(it) } }
                        }
                        group(FolderPickerTexts.YOUR_DRIVE, shown.mine - recommended.toSet(), state, actions)
                        group(FolderPickerTexts.SHARED_WITH_YOU, shown.shared - recommended.toSet(), state, actions)
                    }
                }
            }
        }
        if (!sections.isEmpty && !state.isLoading) UseBar(state, actions)
    }
}

@Composable
private fun GroupHeading(text: String) {
    Text(
        text,
        style = DcTheme.type.title.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
        color = DcColors.Text1,
        modifier = Modifier.padding(top = 24.dp, bottom = 10.dp).semantics { heading() }
    )
}

private val cardShape = RoundedCornerShape(DcTokens.Radius.CARD.dp)

/** The picked folder: raised, with a white edge. */
private fun Modifier.picked(): Modifier = background(DcColors.Surface2, cardShape).border(2.dp, DcColors.Focus, cardShape)

@Composable
private fun PickedMark() {
    Icon(AppIcons.CheckCircle, contentDescription = null, tint = DcColors.Text1, modifier = Modifier.size(24.dp))
}

@Composable
private fun RecommendedCard(folder: DriveFolder, state: FolderPickerState, onPick: () -> Unit) {
    val isPicked = folder.id == state.picked?.id
    val findings = FolderPickerTexts.folders(state.inside[folder.id])
    Row(
        Modifier
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .then(if (isPicked) Modifier.picked() else Modifier.background(DcColors.Surface1, cardShape))
            .clip(cardShape)
            .selectable(selected = isPicked, role = Role.RadioButton, onClick = onPick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(AppIcons.Folder, contentDescription = null, tint = FolderYellow, modifier = Modifier.size(36.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(folder.name, style = DcTheme.type.title.copy(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold), color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (findings.isEmpty() || folder.id == state.currentFolderId || !folder.ownedByMe) {
                state.supporting(folder)?.let { Text(it, style = DcTheme.type.caption, color = DcColors.Text2) }
            }
            if (findings.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { findings.forEach { FolderFinding(it) } }
        }
        if (isPicked) PickedMark()
    }
}

/** One group of folders; each row is a lazy item of its own, so a long shared list stays cheap. */
private fun LazyListScope.group(title: String, folders: List<DriveFolder>, state: FolderPickerState, actions: FolderPickerActions) {
    if (folders.isEmpty()) return
    item(key = "title_$title") { GroupHeading(title) }
    itemsIndexed(folders, key = { _, folder -> folder.id }) { index, folder ->
        val isPicked = folder.id == state.picked?.id
        Column(Modifier.background(DcColors.Surface1, groupShape(index, folders.lastIndex))) {
            if (index > 0) DcGroupDivider(startInset = 56.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .then(if (isPicked) Modifier.picked() else Modifier)
                    .selectable(selected = isPicked, role = Role.RadioButton) { actions.pick(folder) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Icon(AppIcons.Folder, contentDescription = null, tint = DcColors.Text2, modifier = Modifier.size(24.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(folder.name, style = DcTheme.type.rowTitle, color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    state.supporting(folder)?.let { Text(it, style = DcTheme.type.caption, color = DcColors.Text2) }
                }
                if (isPicked) PickedMark() else DcChevron()
            }
        }
    }
}

/** "Use Streaming", always in reach. */
@Composable
private fun UseBar(state: FolderPickerState, actions: FolderPickerActions) {
    val folder = state.picked
    val inside = folder?.let { state.inside[it.id] }
    Column(
        Modifier.fillMaxWidth().background(DcColors.Surface1).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (state.busy != null) Text(state.busy, style = DcTheme.type.caption, color = DcColors.Text2, modifier = Modifier.padding(bottom = 10.dp))
        else if (inside is FolderValidationResult.Invalid) Text(FolderPickerTexts.line(inside), style = DcTheme.type.caption, color = DcColors.Text2, modifier = Modifier.padding(bottom = 10.dp))
        DcPill(
            if (folder == null) FolderPickerTexts.USE else "Use ${folder.name}",
            onClick = { folder?.let(actions.use) },
            white = true,
            height = 52.dp,
            enabled = folder != null && inside !is FolderValidationResult.Invalid,
            loading = state.busy != null,
            style = DcTheme.type.label.copy(fontSize = 16.sp),
            modifier = Modifier.widthIn(max = 728.dp).fillMaxWidth().testTag("folder_picker_use")
        )
    }
}

@Composable
private fun PickerTopBar(actions: FolderPickerActions) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (actions.cancel != null) {
            DcIconButton(AppIcons.ArrowBack, contentDescription = "Back", onClick = actions.cancel)
        } else {
            Spacer(Modifier.width(10.dp))
        }
        Text(
            FolderPickerTexts.TITLE,
            style = DcTheme.type.headline,
            color = DcColors.Text1,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        DcIconButton(AppIcons.Refresh, contentDescription = FolderPickerTexts.REFRESH, onClick = actions.refresh)
        Box {
            DcIconButton(AppIcons.MoreVert, contentDescription = "More options", onClick = { menuOpen = true })
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = DcColors.Surface2,
                shape = RoundedCornerShape(10.dp)
            ) {
                if (actions.openGuide != null) {
                    MenuItem(FolderPickerTexts.SETUP_GUIDE, AppIcons.HelpOutline) {
                        menuOpen = false
                        actions.openGuide.invoke()
                    }
                    HorizontalDivider(color = DcColors.Divider, modifier = Modifier.padding(vertical = 4.dp))
                }
                MenuItem(FolderPickerTexts.SIGN_OUT, AppIcons.Logout, destructive = true) {
                    menuOpen = false
                    actions.signOut()
                }
            }
        }
    }
}

@Composable
private fun MenuItem(text: String, icon: ImageVector, destructive: Boolean = false, onClick: () -> Unit) {
    val color = if (destructive) DcColors.Danger else DcColors.Text1
    DropdownMenuItem(
        text = { Text(text, style = DcTheme.type.label) },
        onClick = onClick,
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
        colors = MenuDefaults.itemColors(
            textColor = color,
            leadingIconColor = if (destructive) DcColors.Danger else DcColors.Text2
        ),
        modifier = Modifier.widthIn(min = 200.dp)
    )
}

@Composable
private fun EmptyState(actions: FolderPickerActions) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("No folders found", style = DcTheme.type.title, color = DcColors.Text1)
        Text(NO_FOLDERS_HELP, style = DcTheme.type.body, color = DcColors.Text2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 20.dp))
        DcPill(FolderPickerTexts.REFRESH, onClick = actions.refresh, white = true, icon = AppIcons.Refresh)
        actions.openGuide?.let { DcPill("How to set up folders", onClick = it, bare = true, modifier = Modifier.padding(top = 8.dp)) }
    }
}
