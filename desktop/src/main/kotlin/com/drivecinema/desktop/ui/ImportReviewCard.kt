package com.drivecinema.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.naming.NamingTexts
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.desktop.importer.AnsweredQuestion
import com.drivecinema.desktop.importer.ImportAnswer
import com.drivecinema.desktop.importer.ImportQuestion
import com.drivecinema.desktop.importer.ReviewItem
import com.drivecinema.desktop.ui.design.DesktopBanner
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopSearchField
import com.drivecinema.desktop.ui.design.desktopFocusRing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** What the question card can do; each names a question by one of its files' importKey. */
class ReviewActions(
    val onAnswer: (String, ImportAnswer) -> Unit = { _, _ -> },
    val onUploadAnyway: (String) -> Unit = {},
    val onDontUpload: (String) -> Unit = {},
    val onUndo: (AnsweredQuestion) -> Unit = {},
    /** "Choose…": throws when TMDB can't be asked. */
    val search: suspend (String, String) -> List<ImportAnswer> = { _, _ -> emptyList() },
    /** The page is closed. */
    val onLeave: () -> Unit = {}
)

private const val UPLOAD_ANYWAY = "Upload anyway"
private const val DONT_UPLOAD = "Don't upload"

/**
 * FEAT-029: the videos the app isn't sure about, one question at a time; an answer brings the next one. [last]: the last
 * answer, which Undo takes back.
 */
@Composable
fun ImportReviewCard(items: List<ReviewItem>, last: AnsweredQuestion?, actions: ReviewActions, modifier: Modifier = Modifier) {
    DisposableEffect(Unit) { onDispose { actions.onLeave() } }
    if (items.isEmpty()) return
    var at by remember { mutableStateOf<String?>(null) }
    // The question just answered stays for a moment, with a check on its answer.
    var leaving by remember { mutableStateOf<Pair<ReviewItem, String>?>(null) }
    // Only right after an answer: Undo and opening an answered question put the line away.
    var saysLast by remember { mutableStateOf(false) }
    // The keyboard goes on from the new question, not from the top of the page.
    var takesFocus by remember { mutableStateOf(false) }
    LaunchedEffect(leaving) {
        if (leaving == null) return@LaunchedEffect
        Animatable(0f).animateTo(1f, tween(420))
        leaving = null
    }
    val start = items.indexOfFirst { at in it.importKeys }.coerceAtLeast(0)
    val shown = leaving?.first ?: (items.drop(start) + items.take(start)).firstOrNull { it.answered == null }
    fun settle(item: ReviewItem, choice: String, act: () -> Unit) {
        // Not the question that is just fading out.
        if (leaving != null || item.id != shown?.id) return
        at = item.key
        leaving = item to choice
        saysLast = true
        takesFocus = true
        act()
    }
    fun reopen(item: ReviewItem, answer: AnsweredQuestion?) {
        at = item.key
        leaving = null
        saysLast = false
        takesFocus = true
        answer?.let(actions.onUndo)
    }

    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(DesktopColors.Surface)) {
        if (items.size > 1) {
            Strip(items, shown) { reopen(it, it.answered) }
            Line()
        }
        AnimatedContent(
            shown, contentKey = { it?.id },
            transitionSpec = { (slideInHorizontally(tween(300)) { it / 30 } + fadeIn(tween(300))) togetherWith fadeOut(tween(100)) }
        ) { item ->
            if (item == null) AllAnswered(takesFocus)
            else Question(
                item, leaving?.takeIf { it.first.id == item.id }?.second, takesFocus,
                onAnswer = { answer -> settle(item, answer.label + answer.note) { actions.onAnswer(item.key, answer) } },
                onUploadAnyway = { settle(item, UPLOAD_ANYWAY) { actions.onUploadAnyway(item.key) } },
                onDontUpload = { settle(item, DONT_UPLOAD) { actions.onDontUpload(item.key) } },
                search = { actions.search(item.key, it) }
            )
        }
        val undoable = items.firstOrNull { it.answered != null && it.answered === last }
        if (saysLast && last != null && undoable != null) {
            Line()
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 24.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${last.text}.", style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                if (undoable.canUndo) DesktopButton("Undo", { reopen(undoable, last) }, quiet = true)
            }
        }
    }
}

@Composable
private fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopColors.Divider))

