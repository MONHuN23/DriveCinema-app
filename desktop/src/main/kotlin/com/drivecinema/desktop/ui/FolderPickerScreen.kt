package com.drivecinema.desktop.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.model.DriveFolder
import com.drivecinema.app.core.model.FolderPickerSections
import com.drivecinema.app.core.network.FolderValidationResult
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcStatusKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.setup.FolderPickerTexts
import com.drivecinema.desktop.library.LibraryState
import com.drivecinema.desktop.ui.design.DesktopBanner
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopGroupDivider
import com.drivecinema.desktop.ui.design.DesktopSearchField
import com.drivecinema.desktop.ui.design.DesktopStatusChip
import com.drivecinema.desktop.ui.design.DesktopStatusLine
import com.drivecinema.desktop.ui.design.desktopFocusRing

/**
 * "Choose your library" (FEAT-012): the Drive folders on the left, what is inside the picked one on the right with
 * "Use this folder". Back (and Esc) only when a library already exists.
 */
@Composable
fun FolderPickerScreen(
    state: LibraryState.ChoosingFolder,
    onChoose: (DriveFolder) -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    lookInside: suspend (DriveFolder) -> FolderValidationResult?
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(state.sections, query) { state.sections.filter(query) }
    var picked by remember(state.sections) { mutableStateOf(state.sections.suggested(state.currentFolderId)) }
    // By folder id; a null value is a folder Drive couldn't show, asked again when it is picked again.
    val inside = remember(state.sections) { mutableStateMapOf<String, FolderValidationResult?>() }
    LaunchedEffect(picked, inside) {
        val folder = picked
        if (folder != null && inside[folder.id] == null) inside[folder.id] = lookInside(folder)
    }
    val switching = state.switchingTo != null

    Column(Modifier.fillMaxSize().background(DesktopColors.Background), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 1040.dp).fillMaxSize().padding(start = 32.dp, end = 32.dp, top = 40.dp)) {
            if (state.canCancel) {
                DesktopButton("Back", onClick = onCancel, kind = DcButtonKind.Tertiary, icon = DesktopIcons.ArrowBack, enabled = !switching, modifier = Modifier.offset(x = (-14).dp).padding(bottom = 12.dp))
            } else {
                Wordmark(18.sp, Modifier.padding(bottom = 28.dp))
            }
            PageHeader(FolderPickerTexts.TITLE, FolderPickerTexts.INTRO) {
                DesktopButton(FolderPickerTexts.REFRESH, onClick = onRetry, kind = DcButtonKind.Secondary, icon = DesktopIcons.Refresh, enabled = !switching && !state.isLoading)
            }
            state.errorMessage?.let { DesktopBanner(it, Modifier.padding(bottom = 20.dp), kind = DcBannerKind.Error) }
            when {
                state.isLoading -> Box(Modifier.fillMaxWidth().padding(top = 56.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = DesktopColors.TextPrimary)
                }
                state.sections.isEmpty -> if (state.errorMessage == null) Text(
                    "No folders found in your Drive. Make a folder with \"Films\" and \"Series\" in it, or have a library shared with you, then press Refresh.",
                    style = DesktopType.lead, color = DesktopColors.TextSecondary, modifier = Modifier.widthIn(max = 560.dp)
                )
                else -> Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1f)) {
                        val focus = remember { FocusRequester() }
                        // Typing searches straight away; Esc still leaves the picker.
                        LaunchedEffect(Unit) { focus.requestFocus() }
                        DesktopSearchField(query, { query = it }, FolderPickerTexts.SEARCH, Modifier.fillMaxWidth().focusRequester(focus))
                        Folders(shown, query, state.currentFolderId, picked, inside, enabled = !switching) { picked = it }
                    }
                    InsideCard(picked, inside, state.switchingTo, onChoose, Modifier.width(320.dp))
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Folders(
    shown: FolderPickerSections,
    query: String,
    currentFolderId: String?,
    picked: DriveFolder?,
    inside: Map<String, FolderValidationResult?>,
    enabled: Boolean,
    onPick: (DriveFolder) -> Unit
) {
    val listState = rememberLazyListState()
    Box(Modifier.weight(1f)) {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 40.dp), modifier = Modifier.fillMaxSize()) {
            if (shown.isEmpty) {
                item(key = "no-match") {
                    Text(FolderPickerTexts.noMatch(query), style = DesktopType.lead, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 22.dp))
                }
            }
            section(FolderPickerTexts.YOUR_DRIVE, shown.mine, currentFolderId, picked, inside, enabled, onPick)
            section(FolderPickerTexts.SHARED_WITH_YOU, shown.shared, currentFolderId, picked, inside, enabled, onPick)
        }
        VerticalScrollbar(rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd).offset(x = 12.dp).fillMaxHeight())
    }
}

