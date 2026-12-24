package com.drivecinema.app.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.local.DuplicateCandidate
import com.drivecinema.app.core.local.DuplicateReview
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcFocusRoom
import com.drivecinema.app.ui.design.DcFocusRoomScrolling
import com.drivecinema.app.ui.design.DcPill
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.design.DcTopBar
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.naming.NamingCard
import com.drivecinema.app.ui.naming.NamingPoster
import com.drivecinema.app.ui.naming.NamingRow

private const val TITLE = "Possible duplicates"
private const val INTRO = "Same title? Then the local copy plays, and both share watch progress."
private const val NOTHING_LEFT = "Nothing to review."

/**
 * Local copies that might be the same film or episode as a title already in the library (FEAT-012): a list on the
 * phone, one at a time on the TV. A file with several possible titles offers each of them.
 */
@Composable
fun DuplicatesScreen(
    reviews: List<DuplicateReview>,
    onSameTitle: (sourceKey: String, mediaItemId: String) -> Unit,
    onKeepSeparate: (sourceKey: String) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (DcTheme.formFactor.isTv) TvDuplicates(reviews, onSameTitle, onKeepSeparate, onBackClick, modifier)
    else PhoneDuplicates(reviews, onSameTitle, onKeepSeparate, onBackClick, modifier)
}

