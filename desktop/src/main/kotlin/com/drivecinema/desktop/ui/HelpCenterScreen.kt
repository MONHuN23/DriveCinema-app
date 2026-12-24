package com.drivecinema.desktop.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.setup.GuideCategory
import com.drivecinema.app.ui.setup.GuideIcon
import com.drivecinema.app.ui.setup.GuideIllustration
import com.drivecinema.app.ui.setup.GuidePlatform
import com.drivecinema.app.ui.setup.GuideSection
import com.drivecinema.app.ui.setup.SettingsLabels
import com.drivecinema.app.ui.setup.SetupGuideContent
import com.drivecinema.app.ui.setup.shownAs
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopSearchField
import com.drivecinema.desktop.ui.design.DesktopSideItem

/**
 * The PC's Help Center (Task P.4, FEAT-012): the topic on the left, the search and the topics in their groups on the
 * right. Up and Down move through the topics. The text is the same shared content as on the phone and TV, checked
 * against the real file-name parser.
 */
@Composable
fun HelpCenterScreen(onBack: () -> Unit, initialTopicId: String? = null, onNamingHelper: (() -> Unit)? = null) {
    val topics = remember { SetupGuideContent.sectionsFor(GuidePlatform.DESKTOP) }
    var query by rememberSaveable { mutableStateOf("") }
    val groups = remember(query) { SetupGuideContent.search(GuidePlatform.DESKTOP, query) }
    var selectedId by rememberSaveable(initialTopicId) {
        mutableStateOf(initialTopicId?.takeIf { id -> topics.any { it.id == id } } ?: topics.first().id)
    }
    val selected = topics.first { it.id == selectedId }
    val keys = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { keys.requestFocus() } }

    Box(
        Modifier
            .fillMaxSize()
            .background(DesktopColors.Background)
            .focusRequester(keys)
            .focusable()
            .onKeyEvent { event ->
                val offset = when (event.key) {
                    Key.DirectionDown -> 1
                    Key.DirectionUp -> -1
                    else -> return@onKeyEvent false
                }
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent true
                val listed = groups.flatMap { it.second }
                val at = listed.indexOfFirst { it.id == selectedId }
                (if (at < 0) listed.firstOrNull() else listed.getOrNull(at + offset))?.let { selectedId = it.id }
                true
            },
        contentAlignment = Alignment.TopCenter
    ) {
        Column(Modifier.widthIn(max = 1192.dp).fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 24.dp)) {
            DesktopButton("Back", onClick = onBack, kind = DcButtonKind.Tertiary, icon = DesktopIcons.ArrowBack, modifier = Modifier.offset(x = (-14).dp).padding(bottom = 4.dp))
            PageHeader(SettingsLabels.HELP_CENTER, SetupGuideContent.INTRO)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                key(selected.id) {
                    val scroll = rememberScrollState()
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        SelectionContainer(Modifier.verticalScroll(scroll).padding(bottom = 48.dp)) { Topic(selected, onNamingHelper) }
                        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).offset(x = 14.dp).fillMaxHeight())
                    }
                }
                Column(
                    Modifier
                        .width(320.dp)
                        .padding(bottom = 32.dp)
                        .background(DesktopColors.Surface, RoundedCornerShape(DcTokens.Radius.CARD.dp))
                        .padding(12.dp)
                ) {
                    DesktopSearchField(query, { query = it }, SetupGuideContent.SEARCH, height = 44.dp)
                    TopicList(groups, query, selectedId) { selectedId = it }
                }
            }
        }
    }
}

@Composable
private fun TopicList(groups: List<Pair<GuideCategory, List<GuideSection>>>, query: String, selectedId: String, onSelect: (String) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (groups.isEmpty()) {
            Text(SetupGuideContent.nothingFound(query), style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.padding(12.dp))
        }
        groups.forEach { (category, list) ->
            Text(
                category.label,
                style = DesktopType.supporting.copy(fontWeight = FontWeight.SemiBold),
                color = DesktopColors.TextTertiary,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 4.dp).semantics { heading() }
            )
            list.forEach { topic -> DesktopSideItem(topic.title, isSelected = topic.id == selectedId, onClick = { onSelect(topic.id) }) }
        }
    }
}

