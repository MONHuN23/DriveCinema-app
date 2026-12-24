package com.drivecinema.app.ui.collections

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.drivecinema.app.core.browse.TitleCollection
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.TmdbImages
import com.drivecinema.app.ui.design.DcButton
import com.drivecinema.app.ui.details.PhoneDetailsBar
import com.drivecinema.app.ui.details.PhoneDetailsHeader
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.mobile.PhoneMargin
import com.drivecinema.app.ui.mobile.PhoneRowTitle
import com.drivecinema.app.ui.mobile.PhoneTitleActions
import com.drivecinema.app.ui.player.WatchState

/** A film collection on the phone (FEAT-017): what comes next, and its films in release order. */
@Composable
fun PhoneCollectionScreen(collection: TitleCollection, actions: PhoneTitleActions, onBack: () -> Unit, onPairTv: (() -> Unit)?, modifier: Modifier = Modifier) {
    val card = collection.card
    Box(modifier.fillMaxSize().background(DcColors.Canvas)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 28.dp).testTag("collection_page")) {
            PhoneDetailsHeader(TmdbImages.detailsHeader(card.backdropPath, card.posterPath), 340.dp, collection.name, rating = null, collection.facts) {
                WatchedSegments(collection, Modifier.padding(top = 12.dp))
                DcButton(
                    collection.playLabel, onClick = { actions.play(collection.toPlay) }, icon = AppIcons.PlayArrow,
                    modifier = Modifier.padding(top = 16.dp).fillMaxWidth().testTag("collection_play")
                )
                PhoneRowTitle("In release order", Modifier.padding(top = 24.dp, bottom = 8.dp))
            }
            collection.films.forEach { film ->
                val watched = film.progress.state == WatchState.WATCHED
                Row(
                    Modifier.padding(horizontal = PhoneMargin - 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (film == collection.next) DcColors.Surface1 else Color.Transparent)
                        .clickable(role = Role.Button) { actions.open(film) }.testTag("collection_film_${film.movie?.id}").padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AsyncImage(
                        TmdbImages.poster(film.posterPath), contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(76.dp, 114.dp).clip(RoundedCornerShape(10.dp)).background(DcColors.Surface2)
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(film.title, style = DcTheme.type.rowTitle, color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(film.yearAndLength, style = DcTheme.type.caption, color = DcColors.Text2)
                        FilmPlace(film, collection)
                    }
                    Icon(
                        if (watched) AppIcons.Check else AppIcons.ChevronRight, contentDescription = null,
                        tint = if (watched) DcColors.Success else DcColors.Text3, modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
        PhoneDetailsBar(onBack, tvLinked = actions.playOnTv != null, onPairTv)
    }
}