/** Every question as a small poster: the open one larger, the answered ones with a check. */
@Composable
private fun Strip(items: List<ReviewItem>, shown: ReviewItem?, onOpen: (ReviewItem) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((-2).dp)
        ) {
            items.forEach { item ->
                val interaction = remember { MutableInteractionSource() }
                val hovered by interaction.collectIsHoveredAsState()
                val focused by interaction.collectIsFocusedAsState()
                val isShown = item.id == shown?.id
                val scale by animateFloatAsState(if (isShown) 1.12f else 1f, tween(200))
                val alpha by animateFloatAsState(if (isShown) 1f else if (hovered) 0.8f else 0.45f, tween(200))
                val enabled = item.answered == null || item.canUndo
                // The padding is room for the check and the focus ring: a see-through layer cuts off what is outside it.
                Box(
                    Modifier.scale(scale).alpha(if (focused) 1f else alpha).padding(6.dp).desktopFocusRing(focused, 6.dp)
                        .hoverable(interaction, enabled)
                        .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                        .clickable(interaction, indication = null, enabled = enabled, role = Role.Button) { onOpen(item) }
                        .semantics { contentDescription = item.question.title + " " + item.fileName + if (item.answered != null) ", answered" else "" }
                ) {
                    ReviewPoster(item.poster, 34.dp)
                    if (item.answered != null) CheckBadge(18.dp, Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp))
                }
            }
        }
        val left = items.count { it.answered == null }
        if (left > 0) Text("$left to answer", style = DesktopType.body, color = DesktopColors.TextTertiary, modifier = Modifier.padding(start = 16.dp))
    }
}

internal val ReviewItem.poster get() = question.posterPath ?: question.answers.firstOrNull()?.posterPath

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Question(
    item: ReviewItem, picked: String?, takesFocus: Boolean, onAnswer: (ImportAnswer) -> Unit, onUploadAnyway: () -> Unit, onDontUpload: () -> Unit, search: suspend (String) -> List<ImportAnswer>
) {
    val question = item.question
    var choosing by remember { mutableStateOf(false) }
    BoxWithConstraints {
        val isNarrow = maxWidth < 680.dp
        Row(Modifier.fillMaxWidth().heightIn(min = 392.dp).padding(if (isNarrow) 24.dp else 32.dp), horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 24.dp else 36.dp)) {
            // Several posters to choose from: a large one would look like the answer.
            ReviewPoster(question.posterPath, if (isNarrow) 120.dp else 212.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    question.title, style = DesktopType.title.copy(fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.01).em), color = DesktopColors.TextPrimary,
                    modifier = Modifier.takesFocus(takesFocus).semantics { heading(); liveRegion = LiveRegionMode.Polite }
                )
                val more = item.importKeys.size - 1
                Text(
                    middleEllipsis(item.fileName, 70) + if (more > 0) " and $more more" else "",
                    style = DesktopType.body, color = DesktopColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, bottom = 22.dp)
                )
                Figure(question)
                val note = listOfNotNull(question.note, "One answer counts for all ${item.importKeys.size} files.".takeIf { more > 0 }).joinToString(" ")
                if (note.isNotEmpty()) Text(note, style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.padding(bottom = 22.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (question.canUploadAnyway) Pick(UPLOAD_ANYWAY, null, null, false, picked == UPLOAD_ANYWAY, onUploadAnyway)
                    question.answers.forEach { Pick(it.label, it.note, it.posterPath, true, picked == it.label + it.note) { onAnswer(it) } }
                }
                // Their icons under the answers' edge.
                Row(Modifier.padding(top = 16.dp).offset(x = (-14).dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!question.canUploadAnyway) DesktopButton("Choose…", { choosing = !choosing }, quiet = true, icon = DesktopIcons.Search)
                    DesktopButton(DONT_UPLOAD, onDontUpload, quiet = true, icon = DesktopIcons.Close)
                }
                if (choosing) Finder(question, search, onAnswer)
            }
        }
    }
}

