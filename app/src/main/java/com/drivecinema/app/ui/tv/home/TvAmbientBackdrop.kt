package com.drivecinema.app.ui.tv.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.ui.TmdbImages
import com.drivecinema.app.ui.tv.TvArtwork
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

object TvAmbientBackdropDefaults {
    /** How long focus has to rest on a card before the backdrop follows it (Task M.1). */
    const val RestMillis: Long = 300L
    const val CrossfadeMillis: Int = 300
    /** Around titles over the backdrop, so their edges stand out from a bright image (BUG-012). */
    val TitleShadow = Shadow(color = Color.Black, offset = Offset(0f, 2f), blurRadius = 8f)
}

/**
 * Calls [action] with a value only once no newer value has arrived for [restMillis]. A D-pad key held down moves
 * focus about 12 times a second, so it gives no call at all until the key is released, then one.
 */
suspend fun <T> Flow<T>.collectAfterRest(restMillis: Long, action: suspend (T) -> Unit) {
    collectLatest { value ->
        delay(restMillis)
        action(value)
    }
}

/**
 * The TV's ambient backdrop behind Home, the Films/Series grid and search. Cards report focus on every move
 * ([onCardFocused]); the shown backdrop ([shownPath]) changes only after focus has rested
 * [TvAmbientBackdropDefaults.RestMillis] on one card with no D-pad key held down, so a held key requests no backdrop
 * images (M.0: about 7 w1280 requests per 5 s of Right). Only [TvAmbientBackdrop] reads these, so a focus move
 * recomposes nothing on the screen.
 */
@Stable
class TvAmbientBackdropState(private val restMillis: Long = TvAmbientBackdropDefaults.RestMillis) {
    var focusedPath: String? by mutableStateOf(null)
        private set

    var shownPath: String? by mutableStateOf(null)
        private set

    /**
     * True while a D-pad arrow is down. A held key moves focus once, then the TV waits about half a second before
     * repeating it: longer than the rest, so without this the second card's backdrop showed during every hold
     * (user's TV check, 2026-10-27).
     */
    var isDpadHeld: Boolean by mutableStateOf(false)
        private set

    private val heldKeys = mutableSetOf<Key>()

    /** A card got or lost focus. A card without a backdrop keeps the current one, as before. */
    fun onCardFocused(isFocused: Boolean, backdropPath: String?) {
        if (isFocused && backdropPath != null) focusedPath = backdropPath
    }

    /** Sees every key event on the screen ([trackDpadHold]); never consumes it. */
    fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.key !in DpadArrows) return false
        when (event.type) {
            KeyEventType.KeyDown -> heldKeys += event.key
            KeyEventType.KeyUp -> heldKeys -= event.key
        }
        isDpadHeld = heldKeys.isNotEmpty()
        return false
    }

    /** Runs while the backdrop is on screen: moves [shownPath] to [focusedPath] once focus has rested. */
    suspend fun followFocus() {
        snapshotFlow { focusedPath to isDpadHeld }.collectAfterRest(restMillis) { (path, held) ->
            if (!held) shownPath = path
        }
    }

    private companion object {
        val DpadArrows = setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)
    }
}

/** On a screen's root: lets [state] see the D-pad arrows going down and up, so the backdrop waits for a release. */
fun Modifier.trackDpadHold(state: TvAmbientBackdropState): Modifier =
    onPreviewKeyEvent { state.onKeyEvent(it) }

/**
 * The images [TvAmbientBackdrop] draws: [current], fading in over [previous] (IMP-004). A new image is shown only
 * once it is decoded, so the old one stays until then, also when the new one can't be loaded.
 */
@Stable
internal class TvBackdropLayers(label: String) {
    var current: ImageBitmap? by mutableStateOf(null)
        private set
    var previous: ImageBitmap? by mutableStateOf(null)
        private set
    private val fade = Animatable(1f, Float.VectorConverter, label = label)

    /** How far [current] has faded in; read it in the draw phase. */
    val currentAlpha: Float get() = fade.value

    suspend fun show(image: ImageBitmap) {
        if (image == current) return
        fade.snapTo(0f)
        previous = current
        current = image
        fade.animateTo(1f, tween(durationMillis = TvAmbientBackdropDefaults.CrossfadeMillis))
        previous = null
    }
}

/** Draws [image] over the whole area like `ContentScale.Crop`: filled, centred, the overhang cut off. */
private fun DrawScope.drawCropped(image: ImageBitmap, alpha: Float) {
    if (image.width == 0 || image.height == 0 || size.isEmpty()) return
    val scale = maxOf(size.width / image.width, size.height / image.height)
    val source = IntSize(
        (size.width / scale).roundToInt().coerceIn(1, image.width),
        (size.height / scale).roundToInt().coerceIn(1, image.height)
    )
    drawImage(
        image = image,
        srcOffset = IntOffset((image.width - source.width) / 2, (image.height - source.height) / 2),
        srcSize = source,
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha
    )
}

/** How much of the screen's colour covers a backdrop, by place (0 to 1): from its top [down], and from its left [side]. */
internal class TvBackdropScrim(down: List<Pair<Float, Float>>, side: List<Pair<Float, Float>>) {
    val down = Brush.verticalGradient(*down.toStops())
    val side = Brush.horizontalGradient(*side.toStops())

    private fun List<Pair<Float, Float>>.toStops() = map { (place, cover) -> place to DcColors.Canvas.copy(alpha = cover) }.toTypedArray()

    companion object {
        /** Home: clear on the right, dark behind the title on the left and behind the first row. */
        val Home = TvBackdropScrim(
            down = listOf(0f to 0.55f, 0.25f to 0f, 0.47f to 0f, 0.77f to 0.72f, 1f to 1f),
            side = listOf(0f to 1f, 0.15f to 0.95f, 0.30f to 0.64f, 0.42f to 0.42f, 0.75f to 0.05f, 1f to 0.05f)
        )
        /** The grids: faint, their first row is right on it. */
        val Grid = TvBackdropScrim(
            down = listOf(0f to 0.2f, 0.51f to 0.6f, 0.99f to 1f),
            side = listOf(0f to 1f, 0.45f to 0.58f, 1f to 0.58f)
        )
    }
}

/**
 * The backdrop [height] tall, fading into the screen's colour as [scrim] says; give it a start padding to anchor it to
 * the right.
 *
 * One element draws it all: the images, then each scrim once, so a change of backdrop fades in the draw phase and
 * costs one extra image, not a second copy of everything (IMP-004).
 */
@Composable
internal fun TvAmbientBackdrop(
    state: TvAmbientBackdropState,
    height: Dp,
    scrim: TvBackdropScrim,
    label: String,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(state) { state.followFocus() }

    val context = LocalContext.current
    val layers = remember { TvBackdropLayers(label) }
    val fades = rememberCoroutineScope()
    val path = state.shownPath
    LaunchedEffect(context, path) {
        val request = TvArtwork.backdrop(context, path) ?: return@LaunchedEffect
        val image = context.imageLoader.execute(request).drawable ?: return@LaunchedEffect
        // Not in this effect: the next path would stop the fade half way.
        fades.launch { layers.show(image.toBitmap().asImageBitmap()) }
    }

    if (TmdbImages.backdrop(path) == null) return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .testTag("tv_ambient_backdrop")
            .drawBehind {
                layers.previous?.let { drawCropped(it, alpha = 1f) }
                layers.current?.let { drawCropped(it, alpha = layers.currentAlpha) }
                drawRect(scrim.down)
                drawRect(scrim.side)
            }
    )
}
