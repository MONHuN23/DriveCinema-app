package com.drivecinema.app.ui.help

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcChevron
import com.drivecinema.app.ui.design.DcGroup
import com.drivecinema.app.ui.design.DcGroupDivider
import com.drivecinema.app.ui.design.DcListRow
import com.drivecinema.app.ui.design.DcPill
import com.drivecinema.app.ui.design.DcTextField
import com.drivecinema.app.ui.design.DcTopBar
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.naming.NamingNumber
import com.drivecinema.app.ui.setup.GuideCategory
import com.drivecinema.app.ui.setup.GuidePlatform
import com.drivecinema.app.ui.setup.GuideSection
import com.drivecinema.app.ui.setup.SettingsLabels
import com.drivecinema.app.ui.setup.SetupGuideContent

/**
 * Task P.4: the Help Center entries of the back stack, the Help home ([topicId] null) or one topic. The phone opens
 * a topic on top of the home; the TV shows both in one two-pane screen. A topic this platform doesn't have (an old
 * saved back stack) shows the home instead.
 */
@Composable
fun HelpEntry(topicId: String?, isTv: Boolean, open: (id: String) -> Unit, back: () -> Unit, openNamingHelper: (() -> Unit)? = null) {
    if (isTv) {
        TvHelpScreen(initialTopicId = topicId)
        return
    }
    val topic = topicId?.let { SetupGuideContent.topic(GuidePlatform.PHONE, it) }
    if (topic == null) {
        HelpHomeScreen(onTopic = open, onBack = back)
    } else {
        HelpTopicScreen(topic, openNamingHelper, onBack = back)
    }
}

