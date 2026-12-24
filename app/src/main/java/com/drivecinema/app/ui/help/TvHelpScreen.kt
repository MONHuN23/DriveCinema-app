package com.drivecinema.app.ui.help

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcControlColors
import com.drivecinema.app.ui.design.DcFocusIndication
import com.drivecinema.app.ui.design.DcFocusRoom
import com.drivecinema.app.ui.design.DcFocusRoomScrolling
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.design.dcFocusIndication
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.naming.NamingRow
import com.drivecinema.app.ui.setup.GuideCategory
import com.drivecinema.app.ui.setup.GuideIllustration
import com.drivecinema.app.ui.setup.GuidePlatform
import com.drivecinema.app.ui.setup.GuideSection
import com.drivecinema.app.ui.setup.SettingsLabels
import com.drivecinema.app.ui.setup.SetupGuideContent
import kotlinx.coroutines.launch

/** A block of the right pane: the overview (intro and picture), a step, a tip or the pointer to the naming helper. */
private sealed interface HelpBlock {
    data object Overview : HelpBlock
    data class Step(val number: Int, val text: String) : HelpBlock
    data class Tip(val text: String) : HelpBlock
    data object NamingHelper : HelpBlock
}

private fun blocksOf(topic: GuideSection): List<HelpBlock> = buildList {
    if (topic.intro != null || topic.illustration != null) add(HelpBlock.Overview)
    topic.steps.forEachIndexed { index, step -> add(HelpBlock.Step(index + 1, step)) }
    topic.tips.forEach { add(HelpBlock.Tip(it)) }
    if (topic.offersNamingHelper) add(HelpBlock.NamingHelper)
}

/** A block's text starts this far in, so its focus has room around it; the title lines up with it. */
private val BlockInset = 14.dp

/**
 * The TV's Help Center (task P.4, FEAT-012), two panes (decision D-P4): the topics in their groups on the left, the
 * selected topic on the right. The selection follows the focus; Right or OK enters the topic, where the intro, each
 * step and each tip take one focus stop, so the remote scrolls block by block; Left or Back returns to the topic in
 * the list; Back from the list leaves the Help Center.
 */
@Composable
fun TvHelpScreen(initialTopicId: String?, modifier: Modifier = Modifier) {
    val groups = remember { SetupGuideContent.categoriesFor(GuidePlatform.TV) }
    val topics = remember { groups.flatMap { it.second } }
    var selectedId by rememberSaveable {
        mutableStateOf(initialTopicId?.takeIf { id -> topics.any { it.id == id } } ?: topics.first().id)
    }
    val selected = topics.first { it.id == selectedId }
    val topicFocus = remember { topics.associate { it.id to FocusRequester() } }
    val firstBlock = remember { FocusRequester() }
    var rightHasFocus by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        for (attempt in 1..5) {
            if (runCatching { topicFocus.getValue(selectedId).requestFocus() }.getOrDefault(false)) break
            withFrameNanos { }
        }
    }
    BackHandler(enabled = rightHasFocus) { runCatching { topicFocus.getValue(selectedId).requestFocus() } }

    DcFocusRoomScrolling {
        Row(modifier = modifier.fillMaxSize().background(DcColors.Canvas).padding(start = 48.dp - DcFocusRoom)) {
            Column(Modifier.width(290.dp + DcFocusRoom * 2).fillMaxHeight().padding(top = 32.dp)) {
                Text(
                    SettingsLabels.HELP_CENTER,
                    style = DcTheme.type.headline,
                    color = DcColors.Text1,
                    modifier = Modifier.padding(horizontal = DcFocusRoom).semantics { heading() }
                )
                Column(
                    modifier = Modifier
                        .testTag("tv_help_topics")
                        .verticalScroll(rememberScrollState())
                        .padding(start = DcFocusRoom, end = DcFocusRoom, top = DcFocusRoom, bottom = 30.dp)
                ) {
                    groups.forEach { (category, list) ->
                        Text(
                            category.label,
                            style = DcTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = DcColors.Text2,
                            modifier = Modifier.padding(start = 16.dp, top = 9.dp, bottom = 3.dp)
                        )
                        list.forEach { topic ->
                            // The selection is drawn outside the row so the row's focus look stays the same node.
                            NamingRow(
                                minHeight = 38.dp,
                                onClick = { runCatching { firstBlock.requestFocus() } },
                                modifier = Modifier
                                    .background(
                                        if (topic.id == selectedId) DcColors.Surface2 else Color.Transparent,
                                        RoundedCornerShape(DcTokens.Radius.CARD.dp)
                                    )
                                    .focusRequester(topicFocus.getValue(topic.id))
                                    .onFocusChanged { if (it.isFocused) selectedId = topic.id }
                                    .focusProperties { right = firstBlock }
                                    .testTag("tv_help_topic_${topic.id}")
                            ) { Text(topic.title, style = DcTheme.type.body.copy(lineHeight = 22.sp), color = DcColors.Text1) }
                        }
                    }
                }
            }
            Box(Modifier.padding(vertical = 36.dp).width(1.dp).fillMaxHeight().background(DcColors.Divider))
            key(selected.id) {
                TopicPane(
                    selected,
                    firstBlock = firstBlock,
                    leftTo = topicFocus.getValue(selected.id),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onFocusChanged { rightHasFocus = it.hasFocus }
                        .focusGroup()
                )
            }
        }
    }
}

