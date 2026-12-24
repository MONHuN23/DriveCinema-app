package com.drivecinema.app.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.design.DcBanner
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcPill
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.naming.NamingPoster

private const val TAGLINE = "Direct streaming from your Google Drive"
private const val GUIDE = "How to set up your Drive folders"

/** The code a TV shows for the phone (FEAT-012), and where the TV listens. */
data class TvPairingCode(
    val pin: String,
    val address: String? = null,
    /** What went wrong, in words; null while all is well. */
    val problem: String? = null,
    /** The TV no longer listens (too many wrong codes, or no network): only a new code helps. */
    val isStopped: Boolean = false
)

/** The phone's sign-in (FEAT-012): one button over this week's popular [posters], or a plain dark screen without them. */
@Composable
fun PhoneSignInScreen(
    isLoading: Boolean,
    onSignInClick: () -> Unit,
    onOpenGuideClick: () -> Unit,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    posters: List<String> = emptyList()
) {
    Box(modifier.fillMaxSize().background(DcColors.Canvas)) {
        PosterWall(posters, 146.dp, 12.dp, (-30).dp, listOf(70.dp, 20.dp, 100.dp), Modifier.fillMaxWidth().height(520.dp)) {
            Brush.verticalGradient(0.35f to Color.Transparent, 0.96f to DcColors.Canvas)
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 480.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
        ) {
            Wordmark(38.sp)
            Text(TAGLINE, style = DcTheme.type.body.copy(fontSize = 18.sp, lineHeight = 26.sp), color = DcColors.Text1, modifier = Modifier.padding(top = 4.dp, bottom = 26.dp))
            if (!errorMessage.isNullOrEmpty()) {
                DcBanner(errorMessage, kind = DcBannerKind.Error, modifier = Modifier.padding(bottom = 16.dp).testTag("sign_in_error"))
            }
            DcPill(
                if (isLoading) "Signing in…" else "Sign in with Google",
                onClick = onSignInClick,
                white = true,
                loading = isLoading,
                icon = AppIcons.Person,
                height = 56.dp,
                style = DcTheme.type.label.copy(fontSize = 17.sp),
                modifier = Modifier.fillMaxWidth().testTag("sign_in_google")
            )
            Text(
                "DriveCinema only gets read access to Drive.",
                style = DcTheme.type.body,
                color = DcColors.Text2,
                modifier = Modifier.padding(top = 14.dp, bottom = 10.dp).align(Alignment.CenterHorizontally)
            )
            DcPill(GUIDE, onClick = onOpenGuideClick, bare = true, icon = AppIcons.HelpOutline, modifier = Modifier.fillMaxWidth().testTag("sign_in_guide"))
        }
    }
}

/**
 * The TV's sign-in (FEAT-012): the code for the phone at once. TVs sign in by pairing only: Google refuses this app's
 * sign-in on a TV (Task J.6).
 */
