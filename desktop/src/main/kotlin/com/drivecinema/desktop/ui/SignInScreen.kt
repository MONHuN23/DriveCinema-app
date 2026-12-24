package com.drivecinema.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.ui.design.DcBannerKind
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.desktop.auth.SignInUiState
import com.drivecinema.desktop.ui.design.DesktopBanner
import com.drivecinema.desktop.ui.design.DesktopButton

/** The PC's sign-in (FEAT-012): beside this week's popular [posters], or on a plain dark screen without them. */
@Composable
fun SignInScreen(
    state: SignInUiState,
    onSignIn: () -> Unit,
    onCancel: () -> Unit,
    onPreviewLayout: () -> Unit,
    /** Shown when no system keyring is available and the sign-in is kept in a private file. */
    storageNotice: String? = null,
    onOpenGuide: () -> Unit = {},
    posters: List<String> = emptyList()
) {
    Row(Modifier.fillMaxSize().background(DesktopColors.Background), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.widthIn(max = 580.dp).verticalScroll(rememberScrollState()).padding(horizontal = 72.dp, vertical = 48.dp)) {
            Wordmark(52.sp)
            Text(
                "Direct streaming from your Google Drive",
                style = DesktopType.lead.copy(fontSize = 22.sp, lineHeight = 30.sp),
                color = DesktopColors.TextPrimary,
                modifier = Modifier.padding(top = 4.dp, bottom = 36.dp)
            )
            when (state) {
                SignInUiState.NotConfigured -> {
                    DesktopBanner(
                        "Google sign-in is not set up for this build. Add GOOGLE_DESKTOP_CLIENT_ID and " +
                            "GOOGLE_DESKTOP_CLIENT_SECRET to local.properties (see DESKTOP.md) and rebuild."
                    )
                    DesktopButton("Preview the layout", onClick = onPreviewLayout, kind = DcButtonKind.Secondary, large = true, modifier = Modifier.padding(top = 16.dp))
                }
                is SignInUiState.Idle -> {
                    state.errorMessage?.let { DesktopBanner(it, kind = DcBannerKind.Error, modifier = Modifier.padding(bottom = 20.dp)) }
                    DesktopButton("Sign in with Google", onClick = onSignIn, icon = DesktopIcons.Person, large = true)
                    Text(
                        "Your browser opens Google's sign-in page. DriveCinema only gets read access to Drive.",
                        style = DesktopType.lead,
                        color = DesktopColors.TextSecondary,
                        modifier = Modifier.padding(top = 18.dp).widthIn(max = 400.dp)
                    )
                    storageNotice?.let { DesktopBanner(it, modifier = Modifier.padding(top = 20.dp)) }
                }
                is SignInUiState.WaitingForBrowser -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(color = DesktopColors.TextPrimary, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text("Finish signing in in your browser…", style = DesktopType.title, color = DesktopColors.TextPrimary)
                    }
                    val url = state.authorizationUrl
                    if (url != null) {
                        Text(
                            if (state.browserOpened) "Browser didn't open? Open this link yourself:"
                            else "Could not open a browser. Open this link yourself:",
                            style = DesktopType.body,
                            color = DesktopColors.TextSecondary,
                            modifier = Modifier.padding(top = 20.dp, bottom = 6.dp)
                        )
                        SelectionContainer { Text(url, color = DesktopColors.Focus, fontSize = 11.sp, maxLines = 3) }
                    }
                    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (url != null) {
                            val clipboard = LocalClipboardManager.current
                            CopyButton(url, { clipboard.setText(AnnotatedString(it)) }, label = "Copy link", what = "the sign-in link", kind = DcButtonKind.Secondary)
                        }
                        DesktopButton("Cancel", onClick = onCancel, kind = DcButtonKind.Tertiary)
                    }
                }
                is SignInUiState.SignedIn -> CircularProgressIndicator(color = DesktopColors.TextPrimary)
            }
            if (state is SignInUiState.Idle) {
                DesktopButton(
                    "How to set up your Drive folders", onClick = onOpenGuide, kind = DcButtonKind.Tertiary, icon = DesktopIcons.HelpOutline,
                    modifier = Modifier.padding(top = 32.dp).offset(x = (-16).dp)
                )
            }
        }
        if (posters.isNotEmpty()) PosterWall(posters, Modifier.weight(1f).fillMaxHeight())
    }
}

/** "Drive" in white, "Cinema" in the brand's red (large text only: 3:1). */
@Composable
internal fun Wordmark(size: TextUnit, modifier: Modifier = Modifier) {
    Text(
        buildAnnotatedString {
            append("Drive")
            withStyle(SpanStyle(DesktopColors.Accent)) { append("Cinema") }
        },
        fontSize = size,
        fontWeight = FontWeight.ExtraBold,
        color = DesktopColors.TextPrimary,
        modifier = modifier.semantics { heading() }
    )
}

/** Slanted columns of posters, as many as a wide window needs, fading into the background on the left. */
@Composable
private fun PosterWall(posters: List<String>, modifier: Modifier) {
    Box(modifier.clipToBounds().testTag("sign_in_posters")) {
        Row(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .offset(x = 20.dp)
                .graphicsLayer { rotationZ = 5f; alpha = 0.75f },
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            listOf(120.dp, 30.dp, 170.dp, 70.dp, 140.dp).forEachIndexed { column, rise ->
                Column(Modifier.offset(y = -rise), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    repeat(4) { NamingPoster(posters[(column * 4 + it) % posters.size], 210.dp) }
                }
            }
        }
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to DesktopColors.Background, 0.4f to Color.Transparent)))
    }
}