/** The right pane: the topic's title, then its blocks, each one focus stop; the folders beside the steps. */
@Composable
private fun TopicPane(topic: GuideSection, firstBlock: FocusRequester, leftTo: FocusRequester, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val blocks = remember(topic.id) { blocksOf(topic) }
    val pictureBeside = topic.illustration == GuideIllustration.Folders

    @Composable
    fun Stop(index: Int) {
        val block = blocks[index]
        val isNote = block is HelpBlock.Tip || block is HelpBlock.NamingHelper
        Block(
            container = if (isNote) DcColors.Surface1 else Color.Transparent,
            modifier = Modifier
                .padding(horizontal = if (isNote) BlockInset else 0.dp)
                .then(if (index == 0) Modifier.focusRequester(firstBlock) else Modifier)
                .focusProperties {
                    left = leftTo
                    if (index == 0) up = FocusRequester.Cancel
                    if (index == blocks.lastIndex) down = FocusRequester.Cancel
                }
                // The first block shows the title above it again when the remote comes back up to it.
                .onFocusChanged { if (index == 0 && it.isFocused) scope.launch { scroll.animateScrollTo(0) } }
                .testTag("tv_help_block_$index")
        ) {
            when (block) {
                HelpBlock.Overview -> {
                    topic.intro?.let { Text(it, style = DcTheme.type.body.copy(fontSize = 18.sp, lineHeight = 26.sp), color = DcColors.Text1) }
                    if (!pictureBeside) HelpIllustration(topic)
                }
                is HelpBlock.Step -> HelpStep(block.number, block.text)
                is HelpBlock.Tip -> HelpNote(topic, block.text)
                HelpBlock.NamingHelper -> HelpNote(SetupGuideContent.TV_NOT_SURE, AppIcons.Article)
            }
        }
    }

    val steps = blocks.indices.filter { blocks[it] is HelpBlock.Step }
    Column(
        modifier = modifier
            .testTag("tv_help_pane")
            .verticalScroll(scroll)
            .padding(start = 28.dp - BlockInset, end = 48.dp - BlockInset, top = 36.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            topic.title,
            style = DcTheme.type.title.copy(fontSize = 24.sp, lineHeight = 30.sp),
            color = DcColors.Text1,
            modifier = Modifier.padding(horizontal = BlockInset).semantics { heading() }
        )
        if (blocks.first() == HelpBlock.Overview) Stop(0)
        if (pictureBeside) {
            Row(Modifier.padding(end = BlockInset), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { steps.forEach { Stop(it) } }
                HelpIllustration(topic, Modifier.width(290.dp))
            }
        } else {
            steps.forEach { Stop(it) }
        }
        val notes = blocks.indices.filter { blocks[it] is HelpBlock.Tip || blocks[it] == HelpBlock.NamingHelper }
        if (notes.isNotEmpty() && topic.category != GuideCategory.PROBLEMS) {
            Text(
                SetupGuideContent.GOOD_TO_KNOW,
                style = DcTheme.type.title.copy(fontSize = 20.sp),
                color = DcColors.Text1,
                modifier = Modifier.padding(start = BlockInset, top = 14.dp, bottom = 4.dp).semantics { heading() }
            )
        }
        notes.forEach { Stop(it) }
    }
}

/** One focusable block: no scale (it is large), a lighter fill and the white ring when focused, drawn without recomposing. */
@Composable
private fun Block(container: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = DcControlColors(container, DcColors.Text1, DcColors.Surface3, DcColors.Text1)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .dcFocusIndication(interactionSource, DcFocusIndication(colors, 12.dp, focusedScale = 1f, recolorContent = false))
            .focusable(interactionSource = interactionSource)
            .padding(horizontal = BlockInset, vertical = if (container == Color.Transparent) 8.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content
    )
}