@Composable
private fun Topic(topic: GuideSection, onNamingHelper: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth()) {
        Text(topic.category.label, style = DesktopType.supporting.copy(fontWeight = FontWeight.Medium), color = DesktopColors.TextSecondary)
        Text(
            topic.title,
            style = DesktopType.display.copy(fontSize = 24.sp, lineHeight = 32.sp),
            color = DesktopColors.TextPrimary,
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp).semantics { heading() }
        )
        topic.intro?.let {
            Text(it, style = DesktopType.lead.copy(fontSize = 16.sp, lineHeight = 24.sp), color = DesktopColors.TextPrimary, modifier = Modifier.widthIn(max = 620.dp))
        }
        BoxWithConstraints(Modifier.padding(top = 22.dp)) {
            // The folder tree is narrow enough for the steps beside it.
            if (topic.illustration == GuideIllustration.Folders && maxWidth >= 620.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Steps(topic, Modifier.weight(1f))
                    Illustration(topic, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Illustration(topic)
                    Steps(topic)
                }
            }
        }
        if (topic.tips.isNotEmpty() || topic.offersNamingHelper) {
            if (topic.category != GuideCategory.PROBLEMS) {
                Text(
                    SetupGuideContent.GOOD_TO_KNOW,
                    style = DesktopType.title.copy(fontSize = 18.sp, lineHeight = 24.sp),
                    color = DesktopColors.TextPrimary,
                    modifier = Modifier.padding(top = if (topic.steps.isEmpty() && topic.illustration == null) 6.dp else 28.dp, bottom = 12.dp).semantics { heading() }
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                topic.tips.forEach { tip ->
                    val problem = SetupGuideContent.problemAndFix(tip).takeIf { topic.category == GuideCategory.PROBLEMS }
                    Note(problem?.second ?: tip, if (problem != null) DesktopIcons.HelpOutline else DesktopIcons.Info, title = problem?.first)
                }
                if (topic.offersNamingHelper) Note(SetupGuideContent.NOT_SURE, DesktopIcons.Article)
            }
        }
        if (topic.offersNamingHelper && onNamingHelper != null) {
            DisableSelection {
                DesktopButton(SetupGuideContent.OPEN_NAMING_HELPER, onClick = onNamingHelper, icon = DesktopIcons.Article, modifier = Modifier.padding(top = 20.dp))
            }
        }
    }
}

@Composable
private fun Steps(topic: GuideSection, modifier: Modifier = Modifier) {
    if (topic.steps.isEmpty()) return
    SettingsCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            topic.steps.forEachIndexed { index, step -> NumberedStep(index + 1, step) }
        }
    }
}

/** One "Good to know" line on a card of its own; a problem has its name over the fix. */
@Composable
private fun Note(text: String, icon: ImageVector, title: String? = null) {
    Row(
        Modifier.fillMaxWidth().background(DesktopColors.Surface, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = DesktopColors.TextSecondary, modifier = Modifier.size(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (title != null) Text(title, style = DesktopType.body.copy(fontWeight = FontWeight.SemiBold), color = DesktopColors.TextPrimary)
            Text(text, style = DesktopType.body, color = if (title != null) DesktopColors.TextSecondary else DesktopColors.TextPrimary)
        }
    }
}

@Composable
private fun Illustration(topic: GuideSection, modifier: Modifier = Modifier) {
    val illustration = topic.illustration ?: return
    val shape = RoundedCornerShape(DcTokens.Radius.CARD.dp)
    Column(modifier.fillMaxWidth().background(DesktopColors.SurfaceRaised, shape).border(1.dp, DesktopColors.Outline, shape).padding(20.dp)) {
        when (illustration) {
            GuideIllustration.Folders -> {
                CardLabel(SetupGuideContent.LOOKS_LIKE_THIS)
                FolderTree(SetupGuideContent.folderTreeLines.map { TreeLine(it.depth, it.name, isFile = !it.isFolder) }, rowHeight = 30.dp)
            }
            GuideIllustration.FileNames -> {
                CardLabel(SetupGuideContent.FILE_NAMES)
                topic.examples.forEach { example ->
                    Row(Modifier.heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(coloredName(example.fileName), style = DesktopType.lead, modifier = Modifier.weight(1.4f))
                        Text(example.shownAs, style = DesktopType.body, color = DesktopColors.Success, modifier = Modifier.weight(1f))
                    }
                }
            }
            is GuideIllustration.Flow -> Flow(illustration)
        }
    }
}

@Composable
private fun CardLabel(text: String) {
    Text(text, style = DesktopType.supporting.copy(fontWeight = FontWeight.Medium), color = DesktopColors.TextSecondary, modifier = Modifier.padding(bottom = 10.dp))
}

@Composable
private fun Flow(flow: GuideIllustration.Flow) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        flow.nodes.forEachIndexed { index, node ->
            if (index > 0) {
                Icon(DesktopIcons.ChevronRight, contentDescription = null, tint = DesktopColors.TextTertiary, modifier = Modifier.padding(top = 14.dp).size(22.dp))
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(48.dp).background(DesktopColors.SurfaceSelected, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(node.icon.vector, contentDescription = null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(26.dp))
                }
                Text(node.label, style = DesktopType.supporting, color = DesktopColors.TextPrimary, textAlign = TextAlign.Center)
            }
        }
    }
    flow.caption?.let {
        Text(it, style = DesktopType.supporting, color = DesktopColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
    }
}

private val GuideIcon.vector: ImageVector
    get() = when (this) {
        GuideIcon.PHONE -> DesktopIcons.Smartphone
        GuideIcon.TV -> DesktopIcons.Tv
        GuideIcon.PC -> DesktopIcons.DesktopWindows
        GuideIcon.WIFI -> DesktopIcons.Wifi
        GuideIcon.VPN -> DesktopIcons.VpnKey
        GuideIcon.CLOUD -> DesktopIcons.CloudUpload
        GuideIcon.FOLDER -> DesktopIcons.Folder
        GuideIcon.LOCK -> DesktopIcons.Lock
    }
