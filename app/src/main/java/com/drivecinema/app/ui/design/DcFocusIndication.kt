package com.drivecinema.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.drivecinema.app.theme.DcColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A control's colours at rest and while focused (design §3.4–3.5). */
@Immutable
data class DcControlColors(
    val container: Color,
    val content: Color,
    val focusedContainer: Color,
    val focusedContent: Color
)

/**
 * Lets a control draw its own content in [DcControlColors.focusedContent] while focused, instead of
 * [DcFocusIndication] recolouring it through an offscreen layer on every frame (IMP-004). The indication sets
 * [focused]; read [color] in the draw phase only ([DcTintText], [DcTintIcon]), so a focus move recomposes nothing.
 */
@Stable
class DcContentTint {
    var focused: Boolean by mutableStateOf(false)
        internal set

    fun color(colors: DcControlColors): Color = if (focused) colors.focusedContent else colors.content
}

/**
 * Draw-phase visual treatment for a focused control (IMP-005). Eliminates the detached double-outline white ring
 * around solid focused containers while preserving zero-recomposition draw-phase animation.
 */
enum class DcFocusStyle {
    /** Solid [DcControlColors.focusedContainer] fill with a soft translucent outer halo (no detached ring). */
    SolidFill,
    /** Luminous `#F4F6F9` capsule fill with dark ink content + soft translucent outer halo (14% white, 4 dp). */
    CapsuleFill,
    /** Brand red lift (`#E50914` → `#F61A25`) + flush 2 dp white edge (92%) + soft red outer halo (30%). */
    BrandPrimary,
    /** Calm OLED elevated slate (`#262B37`) + 1.5 dp crisp white border + soft 10% halo + 3.5 dp left `#E50914` bar. */
    ElevatedRow,
    /** [ElevatedRow]'s fill and border alone, for the tabs and the profile chip across the top of TV Home. */
    ElevatedPill,
    /** [ElevatedPill] with a soft white halo, for the player's controls over the picture. */
    ElevatedControl,
    /** Destructive elevated row (`#381A1E`) + 1.5 dp `#FF6B6B` border + soft halo + 3.5 dp left `#FF6B6B` bar. */
    ElevatedRowDestructive
}

/**
 * Milestone P / IMP-005: the draw-phase focus style of the phone/TV controls. It draws the control's container; when
 * the control is focused it scales it, transitions its fill/border/halo according to [style], and optionally tints its
 * content via [contentTint] (zero offscreen layers) or a `BlendMode.SrcIn` layer; pressed adds a light overlay.
 *
 * Everything happens in the draw phase, so moving focus recomposes nothing (Task M.1 found focus moves recomposing
 * the TV screen to be its main cost). Put it on the control with [dcFocusIndication], before its `clickable` (with
 * `indication = null`), and give both the same interaction source. [recolorContent] = false keeps the content's own colours (for images).
 * With a [contentTint] the content recolours itself and no offscreen layer is needed.
 */
data class DcFocusIndication(
    val colors: DcControlColors,
    val cornerRadius: Dp,
    val focusedScale: Float = DcTokens.Focus.CONTROL_SCALE,
    val recolorContent: Boolean = true,
    val contentTint: DcContentTint? = null,
    val style: DcFocusStyle = DcFocusStyle.SolidFill,
    /** Grows to the right only, so a control at a column's left edge stays in line with the text above it. */
    val growFromStart: Boolean = false
)

/**
 * Draws [indication] for [interactionSource]. Not `Modifier.indication`: that replaces its node whenever the
 * indication changes, and the new one never hears that the control is already focused, so a row selected while focused
 * lost its focus look until it was focused again (BUG-008). This one keeps its node and updates it.
 */
fun Modifier.dcFocusIndication(interactionSource: InteractionSource, indication: DcFocusIndication): Modifier =
    this then DcFocusElement(interactionSource, indication)

private data class DcFocusElement(
    val interactionSource: InteractionSource,
    val indication: DcFocusIndication
) : ModifierNodeElement<DcFocusNode>() {
    override fun create() = DcFocusNode(interactionSource, indication)

    override fun update(node: DcFocusNode) {
        node.update(interactionSource)
        node.update(indication)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "dcFocusIndication"
        properties["interactionSource"] = interactionSource
        properties["indication"] = indication
    }
}

/**
 * The focus animation behind [dcFocusIndication] and the TV cards: [focus] runs from 0 at rest to 1 focused and
 * redraws the node, nothing else.
 */
