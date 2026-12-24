package com.drivecinema.app.ui.tv.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcContentTint
import com.drivecinema.app.ui.design.DcControlColors
import com.drivecinema.app.ui.design.DcFocusIndication
import com.drivecinema.app.ui.design.DcFocusStyle
import com.drivecinema.app.ui.design.dcFocusIndication
import com.drivecinema.app.ui.design.DcTintIcon
import com.drivecinema.app.ui.design.DcTintText
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.icons.TvLineIcons
import com.drivecinema.app.ui.mobile.home.AccountUiState
import com.drivecinema.app.ui.tv.TvReturnFocus

/**
 * One of the TV's tabs (UI task ui/tv-browse-naming / IMP-005). Focused, a tab has a dark fill with a white border and light
 * text; the current tab keeps a compact `#E50914` indicator bar.
 */
@Composable
fun TvHomeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = DcControlColors(
        container = Color.Transparent,
        content = if (selected) DcColors.Text1 else DcColors.Text2,
        focusedContainer = DcColors.Focus,
        focusedContent = DcColors.Text1
    )
    val tint = remember { DcContentTint() }
    val labelStyle = DcTheme.type.label.copy(fontSize = 15.sp, lineHeight = 20.sp)
    Column(
        modifier = modifier
            .dcFocusIndication(
                interactionSource,
                DcFocusIndication(
                    colors = colors,
                    cornerRadius = DcTokens.Radius.PILL.dp,
                    focusedScale = 1f,
                    contentTint = tint,
                    style = DcFocusStyle.ElevatedPill
                )
            )
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 16.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (icon != null) DcTintIcon(icon, color = { tint.color(colors) }, modifier = Modifier.size(18.dp))
            DcTintText(label, labelStyle, color = { tint.color(colors) })
        }
        // The current tab's compact brand bar; the others keep the room so labels stay aligned.
        Box(
            Modifier
                .width(20.dp)
                .height(2.5.dp)
                .drawBehind {
                    if (selected) {
                        drawRoundRect(DcColors.Brand, cornerRadius = CornerRadius(2.dp.toPx()))
                    }
                }
        )
    }
}

enum class TvTab(val label: String) { HOME("Home"), FILMS("Films"), SERIES("Series"), MY_LISTS("My Lists"), SEARCH("Search") }

/**
 * The logo, the tabs and the account chip across the top of Home, the grids and search. [currentFocus] is on the
 * [current] tab: Up from the screen's content goes there.
 */
@Composable
internal fun TvTopBar(
    current: TvTab,
    account: AccountUiState,
    returnFocus: TvReturnFocus,
    currentFocus: FocusRequester,
    onTab: (TvTab) -> Unit,
    onAccountClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 17.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "DriveCinema",
            color = DcColors.Brand,
            style = DcTheme.type.label.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Black)
        )
        Spacer(modifier = Modifier.width(30.dp))
        val shape = RoundedCornerShape(DcTokens.Radius.PILL.dp)
        Row(
            modifier = Modifier
                .background(DcColors.Surface1.copy(alpha = 0.78f), shape)
                .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
                .padding(horizontal = 7.dp, vertical = 1.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvTab.entries.forEach { tab ->
                val key = "tab:$tab"
                TvHomeTab(
                    label = tab.label,
                    selected = tab == current,
                    icon = if (tab == TvTab.SEARCH) TvLineIcons.Search else null,
                    onClick = {
                        if (tab != current) {
                            returnFocus.opened(key)
                            onTab(tab)
                        }
                    },
                    modifier = (if (tab == current) Modifier.focusRequester(currentFocus) else returnFocus.modifierFor(key))
                        .testTag("tv_tab_${tab.name.lowercase()}")
                )
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        if (onAccountClick != null) {
            TvAccountChip(
                label = account.displayName ?: account.email ?: "Account",
                photoLink = account.photoLink,
                onClick = {
                    returnFocus.opened(ACCOUNT_CHIP)
                    onAccountClick()
                },
                modifier = returnFocus.modifierFor(ACCOUNT_CHIP)
            )
        }
    }
}

private const val ACCOUNT_CHIP = "chip:account"

/**
 * TV Home's rows scroll so the focused card sits [pivotPx] below the list's top, with its row's title above it: the
 * rows before it leave the screen and the next one shows below (UI task ui/tv-browse-naming). The rows themselves keep
 * the default horizontal scrolling.
 */
@OptIn(ExperimentalFoundationApi::class)
class TvRowPivotSpec(private val pivotPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - pivotPx
}

/**
 * For a page with something above its rows: it stays at its top while what has the focus fits on the screen there;
 * further down that goes [pivotPx] below the list's top. [scrolled]: how far the page is scrolled, null when not known.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class TvPagePivotSpec(private val pivotPx: Float, private val scrolled: () -> Int?) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val top = scrolled()
        return if (top != null && offset + top + size <= containerSize) -top.toFloat() else offset - pivotPx
    }
}