/** The phone's Help home (FEAT-012): the search, the folders topic with its picture, and the topics in their groups. */
@Composable
fun HelpHomeScreen(onTopic: (id: String) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    val groups = remember(query) {
        SetupGuideContent.search(GuidePlatform.PHONE, query)
            // Without a search it is the card on top.
            .map { (category, topics) -> category to topics.filter { query.isNotBlank() || it.id != SetupGuideContent.FOLDERS } }
    }
    Column(modifier = modifier.fillMaxSize().background(DcColors.Canvas)) {
        DcTopBar(SettingsLabels.HELP_CENTER, onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("help_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp)
        ) {
            item(key = "search", contentType = "search") {
                DcTextField(query, { query = it }, SetupGuideContent.SEARCH, icon = AppIcons.Search, modifier = Modifier.fillMaxWidth().testTag("help_search"))
            }
            if (query.isBlank()) item(key = "start", contentType = "start") { StartHere { onTopic(SetupGuideContent.FOLDERS) } }
            if (groups.isEmpty()) {
                item(key = "nothing", contentType = "text") {
                    Text(SetupGuideContent.nothingFound(query), style = DcTheme.type.body, color = DcColors.Text2, modifier = Modifier.padding(top = 20.dp))
                }
            }
            groups.forEach { (category, topics) ->
                item(key = category.name, contentType = "group") {
                    HelpHeading(category.label)
                    DcGroup {
                        topics.forEachIndexed { index, topic ->
                            if (index > 0) DcGroupDivider()
                            DcListRow(
                                topic.title,
                                icon = helpIcon(topic.id),
                                onClick = { onTopic(topic.id) },
                                modifier = Modifier.testTag("help_topic_${topic.id}"),
                                trailing = { DcChevron() }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The first thing to read, with the three folders it is about. */
@Composable
private fun StartHere(onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .padding(top = 16.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(DcColors.Surface2)
            .border(1.dp, DcColors.Outline, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("help_topic_${SetupGuideContent.FOLDERS}")
            .padding(18.dp)
    ) {
        Text("Start here", style = DcTheme.type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium), color = DcColors.Text2)
        Text(
            SetupGuideContent.topic(GuidePlatform.PHONE, SetupGuideContent.FOLDERS)!!.title,
            style = DcTheme.type.title.copy(fontSize = 19.sp),
            color = DcColors.Text1,
            modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
        )
        SetupGuideContent.folderTreeLines.filter { it.depth < 2 }.forEach { TreeRow(it) }
    }
}

/** The phone's topic page: the intro, the picture, numbered steps and "Good to know". */
@Composable
fun HelpTopicScreen(topic: GuideSection, openNamingHelper: (() -> Unit)?, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize().background(DcColors.Canvas)) {
        DcTopBar(topic.title, onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("help_topic_page"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp)
        ) {
            topic.intro?.let {
                item(key = "intro", contentType = "text") {
                    Text(it, style = DcTheme.type.body.copy(fontSize = 16.sp, lineHeight = 24.sp), color = DcColors.Text1, modifier = Modifier.padding(bottom = 18.dp))
                }
            }
            if (topic.illustration != null) {
                item(key = "illustration", contentType = "illustration") { HelpIllustration(topic) }
            }
            if (topic.steps.isNotEmpty()) {
                item(key = "steps", contentType = "steps") {
                    if (topic.intro != null || topic.illustration != null) HelpHeading(SetupGuideContent.STEPS)
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        topic.steps.forEachIndexed { index, step -> HelpStep(index + 1, step) }
                    }
                }
            }
            if (topic.tips.isNotEmpty() || topic.offersNamingHelper) {
                item(key = "tips", contentType = "tips") {
                    if (topic.category != GuideCategory.PROBLEMS) HelpHeading(SetupGuideContent.GOOD_TO_KNOW)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val card = Modifier.background(DcColors.Surface1, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 14.dp)
                        topic.tips.forEach { HelpNote(topic, it, card) }
                        if (topic.offersNamingHelper) HelpNote(SetupGuideContent.NOT_SURE, AppIcons.Article, card)
                    }
                }
            }
            if (topic.offersNamingHelper && openNamingHelper != null) {
                item(key = "helper", contentType = "button") {
                    DcPill(
                        SetupGuideContent.OPEN_NAMING_HELPER,
                        onClick = openNamingHelper,
                        white = true,
                        icon = AppIcons.Article,
                        height = 52.dp,
                        style = DcTheme.type.label.copy(fontSize = 16.sp),
                        modifier = Modifier.padding(top = 16.dp).navigationBarsPadding().fillMaxWidth().testTag("help_naming_helper")
                    )
                }
            }
        }
    }
}

@Composable
private fun HelpHeading(text: String) {
    Text(text, style = DcTheme.type.title, color = DcColors.Text1, modifier = Modifier.padding(top = 24.dp, bottom = 10.dp).semantics { heading() })
}

@Composable
internal fun HelpStep(number: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        NamingNumber(number)
        Text(text, style = DcTheme.type.body.copy(fontSize = 16.sp, lineHeight = 24.sp), color = DcColors.Text1, modifier = Modifier.weight(1f))
    }
}

/** One of the [topic]'s tips; a problem has its name over the fix. */
@Composable
internal fun HelpNote(topic: GuideSection, tip: String, modifier: Modifier = Modifier) {
    val problem = SetupGuideContent.problemAndFix(tip).takeIf { topic.category == GuideCategory.PROBLEMS }
    if (problem == null) HelpNote(tip, AppIcons.Info, modifier) else HelpNote(problem.second, AppIcons.HelpOutline, modifier, title = problem.first)
}

@Composable
internal fun HelpNote(text: String, icon: ImageVector, modifier: Modifier = Modifier, title: String? = null) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = DcColors.Text2, modifier = Modifier.size(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (title != null) Text(title, style = DcTheme.type.body.copy(fontWeight = FontWeight.SemiBold), color = DcColors.Text1)
            Text(text, style = DcTheme.type.body, color = if (title != null) DcColors.Text2 else DcColors.Text1)
        }
    }
}