internal abstract class DcFocusAnimationNode(
    private var interactionSource: InteractionSource
) : Modifier.Node(), DrawModifierNode {

    private var animation = Animatable(0f)
    private var interactions: Job? = null

    /** 0 at rest, 1 focused. */
    protected val focus: Float get() = animation.value
    protected var pressed = false
        private set

    /** [focus] changed; the node is redrawn anyway. */
    protected open fun onFocusFraction(fraction: Float) {}

    override fun onAttach() = follow()

    override fun onDetach() {
        // A lazy list can attach the node again for another item, which has no focus.
        interactions = null
        pressed = false
        animation = Animatable(0f)
        onFocusFraction(0f)
    }

    fun update(interactionSource: InteractionSource) {
        if (interactionSource == this.interactionSource) return
        this.interactionSource = interactionSource
        pressed = false
        animateFocus(0f)
        follow()
    }

    private fun follow() {
        interactions?.cancel()
        interactions = coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is FocusInteraction.Focus -> animateFocus(1f)
                    is FocusInteraction.Unfocus -> animateFocus(0f)
                    is PressInteraction.Press -> pressed = true
                    is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                }
                invalidateDraw()
            }
        }
    }

    private fun animateFocus(target: Float) {
        coroutineScope.launch {
            animation.animateTo(target, tween(DcTokens.Focus.ANIMATION_MS)) {
                onFocusFraction(value)
                invalidateDraw()
            }
        }
    }
}

private val FocusCapsuleFill = Color(0xFFF4F6F9)
private val FocusBrandLift = Color(0xFFF61A25)
private val FocusElevatedRowFill = Color(0xFF262B37)
private val FocusElevatedRowDestructiveFill = Color(0xFF381A1E)

private class DcFocusNode(
    interactionSource: InteractionSource,
    private var indication: DcFocusIndication
) : DcFocusAnimationNode(interactionSource) {

    private val tintPaint = Paint().apply { colorFilter = focusedTint() }

    private fun focusedTint() = ColorFilter.tint(indication.colors.focusedContent, BlendMode.SrcIn)

    fun update(indication: DcFocusIndication) {
        if (indication == this.indication) return
        this.indication = indication
        tintPaint.colorFilter = focusedTint()
        onFocusFraction(focus)
        invalidateDraw()
    }

    override fun onFocusFraction(fraction: Float) {
        indication.contentTint?.focused = fraction > 0.5f
    }

    override fun ContentDrawScope.draw() {
        val f = focus
        val colors = indication.colors
        val style = indication.style
        val r = minOf(indication.cornerRadius.toPx(), size.minDimension / 2f)
        val radius = CornerRadius(r)
        val isElevatedRow = style == DcFocusStyle.ElevatedRow || style == DcFocusStyle.ElevatedRowDestructive
        val targetFill = when (style) {
            DcFocusStyle.SolidFill -> colors.focusedContainer
            DcFocusStyle.CapsuleFill -> FocusCapsuleFill
            DcFocusStyle.BrandPrimary -> FocusBrandLift
            DcFocusStyle.ElevatedRow, DcFocusStyle.ElevatedPill, DcFocusStyle.ElevatedControl -> FocusElevatedRowFill
            DcFocusStyle.ElevatedRowDestructive -> FocusElevatedRowDestructiveFill
        }
        val recolor = !isElevatedRow &&
            style != DcFocusStyle.BrandPrimary &&
            indication.recolorContent &&
            indication.contentTint == null &&
            colors.focusedContent != colors.content

        val pivot = if (indication.growFromStart) Offset(0f, size.height / 2f) else center
        scale(1f + (indication.focusedScale - 1f) * f, pivot) {
            if (f > 0f) {
                val haloColor = when (style) {
                    DcFocusStyle.SolidFill, DcFocusStyle.CapsuleFill -> Color.White.copy(alpha = 0.14f * f)
                    DcFocusStyle.BrandPrimary -> DcColors.Brand.copy(alpha = 0.30f * f)
                    DcFocusStyle.ElevatedRow -> Color.White.copy(alpha = 0.10f * f)
                    DcFocusStyle.ElevatedRowDestructive -> DcColors.Danger.copy(alpha = 0.14f * f)
                    DcFocusStyle.ElevatedPill -> Color.Transparent
                    DcFocusStyle.ElevatedControl -> Color.White.copy(alpha = 0.18f * f)
                }
                drawOuterHalo(haloColor, size, r, strokeWidth = 4.dp.toPx())
            }
            drawRoundRect(lerp(colors.container, targetFill, f), cornerRadius = radius)
            if (pressed) {
                drawRoundRect(Color.White.copy(alpha = DcTokens.PRESSED_OVERLAY_ALPHA), cornerRadius = radius)
            }
            if (isElevatedRow && f > 0f) {
                val accentColor = if (style == DcFocusStyle.ElevatedRowDestructive) DcColors.Danger else DcColors.Brand
                drawAccentBar(accentColor.copy(alpha = f))
            }
            if (recolor && f > 0.5f) {
                drawContext.canvas.saveLayer(Rect(Offset.Zero, size), tintPaint)
                this@draw.drawContent()
                drawContext.canvas.restore()
            } else {
                this@draw.drawContent()
            }
            if (f > 0f) {
                when (style) {
                    DcFocusStyle.BrandPrimary -> drawFlushBorder(
                        color = Color.White.copy(alpha = 0.92f * f),
                        box = size,
                        cornerRadius = r,
                        strokeWidth = 2.dp.toPx()
                    )
                    DcFocusStyle.ElevatedRow, DcFocusStyle.ElevatedPill, DcFocusStyle.ElevatedControl -> drawFlushBorder(
                        color = Color.White.copy(alpha = f),
                        box = size,
                        cornerRadius = r,
                        strokeWidth = 1.5.dp.toPx()
                    )
                    DcFocusStyle.ElevatedRowDestructive -> drawFlushBorder(
                        color = DcColors.Danger.copy(alpha = f),
                        box = size,
                        cornerRadius = r,
                        strokeWidth = 1.5.dp.toPx()
                    )
                    DcFocusStyle.SolidFill, DcFocusStyle.CapsuleFill -> Unit
                }
            }
        }
    }
}

