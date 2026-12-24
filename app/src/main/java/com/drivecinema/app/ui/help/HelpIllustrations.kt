package com.drivecinema.app.ui.help

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.naming.FolderYellow
import com.drivecinema.app.ui.naming.NamingCard
import com.drivecinema.app.ui.naming.coloredName
import com.drivecinema.app.ui.setup.FolderTreeLine
import com.drivecinema.app.ui.setup.GuideIcon
import com.drivecinema.app.ui.setup.GuideIllustration
import com.drivecinema.app.ui.setup.GuideSection
import com.drivecinema.app.ui.setup.SetupGuideContent
import com.drivecinema.app.ui.setup.shownAs

/** Task P.4: a topic's picture, drawn from `:shared` data (no image files); nothing when the topic has none. */
@Composable
fun HelpIllustration(topic: GuideSection, modifier: Modifier = Modifier) {
    val illustration = topic.illustration ?: return
    NamingCard(modifier = modifier.testTag("help_illustration"), raised = !DcTheme.formFactor.isTv) {
        when (illustration) {
            GuideIllustration.Folders -> {
                CardLabel(SetupGuideContent.LOOKS_LIKE_THIS)
                SetupGuideContent.folderTreeLines.forEach { TreeRow(it) }
            }
            GuideIllustration.FileNames -> {
                CardLabel(SetupGuideContent.FILE_NAMES)
                FileNames(topic)
            }
            is GuideIllustration.Flow -> Flow(illustration)
        }
    }
}

@Composable
private fun CardLabel(text: String) {
    Text(text, style = DcTheme.type.caption.copy(fontWeight = FontWeight.Medium), color = DcColors.Text2, modifier = Modifier.padding(bottom = 8.dp))
}

/** A folder or a video of the library layout, indented by level. */
@Composable
internal fun TreeRow(line: FolderTreeLine) {
    Row(
        modifier = Modifier.heightIn(min = 28.dp).padding(start = (line.depth * 14).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            if (line.isFolder) AppIcons.Folder else AppIcons.Movie,
            contentDescription = null,
            tint = if (line.isFolder) FolderYellow else DcColors.Text3,
            modifier = Modifier.size(18.dp)
        )
        Text(
            if (line.isFolder) AnnotatedString(line.name) else coloredName(line.name),
            style = DcTheme.type.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = DcColors.Text1
        )
    }
}

/** Each example file name and what DriveCinema shows for it (checked against the parser in `SetupGuideContentTest`). */
@Composable
private fun FileNames(topic: GuideSection) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        topic.examples.forEach { example ->
            Column {
                Text(coloredName(example.fileName), style = DcTheme.type.body)
                Text(example.shownAs, style = DcTheme.type.body, color = DcColors.Success)
            }
        }
    }
}

/** Devices or places left to right, an arrow between each two, and a caption below. */
@Composable
private fun Flow(flow: GuideIllustration.Flow) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        flow.nodes.forEachIndexed { index, node ->
            if (index > 0) {
                Icon(
                    AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = DcColors.Text3,
                    modifier = Modifier.padding(top = 12.dp).size(20.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(44.dp).background(DcColors.Surface3, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(node.icon.vector, contentDescription = null, tint = DcColors.Text1, modifier = Modifier.size(24.dp))
                }
                Text(node.label, style = DcTheme.type.caption, color = DcColors.Text1, textAlign = TextAlign.Center)
            }
        }
    }
    flow.caption?.let {
        Text(
            it,
            style = DcTheme.type.caption,
            color = DcColors.Text2,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
        )
    }
}

private val GuideIcon.vector: ImageVector
    get() = when (this) {
        GuideIcon.PHONE -> AppIcons.Smartphone
        GuideIcon.TV -> AppIcons.Tv
        GuideIcon.PC -> AppIcons.DesktopWindows
        GuideIcon.WIFI -> AppIcons.Wifi
        GuideIcon.VPN -> AppIcons.VpnKey
        GuideIcon.CLOUD -> AppIcons.CloudUpload
        GuideIcon.FOLDER -> AppIcons.Folder
        GuideIcon.LOCK -> AppIcons.Lock
    }

/** The icon of a topic in the Help home's list. */
internal fun helpIcon(id: String): ImageVector = when (id) {
    SetupGuideContent.FOLDERS -> AppIcons.Folder
    SetupGuideContent.FILM_NAMES -> AppIcons.Movie
    SetupGuideContent.EPISODE_NAMES -> AppIcons.VideoLibrary
    SetupGuideContent.FORMATS -> AppIcons.Subtitles
    SetupGuideContent.SKIP_INTRO -> AppIcons.FastForward
    SetupGuideContent.LISTS -> AppIcons.Bookmark
    SetupGuideContent.TV_SIGN_IN -> AppIcons.Tv
    SetupGuideContent.DEVICE_FOLDERS, SetupGuideContent.COMPUTER_FOLDERS -> AppIcons.Storage
    SetupGuideContent.PC_STREAMING -> AppIcons.DesktopWindows
    SetupGuideContent.IMPORT -> AppIcons.CloudUpload
    SetupGuideContent.SHARE -> AppIcons.Group
    SetupGuideContent.PAIRED_ACCESS -> AppIcons.Lock
    SetupGuideContent.ABOUT -> AppIcons.Info
    else -> AppIcons.HelpOutline
}
