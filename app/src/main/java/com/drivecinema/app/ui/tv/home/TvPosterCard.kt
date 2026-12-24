package com.drivecinema.app.ui.tv.home

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.ui.design.DcFocusAnimationNode
import com.drivecinema.app.ui.design.drawCardFocusFrame
import com.drivecinema.app.ui.tv.TvArtwork

/** An opening card's sizes: its [poster]'s width, then, once it has opened, the poster's and the whole card's with the info panel. */
@Immutable
class TvCardSize(val poster: Dp, val openPoster: Dp, val open: Dp) {
    val height: Dp get() = TvPosterCardDefaults.posterHeight(poster)
    val openHeight: Dp get() = TvPosterCardDefaults.posterHeight(openPoster)
    val panel: Dp get() = open - openPoster
    /** Of a film playing across the whole open card. */
    val videoHeight: Dp get() = open * 9 / 16
}

object TvPosterCardDefaults {
    const val FocusedScale: Float = 1.06f
    val CornerRadius: Dp = 14.dp
    val Width: Dp = 150.dp
    /** Films, Series and My Lists. */
    val Grid = TvCardSize(144.dp, 152.dp, 320.dp)
    /** The rows on a film's page, and search. */
    val Shelf = TvCardSize(120.dp, 127.dp, 300.dp)

    /**
     * What a focused card draws past its bounds, for the scroll it sits in: up to 11.8 dp above the Naming helper's
     * card with its title. More than the controls' `DcFocusRoom` (BUG-007).
     */
    val FocusRoom: Dp = 12.dp

    /** Between the rows of a card grid. */
    val GridRowSpacing: Dp = 30.dp

    fun posterHeight(width: Dp): Dp = width * 1.5f
}

/**
 * The card's focus (IMP-004 / IMP-005): the whole card grows by [TvPosterCardDefaults.FocusedScale] and its image, the
 * top [imageHeight] of it, gets a flush 2 dp crisp white frame and a soft outer halo. Drawn in the draw phase like
 * `dcFocusIndication`, so moving focus recomposes no card. Goes before the card's `clickable`.
 */
private data class TvCardFocusElement(
    val interactionSource: InteractionSource,
    val imageHeight: Dp,
    val opened: (() -> Float)?
) : ModifierNodeElement<TvCardFocusNode>() {
    override fun create() = TvCardFocusNode(interactionSource, imageHeight, opened)

    override fun update(node: TvCardFocusNode) {
        node.update(interactionSource)
        node.imageHeight = imageHeight
        node.opened = opened
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "tvCardFocus"
        properties["imageHeight"] = imageHeight
    }
}

private class TvCardFocusNode(
    interactionSource: InteractionSource,
    var imageHeight: Dp,
    var opened: (() -> Float)?
) : DcFocusAnimationNode(interactionSource) {
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shadowBlur = 0f

    override fun ContentDrawScope.draw() {
        val open = opened?.invoke()
        scale(1f + (TvPosterCardDefaults.FocusedScale - 1f) * focus * (1f - (open ?: 0f))) {
            if (open != null && focus > 0f) drawShadow()
            this@draw.drawContent()
            // A card that opens has no title under it, and its height changes too.
            drawCardFocusFrame(focus, if (open != null) size else Size(size.width, imageHeight.toPx()), TvPosterCardDefaults.CornerRadius.toPx())
        }
    }

    /** The focused card's shadow, 14 dp down and 34 dp soft: drawn here, so it follows the opening card's width. */
    private fun DrawScope.drawShadow() {
        val blur = 34.dp.toPx() / 2f / 0.57735f // a CSS blur is twice its sigma; Android's radius is sigma / 0.57735
        if (blur != shadowBlur) {
            shadowBlur = blur
            shadow.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        }
        shadow.color = Color.Black.copy(alpha = 0.55f * focus).toArgb()
        val down = 14.dp.toPx()
        val radius = TvPosterCardDefaults.CornerRadius.toPx()
        drawContext.canvas.nativeCanvas.drawRoundRect(0f, down, size.width, size.height + down, radius, radius, shadow)
    }
}

/**
 * The card's focus, clicks and [onFocusChange] on one focus target (BUG-009: `clickable` is focusable by itself).
 * [onFocusChange] also runs when a focused card gets another [backdropPath], as a sync can give it one. [opened] is how
 * far an opening card has opened, 0 to 1.
 */
@Composable
internal fun Modifier.tvCard(
    interactionSource: MutableInteractionSource,
    imageHeight: Dp,
    backdropPath: String?,
    onClick: () -> Unit,
    onFocusChange: (Boolean, String?) -> Unit,
    opened: (() -> Float)? = null
): Modifier {
    // A plain holder: nothing recomposes when it changes.
    val focused = remember { booleanArrayOf(false) }
    SideEffect {
        if (focused[0]) onFocusChange(true, backdropPath)
    }
    return this
        .onFocusChanged {
            if (it.isFocused != focused[0]) {
                focused[0] = it.isFocused
                onFocusChange(it.isFocused, backdropPath)
            }
        }
        .then(TvCardFocusElement(interactionSource, imageHeight, opened))
        .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
}

/** The title under a card, white and bold while focused. On its own, so a focus move recomposes this line only. */
@Composable
private fun TvCardTitle(title: String, interactionSource: InteractionSource) {
    val isFocused by interactionSource.collectIsFocusedAsState()
    Text(
        text = title,
        color = if (isFocused) Color.White else DcColors.Text2,
        fontSize = 14.sp,
        fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = LocalTextStyle.current.copy(shadow = TvAmbientBackdropDefaults.TitleShadow)
    )
}

/** The card's artwork, or its title on a plain tile when it has none. */
@Composable
internal fun TvCardImage(title: String, request: ImageRequest?, titleLines: Int, description: String? = title, alignment: Alignment = Alignment.Center) {
    if (request != null) {
        AsyncImage(
            model = request,
            contentDescription = description,
            contentScale = ContentScale.Crop,
            alignment = alignment,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(DcColors.Surface3, DcColors.Surface1))),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = titleLines,
                modifier = Modifier.padding(10.dp)
            )
        }
    }
}

/** A poster card with its title under it (the Naming helper). The browsing screens have [TvOpeningCard]. */
@Composable
fun TvPosterCard(
    title: String,
    posterPath: String?,
    backdropPath: String?,
    onClick: () -> Unit,
    onFocusChange: (Boolean, String?) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
    width: Dp = TvPosterCardDefaults.Width
) {
    val interactionSource = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val density = LocalDensity.current
    val imageHeight = TvPosterCardDefaults.posterHeight(width)
    val request = remember(context, density, posterPath, width) { TvArtwork.poster(context, density, posterPath, width) }

    Column(
        modifier = modifier
            .width(width)
            .tvCard(interactionSource, imageHeight, backdropPath, onClick, onFocusChange)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(imageHeight)
                .clip(RoundedCornerShape(TvPosterCardDefaults.CornerRadius))
                .background(DcColors.Surface1)
        ) {
            TvCardImage(title, request, titleLines = 3)
        }

        Spacer(modifier = Modifier.height(8.dp))

        TvCardTitle(title, interactionSource)
    }
}