/** What doesn't fit, drawn: the season that ends too early, the two lengths, the hole in the file. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Figure(question: ImportQuestion) {
    val lastEpisode = question.lastEpisode
    val file = question.fileSeconds
    val film = question.filmSeconds
    val empty = question.emptyPercent
    // The note under it says the same; the lengths have none.
    val modifier = Modifier.padding(bottom = if (question.note == null) 22.dp else 8.dp).widthIn(max = 460.dp)
    when {
        lastEpisode != null && question.episode != null -> FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            // A long season: its end is what matters.
            for (number in maxOf(1, lastEpisode - 12)..lastEpisode) {
                Box(Modifier.size(28.dp).background(DesktopColors.SurfaceSelected, RoundedCornerShape(6.dp)), Alignment.Center) {
                    Text("$number", style = DesktopType.supporting, color = DesktopColors.TextSecondary)
                }
            }
            Box(Modifier.padding(start = 6.dp).height(28.dp).widthIn(min = 28.dp).padding(1.dp).dashedBorder(5.dp, DesktopColors.Warning, 2.dp).padding(horizontal = 4.dp), Alignment.Center) {
                Text("${question.episode}", style = DesktopType.supporting, fontWeight = FontWeight.Bold, color = DesktopColors.Warning)
            }
        }
        file != null && film != null -> Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val longest = maxOf(file, film).toFloat()
            LengthBar("This file", file, file / longest, DesktopColors.Warning)
            LengthBar("The film", film, film / longest, DesktopColors.Outline)
        }
        empty != null -> Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            // Only where it begins is known: the upload stops there.
            val hole = (empty * BLOCKS / 100).coerceAtMost(BLOCKS - 3)
            repeat(BLOCKS) {
                val block = Modifier.weight(1f).height(22.dp)
                Box(if (it in hole..hole + 2) block.padding(1.dp).dashedBorder(3.dp, DesktopColors.Warning) else block.background(DesktopColors.Outline, RoundedCornerShape(3.dp)))
            }
        }
    }
}

private const val BLOCKS = 24

@Composable
private fun LengthBar(label: String, seconds: Int, share: Float, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.width(54.dp))
        Box(Modifier.weight(1f)) { Box(Modifier.fillMaxWidth(share).height(12.dp).background(color, CircleShape)) }
        val minutes = seconds / 60
        Text(if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min", style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.width(70.dp))
    }
}

/** An answer to click, with its poster ([hasPoster]: also while there is none). */
@Composable
private fun Pick(label: String, note: String?, posterPath: String?, hasPoster: Boolean, isPicked: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Box {
        Row(
            Modifier.desktopFocusRing(focused, 14.dp)
                .background(if (hovered) DesktopColors.Outline else DesktopColors.SurfaceSelected, RoundedCornerShape(14.dp))
                .hoverable(interaction)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                .heightIn(min = 44.dp)
                .padding(start = if (hasPoster) 10.dp else 22.dp, end = if (hasPoster) 20.dp else 22.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (hasPoster) ReviewPoster(posterPath, 46.dp)
            Column(Modifier.widthIn(max = 380.dp)) {
                Text(label, style = DesktopType.lead, fontWeight = FontWeight.SemiBold, color = DesktopColors.TextPrimary)
                note?.let { Text(it, style = DesktopType.supporting, color = DesktopColors.TextSecondary) }
            }
        }
        if (isPicked) {
            val size = remember { Animatable(0f) }
            LaunchedEffect(Unit) { size.animateTo(1f, tween(250)) }
            CheckBadge(26.dp, Modifier.align(Alignment.TopEnd).offset(8.dp, (-8).dp).scale(size.value))
        }
    }
}

@Composable
private fun CheckBadge(size: Dp, modifier: Modifier) {
    Box(modifier.size(size).background(DesktopColors.SuccessDot, CircleShape), Alignment.Center) {
        Icon(DesktopIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.7f))
    }
}

