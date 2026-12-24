package com.drivecinema.app.ui.tv.lists

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.drivecinema.app.ui.details.ListMenuActions
import com.drivecinema.app.ui.icons.AppIcons
import com.drivecinema.app.ui.tv.TvMenu
import com.drivecinema.app.ui.tv.TvMenuRow
import com.drivecinema.app.ui.tv.TvReturnFocus
import kotlin.math.roundToInt

/** The list button's key among a page's return focus: Back from the new list's page lands on it. */
internal const val LIST_BUTTON = "button:lists"

/** Whether a page's list menu is open, and its button. */
@Stable
internal class TvListMenuState(private val returnFocus: TvReturnFocus) {
    var isOpen by mutableStateOf(false)
    var place = Rect.Zero
        private set
    private val focus = FocusRequester()

    /** Goes on the button. */
    val button: Modifier = Modifier
        .onGloballyPositioned { place = it.boundsInRoot() }
        .focusProperties { up = FocusRequester.Cancel }
        .focusRequester(focus)
        .then(returnFocus.modifierFor(LIST_BUTTON))

    fun close() {
        runCatching { focus.requestFocus() }
        isOpen = false
    }

    fun leaveToNewList() {
        close()
        returnFocus.opened(LIST_BUTTON)
    }
}

@Composable
internal fun rememberTvListMenuState(returnFocus: TvReturnFocus): TvListMenuState = remember(returnFocus) { TvListMenuState(returnFocus) }

/** The lists, opened from a title's page, with a check on those the title is on. It stays open for the next one. */
@Composable
internal fun TvListMenu(state: TvListMenuState, actions: ListMenuActions) {
    if (!state.isOpen) return
    TvMenu(state::close, Modifier.nextTo(state.place), "Add to list", width = 264.dp) { start ->
        actions.menu.options.forEachIndexed { i, option ->
            key(option.listId) {
                TvMenuRow(
                    option.name, { actions.onSet(option.listId, !option.isOn) },
                    if (i == 0) Modifier.focusRequester(start) else Modifier, selected = option.isOn, role = Role.Checkbox
                )
            }
        }
        TvMenuRow("New list", { state.leaveToNewList(); actions.onNewList("") }, icon = AppIcons.Add)
    }
}

/** Under [button], or over it when there is more room there. */
private fun Modifier.nextTo(button: Rect) = layout { measurable, constraints ->
    val gap = 8.dp.roundToPx()
    val margin = 20.dp.roundToPx()
    val top = button.bottom.roundToInt() + gap
    val roomBelow = constraints.maxHeight - margin - top
    val roomAbove = button.top.roundToInt() - gap - margin
    val menu = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxHeight = maxOf(roomBelow, roomAbove, 0)))
    layout(constraints.maxWidth, constraints.maxHeight) {
        menu.place(button.left.roundToInt(), if (roomBelow >= minOf(menu.height, roomAbove)) top else button.top.roundToInt() - gap - menu.height)
    }
}