private fun LazyListScope.section(
    title: String,
    folders: List<DriveFolder>,
    currentFolderId: String?,
    picked: DriveFolder?,
    inside: Map<String, FolderValidationResult?>,
    enabled: Boolean,
    onPick: (DriveFolder) -> Unit
) {
    if (folders.isEmpty()) return
    item(key = "title-$title") {
        Text(title, style = DesktopType.lead.copy(fontWeight = FontWeight.SemiBold), color = DesktopColors.TextPrimary, modifier = Modifier.padding(top = 22.dp, bottom = 10.dp).semantics { heading() })
    }
    itemsIndexed(folders, key = { _, folder -> "$title-${folder.id}" }) { index, folder ->
        val top = if (index == 0) DcTokens.Radius.CARD.dp else 0.dp
        val bottom = if (index == folders.lastIndex) DcTokens.Radius.CARD.dp else 0.dp
        Box(Modifier.background(DesktopColors.Surface, RoundedCornerShape(top, top, bottom, bottom))) {
            FolderRow(folder, isCurrent = folder.id == currentFolderId, isPicked = folder.id == picked?.id, inside, enabled) { onPick(folder) }
            if (index > 0 && folder.id != picked?.id && folders[index - 1].id != picked?.id) DesktopGroupDivider()
        }
    }
}

@Composable
private fun FolderRow(
    folder: DriveFolder,
    isCurrent: Boolean,
    isPicked: Boolean,
    inside: Map<String, FolderValidationResult?>,
    enabled: Boolean,
    onPick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(DcTokens.Radius.CARD.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .desktopFocusRing(focused, DcTokens.Radius.CARD.dp)
            .then(
                when {
                    isPicked -> Modifier.background(DesktopColors.SurfaceSelected, shape).border(2.dp, DesktopColors.FocusRing, shape)
                    hovered && enabled -> Modifier.background(DesktopColors.SurfaceRaised, shape)
                    else -> Modifier
                }
            )
            .hoverable(interaction)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .selectable(selected = isPicked, interactionSource = interaction, indication = null, enabled = enabled, role = Role.RadioButton, onClick = onPick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Icon(DesktopIcons.Folder, contentDescription = null, tint = DesktopColors.TextSecondary, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(folder.name, style = DesktopType.rowTitle, color = DesktopColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val supporting = listOfNotNull(
                if (folder.ownedByMe) null else FolderPickerTexts.sharedBy(folder.ownerName),
                FolderPickerTexts.line(inside[folder.id]).takeIf { folder.id in inside }
            ).joinToString(" · ")
            if (supporting.isNotEmpty()) Text(supporting, style = DesktopType.supporting, color = DesktopColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (FolderPickerSections.isRecommended(folder)) DesktopStatusChip(FolderPickerTexts.RECOMMENDED, kind = DcStatusKind.Success)
        if (isCurrent) DesktopStatusChip(FolderPickerTexts.CURRENT)
        if (isPicked) {
            Icon(DesktopIcons.CheckCircle, contentDescription = null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(24.dp))
        } else {
            Text("Open", style = DesktopType.label, color = DesktopColors.TextPrimary)
        }
    }
}

@Composable
private fun InsideCard(
    picked: DriveFolder?,
    inside: Map<String, FolderValidationResult?>,
    switchingTo: String?,
    onUse: (DriveFolder) -> Unit,
    modifier: Modifier
) {
    SettingsCard(modifier = modifier, padding = 24.dp) {
        if (picked == null) {
            Text(FolderPickerTexts.PICK_ONE, style = DesktopType.lead, color = DesktopColors.TextSecondary)
            return@SettingsCard
        }
        val found = inside[picked.id]
        Text(FolderPickerTexts.INSIDE, style = DesktopType.supporting.copy(fontWeight = FontWeight.Medium), color = DesktopColors.TextSecondary)
        Text(picked.name, style = DesktopType.sectionTitle, color = DesktopColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 14.dp).semantics { heading() })
        FolderTree(FolderPickerTexts.folders(found).map { TreeLine(0, it) }, rowHeight = 34.dp, style = DesktopType.lead)
        if (FolderPickerTexts.folders(found).isNotEmpty()) Box(Modifier.padding(vertical = 16.dp)) { DesktopGroupDivider(startInset = 0.dp) }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 20.dp)) {
            val findings = FolderPickerTexts.findings(found)
            when {
                picked.id !in inside -> Text(FolderPickerTexts.LOOKING, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                findings.isEmpty() -> Text(FolderPickerTexts.line(found), style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                else -> findings.forEach { DesktopStatusLine(it) }
            }
        }
        DesktopButton(
            FolderPickerTexts.USE, onClick = { onUse(picked) }, large = true, loading = switchingTo != null,
            enabled = found !is FolderValidationResult.Invalid, modifier = Modifier.fillMaxWidth()
        )
        Text(
            if (switchingTo != null) "Reading \"$switchingTo\"… this can take a moment for big libraries." else FolderPickerTexts.LATER,
            style = DesktopType.supporting, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 12.dp)
        )
    }
}
