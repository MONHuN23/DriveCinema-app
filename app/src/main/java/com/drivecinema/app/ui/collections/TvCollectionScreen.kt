package com.drivecinema.app.ui.collections

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleCollection
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.TmdbImages
import com.drivecinema.app.ui.design.DcControlColors
import com.drivecinema.app.ui.design.DcFocusIndication
import com.drivecinema.app.ui.design.DcFocusStyle
import com.drivecinema.app.ui.design.dcFocusIndication
import com.drivecinema.app.ui.details.TvFilmBackdrop
import com.drivecinema.app.ui.details.TvPlayButton
import com.drivecinema.app.ui.icons.TvLineIcons
import com.drivecinema.app.ui.tv.TvArtwork
import com.drivecinema.app.ui.tv.TvInitialFocus
import com.drivecinema.app.ui.tv.TvReturnFocus
import com.drivecinema.app.ui.tv.home.TvCardImage
import com.drivecinema.app.ui.tv.home.TvSideMargin
import com.drivecinema.app.ui.tv.rememberTvReturnFocus

private val FilmPosterWidth = 108.dp

/** A film collection on the TV (FEAT-017): what comes next, and its films in release order. Back from a film focuses it again. */
@Composable
fun TvCollectionScreen(collection: TitleCollection, onPlay: (TitleCard) -> Unit, onFilmClick: (TitleCard) -> Unit, modifier: Modifier = Modifier) {
    val returnFocus = rememberTvReturnFocus()
    val play = remember { FocusRequester() }
    TvInitialFocus(returnFocus) { runCatching { play.requestFocus() } }
    val card = collection.card

    Box(modifier.fillMaxSize().background(DcColors.Canvas)) {
        TvFilmBackdrop(TmdbImages.detailsHeader(card.backdropPath, card.posterPath), collection.name)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.heightIn(min = 314.dp).padding(start = TvSideMargin, top = 34.dp, bottom = 20.dp).width(480.dp)) {
                Text(collection.name, style = DcTheme.type.display, color = DcColors.Text1, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(collection.facts, style = DcTheme.type.body, color = DcColors.Text2, maxLines = 1, modifier = Modifier.padding(top = 6.dp).testTag("collection_facts"))
                WatchedSegments(collection, Modifier.padding(top = 10.dp).width(220.dp))
                card.overview?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = DcTheme.type.body, color = DcColors.Text2, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp))
                }
                TvPlayButton(collection.playLabel, onClick = { onPlay(collection.toPlay) }, focusRequester = play)
            }
            Text(
                "Films in order", style = DcTheme.type.rowTitle.copy(fontWeight = FontWeight.SemiBold), color = DcColors.Text1,
                modifier = Modifier.padding(start = TvSideMargin, bottom = 6.dp)
            )
            LazyRow(
                Modifier.focusRestorer().testTag("collection_films"),
                contentPadding = PaddingValues(start = TvSideMargin - 6.dp, end = TvSideMargin, top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(collection.films, key = { it.key }) { FilmInOrder(it, collection, returnFocus, onFilmClick) }
            }
        }
    }
}

@Composable
private fun FilmInOrder(film: TitleCard, collection: TitleCollection, returnFocus: TvReturnFocus, onClick: (TitleCard) -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val poster = remember(context, density, film.posterPath) { TvArtwork.poster(context, density, film.posterPath, FilmPosterWidth) }
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        returnFocus.modifierFor(film.key)
            .dcFocusIndication(
                interactionSource,
                DcFocusIndication(
                    DcControlColors(Color.Transparent, DcColors.Text1, DcColors.Focus, DcColors.Text1), 14.dp,
                    focusedScale = 1f, recolorContent = false, style = DcFocusStyle.ElevatedControl
                )
            )
            .clickable(interactionSource, indication = null, role = Role.Button) {
                returnFocus.opened(film.key)
                onClick(film)
            }
            .testTag("collection_film_${film.movie?.id}")
            .padding(6.dp)
    ) {
        Box(Modifier.size(FilmPosterWidth, FilmPosterWidth * 1.5f).clip(RoundedCornerShape(10.dp)).background(DcColors.Surface1)) {
            TvCardImage(film.title, poster, titleLines = 3)
        }
        Column(Modifier.padding(start = 10.dp, top = 6.dp).width(92.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(film.yearAndLength.replace(" · ", "\n"), style = DcTheme.type.caption, color = DcColors.Text2)
            Text(film.title, style = DcTheme.type.label.copy(fontSize = 15.sp, lineHeight = 19.sp), color = DcColors.Text1, maxLines = 4, overflow = TextOverflow.Ellipsis)
            FilmPlace(film, collection)
        }
    }
}

/** The last tile of a film page's "Part of" row: the collection's own page. */
@Composable
internal fun TvOpenCollectionTile(width: Dp, height: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier
            .size(width, height)
            .dcFocusIndication(
                interactionSource,
                DcFocusIndication(
                    DcControlColors(DcColors.Surface2, DcColors.Text1, DcColors.Focus, DcColors.Text1), 12.dp,
                    focusedScale = 1f, recolorContent = false, style = DcFocusStyle.ElevatedControl
                )
            )
            .clickable(interactionSource, indication = null, role = Role.Button, onClick = onClick)
            .testTag("open_collection")
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(TvLineIcons.Stack, contentDescription = null, tint = DcColors.Text1, modifier = Modifier.size(28.dp))
        Text("Open collection", style = DcTheme.type.label, color = DcColors.Text1, textAlign = TextAlign.Center)
    }
}
