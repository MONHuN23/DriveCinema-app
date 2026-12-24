package com.drivecinema.app.ui.tv.grid

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.ui.tv.home.TvCards
import com.drivecinema.app.ui.tv.home.TvColumn
import com.drivecinema.app.ui.tv.home.TvOpeningCard
import com.drivecinema.app.ui.tv.home.TvPosterCardDefaults
import com.drivecinema.app.ui.tv.home.TvSideMargin
import com.drivecinema.app.ui.tv.home.entersIn

/** Where a grid row's cards are. The row never scrolls: while a card is open the others move together, and all stay in sight. */
internal object TvGridRowLayout {
    private val Size = TvPosterCardDefaults.Grid
    private const val LAST = TvCollectionGridDefaults.ColumnCount - 1
    /** From card to card while one is open, and how much further the ones past its panel are. */
    private val OpenPitch = 160.dp
    private val PanelShift = 88.dp

    /** The two last columns open to the left, so their posters stay where they are. */
    fun opensLeft(column: Int): Boolean = column >= LAST - 1

    /** The left edge of the card in [column] of a row [width] wide, with no card open. */
    fun closed(column: Int, width: Dp): Dp = TvSideMargin + (width - TvSideMargin * 2 - Size.poster) / LAST * column

    /** The same with the card in the column [open] wide open. */
    fun opened(column: Int, open: Int, width: Dp): Dp =
        if (opensLeft(open)) {
            val right = width - TvSideMargin - OpenPitch * (LAST - column) - if (column < open) PanelShift else 0.dp
            right - if (column == open) Size.open else Size.poster
        } else {
            TvSideMargin + OpenPitch * column + if (column > open) PanelShift else 0.dp
        }
}

/** One row of Films, Series or My Lists. [cardModifier] and [onFocused] get the card's column. */
@Composable
internal fun TvGridRow(
    row: TitleRow,
    cards: TvCards,
    onClick: (TitleCard) -> Unit,
    column: TvColumn,
    cardModifier: (index: Int) -> Modifier,
    onFocused: (index: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val openings = remember { List(column.count) { Animatable(0f) } }
    val focus = remember(row.cards.size) { List(row.cards.size) { FocusRequester() } }
    Layout(
        modifier = modifier.fillMaxWidth().entersIn(column, focus).focusGroup(),
        content = {
            row.cards.forEachIndexed { index, card ->
                key(card.key) {
                    TvOpeningCard(
                        card = card,
                        itemKey = card.key,
                        size = TvPosterCardDefaults.Grid,
                        showsRating = row.showsRating,
                        open = cards.open,
                        onClick = {
                            cards.returnFocus.opened(card.key)
                            onClick(card)
                        },
                        onFocusChange = { focused, backdropPath ->
                            cards.onFocusChanged(card.key, focused, backdropPath)
                            if (focused) {
                                column.current = index
                                onFocused(index)
                            }
                        },
                        modifier = cards.returnFocus.modifierFor(card.key)
                            .focusRequester(focus[index])
                            // By column: an open card covers part of the next one.
                            .focusProperties {
                                left = focus.getOrElse(index - 1) { FocusRequester.Cancel }
                                right = focus.getOrElse(index + 1) { FocusRequester.Cancel }
                            }
                            .then(cardModifier(index))
                            .testTag("tv_home_card_${card.key}"),
                        panelOnLeft = TvGridRowLayout.opensLeft(index),
                        opening = openings[index]
                    )
                }
            }
        }
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        layout(constraints.maxWidth, TvPosterCardDefaults.Grid.height.roundToPx()) {
            val width = constraints.maxWidth.toDp()
            placeables.forEachIndexed { index, placeable ->
                val closed = TvGridRowLayout.closed(index, width)
                var x = closed
                for (open in placeables.indices) x += (TvGridRowLayout.opened(index, open, width) - closed) * openings[open].value
                placeable.place(x.roundToPx(), 0)
            }
        }
    }
}