/** "Choose…": any film or show on TMDB, or any episode of the show; before anything is typed, what else has the file's title. */
@Composable
private fun Finder(question: ImportQuestion, search: suspend (String) -> List<ImportAnswer>, onAnswer: (ImportAnswer) -> Unit) {
    var query by remember { mutableStateOf("") }
    val ofShow = question.show != null
    // A show's episodes are all read once and then only filtered.
    val found by produceState<Result<List<ImportAnswer>>?>(null, if (ofShow) "" else query.trim()) {
        value = null
        if (!ofShow) delay(300)
        value = try { Result.success(search(query)) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }
    val field = remember { FocusRequester() }
    Column(
        Modifier.padding(top = 10.dp).widthIn(max = 460.dp).fillMaxWidth().background(DesktopColors.SurfaceRaised, RoundedCornerShape(14.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        DesktopSearchField(query, { query = it }, "Search for " + if (ofShow) "an episode" else if (question.asksShow) "a series" else "a film", Modifier.fillMaxWidth().focusRequester(field), height = 44.dp, icon = null)
        val words = query.lowercase().split(' ').filter { it.isNotEmpty() }
        when {
            found == null -> NamingLoading()
            else -> found!!.onFailure { DesktopBanner(NamingTexts.TMDB_FAILED, kind = DcBannerKind.Error) }.onSuccess { all ->
                val shown = if (ofShow) all.filter { answer -> "${answer.label} ${answer.note}".lowercase().let { text -> words.all { it in text } } } else all
                if (shown.isEmpty()) { if (query.isNotBlank()) Text(NamingTexts.noResults(query.trim()), style = DesktopType.body, color = DesktopColors.TextSecondary, modifier = Modifier.padding(10.dp)) }
                // shortcut: a show of 1000 episodes shows the first 200, and typing finds the rest.
                else Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    // Two films with one title and year: only their posters tell them apart.
                    val needPosters = !ofShow && shown.distinctBy { it.label to it.note }.size < shown.size
                    shown.take(200).forEach { FoundRow(it, ofShow, needPosters) { onAnswer(it) } }
                }
            }
        }
    }
    // Last, so the field already listens and draws its focus.
    LaunchedEffect(Unit) { field.requestFocus() }
}

@Composable
private fun FoundRow(answer: ImportAnswer, isEpisode: Boolean, hasPoster: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth()
            .background(if (hovered || focused) DesktopColors.SurfaceSelected else Color.Transparent, RoundedCornerShape(9.dp))
            .then(if (focused) Modifier.border(DcTokens.Focus.RING_WIDTH.dp, DesktopColors.FocusRing, RoundedCornerShape(9.dp)) else Modifier)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (hasPoster) ReviewPoster(answer.posterPath, 28.dp)
        val year = answer.note?.takeIf { !isEpisode }?.let { " ($it)" }.orEmpty()
        Text(answer.label + year, style = DesktopType.body, fontWeight = FontWeight.Medium, color = DesktopColors.TextPrimary)
        answer.note?.takeIf { isEpisode }?.let { Text(it, style = DesktopType.body, color = DesktopColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun AllAnswered(takesFocus: Boolean) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 392.dp).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
    ) {
        Icon(DesktopIcons.CheckCircle, contentDescription = null, tint = DesktopColors.SuccessDot, modifier = Modifier.size(64.dp))
        Text("All answered", style = DesktopType.title.copy(fontSize = 24.sp, lineHeight = 30.sp), color = DesktopColors.TextPrimary, modifier = Modifier.takesFocus(takesFocus).semantics { heading(); liveRegion = LiveRegionMode.Polite })
        Text("The uploads go on by themselves.", style = DesktopType.lead, color = DesktopColors.TextSecondary)
    }
}

/** Takes the keyboard focus once, when it appears with [now]; Tab never stops here. */
@Composable
private fun Modifier.takesFocus(now: Boolean): Modifier {
    val requester = remember { FocusRequester() }
    var isWanted by remember { mutableStateOf(now) }
    var had by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (isWanted) requester.requestFocus() }
    return focusRequester(requester)
        .onFocusChanged { if (it.isFocused) had = true else if (had) isWanted = false }
        .focusProperties { canFocus = isWanted }
        .focusable()
}

/** A TMDB poster, or a piece of film where none is known. */
@Composable
fun ReviewPoster(posterPath: String?, width: Dp, modifier: Modifier = Modifier) {
    if (posterPath != null) NamingPoster(posterPath, width, modifier)
    else Box(
        modifier.width(width).aspectRatio(2f / 3f).background(DesktopColors.SurfaceSelected, RoundedCornerShape(if (width > 60.dp) DcTokens.Radius.CONTROL.dp else DcTokens.Radius.TAG.dp)),
        Alignment.Center
    ) { Icon(DesktopIcons.FilmStrip, contentDescription = null, tint = DesktopColors.TextTertiary.copy(alpha = 0.5f), modifier = Modifier.size(width / 3)) }
}
