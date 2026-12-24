package com.drivecinema.app.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme

/**
 * M4's button: a pill, [white] for the main action and for the chosen one of several, [done] ("Copied") green, [bare]
 * without a fill. On the TV the focused one has the player's look: slate with a white edge.
 */
@Composable
fun DcPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    white: Boolean = false,
    done: Boolean = false,
    bare: Boolean = false,
    icon: ImageVector? = null,
    height: Dp = 48.dp,
    role: Role = Role.Button,
    enabled: Boolean = true,
    /** A spinner in place of the icon; the button keeps its focus and ignores presses. */
    loading: Boolean = false,
    style: TextStyle = DcTheme.type.label
) {
    val interactionSource = remember { MutableInteractionSource() }
    val tint = remember { DcContentTint() }
    val colors = DcControlColors(
        container = if (done) DcColors.Success.copy(alpha = 0.16f) else if (white) Color.White else if (bare) Color.Transparent else DcColors.Surface2,
        content = if (done) DcColors.Success else if (white) DcColors.Ink else DcColors.Text1,
        focusedContainer = DcColors.Surface3,
        focusedContent = DcColors.Text1
    )
    val disabled = DcColors.Text1.copy(alpha = DcTokens.DISABLED_ALPHA)
    Row(
        modifier
            .heightIn(min = height)
            .then(
                if (enabled) Modifier.dcFocusIndication(
                    interactionSource,
                    DcFocusIndication(colors, DcTokens.Radius.PILL.dp, focusedScale = 1.05f, contentTint = tint, style = DcFocusStyle.ElevatedControl)
                ) else Modifier.background(DcColors.Surface1, CircleShape)
            )
            .clickable(interactionSource, indication = null, enabled = enabled, role = role) { if (!loading) onClick() }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        if (loading) {
            CircularProgressIndicator(color = colors.content, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        } else if (icon != null) {
            DcTintIcon(icon, color = { if (enabled) tint.color(colors) else disabled }, modifier = Modifier.size(20.dp))
        }
        DcTintText(text, style, color = { if (enabled) tint.color(colors) else disabled })
    }
}