@Composable
private fun PhoneDuplicates(
    reviews: List<DuplicateReview>,
    onSameTitle: (String, String) -> Unit,
    onKeepSeparate: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier
) {
    Column(modifier.fillMaxSize().background(DcColors.Canvas)) {
        DcTopBar(TITLE, onBack = onBack)
        LazyColumn(
            Modifier.fillMaxSize().testTag("duplicates_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "intro", contentType = "text") {
                Text(
                    if (reviews.isEmpty()) NOTHING_LEFT else INTRO,
                    style = DcTheme.type.body.copy(fontSize = 15.sp, lineHeight = 22.sp),
                    color = DcColors.Text2,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            items(reviews, key = { it.sourceKey }, contentType = { "review" }) { review ->
                NamingCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(AppIcons.InsertDriveFile, contentDescription = "Local file", tint = DcColors.Text2, modifier = Modifier.size(22.dp))
                        Text(review.fileName, style = DcTheme.type.body.copy(fontFamily = FontFamily.Monospace), color = DcColors.Text1)
                    }
                    val only = review.candidates.singleOrNull()
                    Text(
                        if (only != null) "Is it the same as this?" else "Is it the same as one of these?",
                        style = DcTheme.type.body,
                        color = DcColors.Text2,
                        modifier = Modifier.padding(top = 14.dp, bottom = 8.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        review.candidates.forEach { candidate ->
                            Candidate(candidate)
                            if (only == null) SameButton(candidate, Modifier.fillMaxWidth()) { onSameTitle(review.sourceKey, candidate.mediaItemId) }
                        }
                    }
                    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (only != null) SameButton(only, Modifier.weight(1f)) { onSameTitle(review.sourceKey, only.mediaItemId) }
                        DcPill("Keep separate", onClick = { onKeepSeparate(review.sourceKey) }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SameButton(candidate: DuplicateCandidate, modifier: Modifier, onClick: () -> Unit) {
    DcPill("Yes, same", onClick, modifier.semantics { contentDescription = "Yes, same as ${candidate.label}" }, white = true, icon = AppIcons.Check)
}

@Composable
private fun Candidate(candidate: DuplicateCandidate) {
    Row(
        Modifier.fillMaxWidth().background(DcColors.Surface2, RoundedCornerShape(12.dp)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NamingPoster(candidate.posterPath, 52.dp)
        Column(Modifier.weight(1f)) {
            Text(candidate.title, style = DcTheme.type.label.copy(fontSize = 16.sp, lineHeight = 22.sp), color = DcColors.Text1)
            Text(candidate.detail, style = DcTheme.type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp), color = DcColors.Text2)
        }
    }
}

@Composable
private fun TvDuplicates(
    reviews: List<DuplicateReview>,
    onSameTitle: (String, String) -> Unit,
    onKeepSeparate: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier
) {
    // How many there were when the screen opened, for "2 of 3".
    var total by rememberSaveable { mutableIntStateOf(reviews.size) }
    LaunchedEffect(reviews.size) { if (reviews.size > total) total = reviews.size }
    val review = reviews.firstOrNull()
    val first = remember { FocusRequester() }
    LaunchedEffect(review?.sourceKey) {
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    Column(modifier.fillMaxSize().background(DcColors.Canvas).padding(horizontal = 48.dp).padding(top = 32.dp, bottom = 30.dp)) {
        Text(TITLE, style = DcTheme.type.headline, color = DcColors.Text1, modifier = Modifier.semantics { heading() })
        Text(if (review == null) NOTHING_LEFT else INTRO, style = DcTheme.type.body, color = DcColors.Text2, modifier = Modifier.padding(top = 2.dp))
        if (review == null) {
            DcPill("Back", onClick = onBack, white = true, height = 52.dp, modifier = Modifier.padding(top = 24.dp).focusRequester(first))
            return@Column
        }
        val only = review.candidates.singleOrNull()
        key(review.sourceKey) {
            Row(Modifier.padding(top = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                LocalFile(review, Modifier.weight(1f))
                Icon(AppIcons.SwapHoriz, contentDescription = null, tint = DcColors.Text2, modifier = Modifier.size(32.dp))
                if (only != null) {
                    LibraryTitle(only, Modifier.weight(1f))
                } else {
                    DcFocusRoomScrolling {
                        Column(
                            Modifier.weight(1f).heightIn(max = 270.dp).verticalScroll(rememberScrollState()).padding(DcFocusRoom),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Choose the one it is", style = DcTheme.type.body, color = DcColors.Text2)
                            review.candidates.forEachIndexed { index, candidate ->
                                NamingRow(
                                    onClick = { onSameTitle(review.sourceKey, candidate.mediaItemId) },
                                    container = DcColors.Surface1,
                                    leading = { NamingPoster(candidate.posterPath, 44.dp) },
                                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier
                                ) {
                                    Text(candidate.title, style = DcTheme.type.rowTitle, color = DcColors.Text1)
                                    Text(candidate.detail, style = DcTheme.type.body, color = DcColors.Text2)
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                if (only != null) {
                    DcPill(
                        "Yes, same",
                        onClick = { onSameTitle(review.sourceKey, only.mediaItemId) },
                        white = true,
                        icon = AppIcons.Check,
                        height = 52.dp,
                        modifier = Modifier.focusRequester(first)
                    )
                }
                DcPill("No, keep separate", onClick = { onKeepSeparate(review.sourceKey) }, height = 52.dp)
                if (total > 1) Text(
                    "${(total - reviews.size + 1).coerceAtLeast(1)} of ${maxOf(total, reviews.size)}",
                    style = DcTheme.type.body,
                    color = DcColors.Text2,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun LocalFile(review: DuplicateReview, modifier: Modifier) {
    Column(modifier.heightIn(min = 244.dp).background(DcColors.Surface1, RoundedCornerShape(DcTokens.Radius.CARD.dp)).padding(24.dp), verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(64.dp).background(DcColors.Surface3, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Icon(AppIcons.InsertDriveFile, contentDescription = null, tint = DcColors.Text2, modifier = Modifier.size(33.dp))
        }
        Text("Local file", style = DcTheme.type.body, color = DcColors.Text2, modifier = Modifier.padding(top = 20.dp))
        Text(
            review.fileName,
            style = DcTheme.type.body.copy(fontSize = 20.sp, lineHeight = 26.sp, fontFamily = FontFamily.Monospace),
            color = DcColors.Text1,
            modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
        )
        if (review.folder.isNotEmpty()) Text(review.folder, style = DcTheme.type.body, color = DcColors.Text2)
    }
}

@Composable
private fun LibraryTitle(candidate: DuplicateCandidate, modifier: Modifier) {
    Row(
        modifier.background(DcColors.Surface1, RoundedCornerShape(DcTokens.Radius.CARD.dp)).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        NamingPoster(candidate.posterPath, 136.dp)
        Column(Modifier.weight(1f)) {
            Text("In your library", style = DcTheme.type.body, color = DcColors.Text2)
            Text(candidate.title, style = DcTheme.type.title.copy(fontSize = 24.sp, lineHeight = 30.sp), color = DcColors.Text1)
            Text(candidate.detail, style = DcTheme.type.body, color = DcColors.Text2)
        }
    }
}