/** The bar at a row's left end, just inside its border: the focused row, and the TV Settings' chosen category. */
internal fun DrawScope.drawAccentBar(color: Color) {
    val width = 3.5.dp.toPx()
    val inset = 8.5.dp.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(1.5.dp.toPx(), inset),
        size = Size(width, (size.height - 2 * inset).coerceAtLeast(0f)),
        cornerRadius = CornerRadius(2.dp.toPx())
    )
}

/** Soft outer halo flush with [box]'s outer edge (no dark gap). */
private fun DrawScope.drawOuterHalo(color: Color, box: Size, cornerRadius: Float, strokeWidth: Float) {
    val outset = strokeWidth / 2f
    drawRoundRect(
        color = color,
        topLeft = Offset(-outset, -outset),
        size = Size(box.width + 2 * outset, box.height + 2 * outset),
        cornerRadius = CornerRadius(cornerRadius + outset),
        style = Stroke(strokeWidth)
    )
}

/** Crisp border flush with [box]'s edge (inset by half stroke so it never detaches). */
private fun DrawScope.drawFlushBorder(color: Color, box: Size, cornerRadius: Float, strokeWidth: Float) {
    val inset = strokeWidth / 2f
    drawRoundRect(
        color = color,
        topLeft = Offset(inset, inset),
        size = Size((box.width - 2 * inset).coerceAtLeast(0f), (box.height - 2 * inset).coerceAtLeast(0f)),
        cornerRadius = CornerRadius((cornerRadius - inset).coerceAtLeast(0f)),
        style = Stroke(strokeWidth)
    )
}

/**
 * Flush 2.5 dp crisp white frame + 4 dp 14% white soft outer halo around a TV card image of [box] at the origin
 * (IMP-005: replaces the detached gap ring).
 */
internal fun DrawScope.drawCardFocusFrame(fraction: Float, box: Size, cornerRadius: Float) {
    if (fraction <= 0f) return
    val r = minOf(cornerRadius, box.minDimension / 2f)
    drawOuterHalo(
        color = Color.White.copy(alpha = 0.14f * fraction),
        box = box,
        cornerRadius = r,
        strokeWidth = 4.dp.toPx()
    )
    drawFlushBorder(
        color = DcColors.Focus.copy(alpha = fraction),
        box = box,
        cornerRadius = r,
        strokeWidth = 2.dp.toPx()
    )
}

/** A label that takes its colour from [color] in the draw phase; see [DcContentTint]. */
@Composable
internal fun DcTintText(text: String, style: TextStyle, color: ColorProducer, modifier: Modifier = Modifier) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/** A decorative icon that takes its colour from [color] in the draw phase; see [DcContentTint]. */
@Composable
internal fun DcTintIcon(icon: ImageVector, color: ColorProducer, modifier: Modifier = Modifier) {
    val painter = rememberVectorPainter(icon)
    Spacer(
        modifier.drawBehind {
            with(painter) { draw(size, colorFilter = ColorFilter.tint(color())) }
        }
    )
}
