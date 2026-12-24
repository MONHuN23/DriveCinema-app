package com.drivecinema.app.ui.tv.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.collections.WatchedSegments
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.icons.TvLineIcons
import com.drivecinema.app.ui.player.WatchState

/** What is left of something started: "9 min left", or a series' "3 of 10 watched". */
private val TitleCard.leftToWatch: String?
    get() = resume.let {
        if (it != null) WatchState.label(it.positionMs, it.durationMs, isCompleted = false)
        else progress.note.takeIf { progress.state == WatchState.IN_PROGRESS }
    }

/** "S1E2 · Into the Storm", "2019 · 1h 52m · Crime" or "4 films · 2 watched", then [leftToWatch]; without what isn't known. */
internal val TitleCard.heroFacts: List<String>
    get() {
        val left = leftToWatch
        val facts = if (resume != null) resumeFacts.removeSuffix(left.orEmpty()).removeSuffix(" · ") else facts
        return listOfNotNull(facts.ifEmpty { null }, left)
    }

/** The top of Home (M5-C3): what the focused card is. Only this reads [card], so a focus move recomposes nothing else. */
@Composable
internal fun TvHomeHero(card: () -> TitleCard?, modifier: Modifier = Modifier) {
    val shown = card() ?: return
    val collection = shown.collection
    // The picture is behind the ends of long titles.
    val body = DcTheme.type.body.copy(fontSize = 15.sp, lineHeight = 22.sp, shadow = TvAmbientBackdropDefaults.TitleShadow)
    Column(modifier.testTag("tv_home_hero")) {
        Text(
            shown.title, color = DcColors.Text1, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = DcTheme.type.display.copy(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, shadow = TvAmbientBackdropDefaults.TitleShadow)
        )
        Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            shown.rating?.let {
                Icon(TvLineIcons.Star, contentDescription = "Rated", tint = DcColors.RatingStar, modifier = Modifier.size(17.dp))
                Text(it, style = body.copy(fontWeight = FontWeight.Bold), color = DcColors.Text1, modifier = Modifier.padding(end = 6.dp))
            }
            val facts = shown.heroFacts
            Text(
                buildAnnotatedString {
                    facts.forEachIndexed { i, fact ->
                        if (i > 0) append(" · ")
                        if (fact == shown.leftToWatch) withStyle(SpanStyle(DcColors.Text1, fontWeight = FontWeight.SemiBold)) { append(fact) } else append(fact)
                    }
                },
                style = body, color = DcColors.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
            )
            if (shown.resume == null && shown.progress.state == WatchState.WATCHED) {
                Icon(AppIcons.Check, contentDescription = "Watched", tint = DcColors.Success, modifier = Modifier.size(18.dp))
            }
        }
        if (collection != null) WatchedSegments(collection, Modifier.padding(top = 7.dp).width(220.dp))
        val about = if (collection == null) shown.overview else {
            collection.next?.let { next -> listOf("Next: ${next.title}", next.yearAndLength).filter { it.isNotEmpty() }.joinToString(" · ") }
                ?: "You have seen every film in this collection."
        }
        if (!about.isNullOrBlank()) {
            Text(
                about, style = body.copy(lineHeight = 21.sp), color = DcColors.Text2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp).width(452.dp)
            )
        }
    }
}
