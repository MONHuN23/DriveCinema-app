package com.drivecinema.app.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.LifecycleStartEffect
import com.drivecinema.app.core.local.DuplicateReview
import com.drivecinema.app.core.model.DriveFolder
import com.drivecinema.app.core.network.FolderValidationResult
import com.drivecinema.app.ui.navigation.Screen

/**
 * The sign-in and setup screens' state (Task M.3, a step toward F-08: moved out of `MainActivity`). The activity's
 * sign-in, folder and duplicate-review flows write it; [SetupEntry] reads it.
 */
class SetupUiState {
    /** This week's popular posters behind the sign-in; empty offline or without a TMDB key. */
    val signInPosters = mutableStateOf<List<String>>(emptyList())
    /** The TV's code while its sign-in screen shows. */
    val tvPairingCode = mutableStateOf<TvPairingCode?>(null)
    val isAuthLoading = mutableStateOf(false)
    val authErrorMessage = mutableStateOf<String?>(null)

    val driveFolders = mutableStateOf<List<DriveFolder>>(emptyList())
    val isFolderLoading = mutableStateOf(false)
    val isFolderValidating = mutableStateOf(false)
    val folderErrorMessage = mutableStateOf<String?>(null)
    /** The folder picker was opened from the Account dialog to switch the library (not the first-run choice). */
    val isSwitchingLibrary = mutableStateOf(false)

    val duplicateReviews = mutableStateOf<List<DuplicateReview>>(emptyList())
}

/** What the sign-in and setup screens ask of the activity. */
class SetupActions(
    val signIn: () -> Unit,
    /** The TV shows a new code and listens for the phone; [stopPairing] ends it. */
    val startPairing: () -> Unit,
    val stopPairing: () -> Unit,
    val popularPosters: suspend () -> List<String>,
    /** The Help Center's home. */
    val openGuide: () -> Unit,
    /** One Help Center topic (Task P.4): the folder picker's guide link opens "Set up your folders". */
    val openHelpTopic: (id: String) -> Unit,
    val chooseFolder: (DriveFolder) -> Unit,
    /** What is inside a folder, shown beside it in the picker; null when Drive couldn't say. */
    val lookInside: suspend (DriveFolder) -> FolderValidationResult?,
    val reloadFolders: () -> Unit,
    val signOut: () -> Unit,
    val cancelLibrarySwitch: () -> Unit,
    /** The library folder in use, marked in the picker while switching. */
    val currentFolderId: () -> String?,
    val confirmSameTitle: (sourceKey: String, itemId: String) -> Unit,
    val keepSeparate: (sourceKey: String) -> Unit,
    val back: () -> Unit
)

/** The sign-in or setup [screen] of the back stack. */
@Composable
fun SetupEntry(screen: Screen, state: SetupUiState, actions: SetupActions, isTv: Boolean) {
    when (screen) {
        Screen.SignIn -> {
            LaunchedEffect(Unit) {
                if (state.signInPosters.value.isEmpty()) state.signInPosters.value = actions.popularPosters()
            }
            if (isTv) {
                // The TV listens only while its code is on the screen.
                LifecycleStartEffect(Unit) {
                    actions.startPairing()
                    onStopOrDispose { actions.stopPairing() }
                }
                TvSignInScreen(
                    code = state.tvPairingCode.value,
                    onNewCode = actions.startPairing,
                    onOpenGuideClick = actions.openGuide,
                    errorMessage = state.authErrorMessage.value,
                    posters = state.signInPosters.value
                )
            } else {
                PhoneSignInScreen(
                    isLoading = state.isAuthLoading.value,
                    onSignInClick = actions.signIn,
                    onOpenGuideClick = actions.openGuide,
                    errorMessage = state.authErrorMessage.value,
                    posters = state.signInPosters.value
                )
            }
        }

        Screen.FolderPicker -> {
            val switching = state.isSwitchingLibrary.value
            if (switching) {
                // Back cancels the switch (and its folder listing), not just the screen.
                BackHandler(onBack = actions.cancelLibrarySwitch)
            }
            FolderPickerScreen(
                folders = state.driveFolders.value,
                isLoading = state.isFolderLoading.value,
                isValidating = state.isFolderValidating.value,
                errorMessage = state.folderErrorMessage.value,
                onFolderSelected = actions.chooseFolder,
                lookInside = actions.lookInside,
                onRefreshClick = actions.reloadFolders,
                onSignOutClick = actions.signOut,
                currentFolderId = if (switching) actions.currentFolderId() else null,
                busyMessage = if (switching) "Indexing library folder..." else null,
                onCancelClick = if (switching) actions.cancelLibrarySwitch else null,
                onOpenGuideClick = { actions.openHelpTopic(SetupGuideContent.FOLDERS) }
            )
        }

        Screen.Duplicates -> DuplicatesScreen(
            reviews = state.duplicateReviews.value,
            onSameTitle = actions.confirmSameTitle,
            onKeepSeparate = actions.keepSeparate,
            onBackClick = actions.back
        )

        else -> Unit
    }
}