@Composable
fun TvSignInScreen(
    code: TvPairingCode?,
    onNewCode: () -> Unit,
    onOpenGuideClick: () -> Unit,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    posters: List<String> = emptyList()
) {
    val guideFocus = remember { FocusRequester() }
    val newCodeFocus = remember { FocusRequester() }
    val isStopped = code?.isStopped == true
    LaunchedEffect(isStopped) {
        // The button can be placed a frame late (as Play on the TV details page).
        repeat(5) {
            if (runCatching { (if (isStopped) newCodeFocus else guideFocus).requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            withFrameNanos { }
        }
    }
    Box(modifier.fillMaxSize().background(DcColors.Canvas)) {
        PosterWall(posters, 140.dp, 14.dp, 40.dp, listOf(80.dp, 20.dp, 120.dp), Modifier.align(Alignment.TopEnd).width(470.dp).fillMaxHeight()) {
            Brush.horizontalGradient(0f to DcColors.Canvas, 0.45f to Color.Transparent)
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 48.dp).width(440.dp)) {
            Wordmark(42.sp)
            Text(TAGLINE, style = DcTheme.type.body.copy(fontSize = 20.sp, lineHeight = 28.sp), color = DcColors.Text1, modifier = Modifier.padding(top = 4.dp, bottom = 24.dp))
            if (!errorMessage.isNullOrEmpty()) {
                DcBanner(errorMessage, kind = DcBannerKind.Error, modifier = Modifier.padding(bottom = 16.dp).testTag("sign_in_error"))
            }
            Column(Modifier.fillMaxWidth().background(DcColors.Surface1, RoundedCornerShape(16.dp)).padding(22.dp).testTag("sign_in_code")) {
                Text("Open DriveCinema on your phone and enter this code", style = DcTheme.type.rowTitle, color = DcColors.Text1, modifier = Modifier.padding(bottom = 14.dp))
                if (code != null) PairingCode(code.pin, dimmed = isStopped)
                Text(
                    code?.problem ?: listOfNotNull("Settings, ${SettingsLabels.PAIR_A_TV}.", code?.address?.let { "TV address: $it" }).joinToString(" "),
                    style = DcTheme.type.body,
                    color = if (code?.problem != null) DcColors.Warning else DcColors.Text2,
                    modifier = Modifier.padding(top = 14.dp).testTag("sign_in_code_line")
                )
            }
            Row(Modifier.padding(top = 22.dp).wrapContentWidth(Alignment.Start, unbounded = true), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (isStopped) DcPill("New code", onClick = onNewCode, white = true, icon = AppIcons.Refresh, modifier = Modifier.focusRequester(newCodeFocus).testTag("sign_in_new_code"))
                DcPill(GUIDE, onClick = onOpenGuideClick, icon = AppIcons.HelpOutline, modifier = Modifier.focusRequester(guideFocus).testTag("sign_in_guide"))
            }
        }
    }
}

/** The six characters, each in its own box; a screen reader gets them as one code. */
@Composable
private fun PairingCode(pin: String, dimmed: Boolean) {
    val shape = RoundedCornerShape(DcTokens.Radius.CONTROL.dp)
    Row(
        Modifier.clearAndSetSemantics { contentDescription = "Code ${pin.toList().joinToString(" ")}" }.testTag("sign_in_pin"),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        pin.forEach { char ->
            Box(Modifier.size(54.dp, 66.dp).background(DcColors.Surface2, shape).border(1.5.dp, DcColors.Outline, shape), contentAlignment = Alignment.Center) {
                Text("$char", fontSize = 32.sp, fontWeight = FontWeight.SemiBold, color = if (dimmed) DcColors.Text3 else DcColors.Text1)
            }
        }
    }
}

/** "Drive" in white, "Cinema" in the brand's red (large enough for it: 3:1). */
@Composable
internal fun Wordmark(size: TextUnit, modifier: Modifier = Modifier) {
    Text(
        buildAnnotatedString {
            append("Drive")
            withStyle(SpanStyle(DcColors.Brand)) { append("Cinema") }
        },
        fontSize = size,
        fontWeight = FontWeight.ExtraBold,
        color = DcColors.Text1,
        modifier = modifier.semantics { heading() }
    )
}

/** Three slanted columns of [posters], each starting a little above the top ([rises]), fading into the background. */
@Composable
private fun PosterWall(posters: List<String>, width: Dp, gap: Dp, start: Dp, rises: List<Dp>, modifier: Modifier, fade: () -> Brush) {
    if (posters.isEmpty()) return
    Box(modifier.clipToBounds().testTag("sign_in_posters")) {
        Row(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .offset(x = start)
                .graphicsLayer { rotationZ = 5f; alpha = 0.8f },
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            rises.forEachIndexed { column, rise ->
                Column(Modifier.offset(y = -rise), verticalArrangement = Arrangement.spacedBy(gap)) {
                    repeat(3) { NamingPoster(posters[(column * 3 + it) % posters.size], width) }
                }
            }
        }
        Box(Modifier.matchParentSize().background(fade()))
    }
}
