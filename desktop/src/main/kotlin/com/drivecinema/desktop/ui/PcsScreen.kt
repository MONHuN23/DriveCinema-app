package com.drivecinema.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.core.host.DiscoveredHost
import com.drivecinema.app.ui.design.DcButtonKind
import com.drivecinema.app.ui.design.DcTokens
import com.drivecinema.desktop.host.PcEntry
import com.drivecinema.desktop.host.PcsState
import com.drivecinema.desktop.ui.design.DesktopBanner
import com.drivecinema.desktop.ui.design.DesktopButton
import com.drivecinema.desktop.ui.design.DesktopConfirmDialog
import com.drivecinema.desktop.ui.design.DesktopIconTile
import com.drivecinema.desktop.ui.design.DesktopMenuItem
import com.drivecinema.desktop.ui.design.DesktopMoreButton
import com.drivecinema.desktop.ui.design.DesktopStatusLine
import com.drivecinema.desktop.ui.design.desktopFocusRing

class PcsActions(
    val onSearch: () -> Unit = {},
    val onPair: (address: String, pin: String) -> Unit = { _, _ -> },
    val onSetVpnAddress: (hostId: String, address: String) -> Unit = { _, _ -> },
    val onRemove: (hostId: String) -> Unit = {},
    val onCheckNow: () -> Unit = {}
)

/** The pairing code as typed: letters and digits, capitals, at most 6 (as on the phone). */
fun pairingCodeInput(raw: String): String = raw.filter { it.isLetterOrDigit() }.uppercase().take(6)

/** Why Pair can't run yet (it used to try anyway), or null. */
fun pairBlockedReason(address: String, code: String): String? = when {
    address.isBlank() -> "Find the PC, or type its address"
    code.length < 6 -> "Enter all 6 characters of the code"
    else -> null
}

/**
 * Play from another PC (Task I.2, FEAT-011): a card per paired PC with whether it answers and where it is; beside
 * them "Add a PC", which searches the network by itself when the page opens.
 */
@Composable
fun PcsScreen(state: PcsState, actions: PcsActions) {
    var removing by remember { mutableStateOf<PcEntry?>(null) }
    LaunchedEffect(Unit) { actions.onSearch() }
    PageHeader("Play from another PC", "Films on your other computers show up in this library.")
    SettingsColumns(sideWidth = 340.dp, side = { AddPcPanel(state, actions) }) {
        if (state.pcs.isEmpty()) {
            Column(Modifier.fillMaxWidth().dashedBorder(18.dp).padding(32.dp)) {
                Text("No PC paired yet", style = DesktopType.title, color = DesktopColors.TextPrimary)
                Text(
                    "Pair one here, and its films play from it over your home network, without uploading them.",
                    style = DesktopType.body,
                    color = DesktopColors.TextSecondary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.pcs.forEach { pc -> PcCard(pc, actions, onRemove = { removing = pc }) }
        }
    }

    removing?.let { pc ->
        DesktopConfirmDialog(
            title = "Remove ${pc.name}?",
            text = "This computer forgets the PC: its films stop playing from it here (copies on Drive still play). Pair " +
                "again to get them back.",
            confirmLabel = "Remove",
            onConfirm = {
                removing = null
                actions.onRemove(pc.hostId)
            },
            onDismiss = { removing = null }
        )
    }
}

@Composable
private fun PcCard(pc: PcEntry, actions: PcsActions, onRemove: () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var vpn by remember(pc.vpnAddress) { mutableStateOf(pc.vpnAddress.orEmpty()) }
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DesktopIconTile(DesktopIcons.DesktopWindows, 56.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(pc.name, style = DesktopType.title, color = DesktopColors.TextPrimary)
                val status = pc.status ?: "Not checked yet"
                when (pc.isReachable) {
                    true -> DesktopStatusLine(status)
                    false -> DesktopStatusLine(status, DesktopColors.Warning, DesktopColors.Warning)
                    null -> DesktopStatusLine(status, DesktopColors.TextSecondary, DesktopColors.TextTertiary)
                }
            }
            DesktopButton("Check now", actions.onCheckNow, kind = DcButtonKind.Secondary, icon = DesktopIcons.Refresh, small = true)
            DesktopMoreButton(
                pc.name,
                listOf(
                    DesktopMenuItem(if (pc.vpnAddress == null) "Set Tailscale address" else "Change Tailscale address") { editing = true },
                    DesktopMenuItem("Remove", onClick = onRemove)
                )
            )
        }
        if (pc.isReachable == true && (pc.homeAddress != null || pc.vpnAddress != null)) {
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AddressTile("Home address", pc.homeAddress ?: "Not known", Modifier.weight(1f))
                AddressTile("Tailscale address", pc.vpnAddress ?: "Not set", Modifier.weight(1f))
            }
        }
        if (editing) {
            Row(
                Modifier.padding(top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Field(vpn, { vpn = it.trim() }, "Tailscale address (e.g. 100.101.102.103); empty clears it", Modifier.weight(1f))
                DesktopButton("Save", onClick = { actions.onSetVpnAddress(pc.hostId, vpn); editing = false })
                DesktopButton("Cancel", onClick = { editing = false }, kind = DcButtonKind.Tertiary)
            }
        }
    }
}

@Composable
private fun AddressTile(label: String, address: String, modifier: Modifier) {
    Column(modifier.background(DesktopColors.SurfaceRaised, RoundedCornerShape(DcTokens.Radius.CONTROL.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(label, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
        SelectionContainer { Text(address, style = DesktopType.body.copy(fontFamily = FontFamily.Monospace), color = DesktopColors.TextPrimary) }
    }
}

@Composable
private fun AddPcPanel(state: PcsState, actions: PcsActions) {
    var address by remember { mutableStateOf("") }
    var typing by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    // The first PC the search finds is chosen (unless an address was typed already).
    LaunchedEffect(state.discovered) {
        if (address.isBlank() && !typing) state.discovered.firstOrNull()?.let { address = it.address }
    }
    SettingsCard("Add a PC", padding = 24.dp) {
        Text(boldParts("On the other PC open *Folders* and choose *Pair*. The code is there."), style = DesktopType.body, color = DesktopColors.TextSecondary)
        Text("Found on this network", style = DesktopType.label, color = DesktopColors.TextPrimary, modifier = Modifier.padding(top = 20.dp, bottom = 10.dp))
        if (state.isSearching) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(color = DesktopColors.TextSecondary, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Text("Searching…", style = DesktopType.body, color = DesktopColors.TextSecondary)
            }
        } else if (state.discovered.isEmpty()) {
            Text("No PC found yet.", style = DesktopType.body, color = DesktopColors.TextSecondary)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.discovered.forEach { found ->
                FoundPc(found, isChosen = !typing && address == found.address) { typing = false; address = found.address }
            }
        }
        Row(Modifier.padding(top = 8.dp)) {
            DesktopButton("Search again", actions.onSearch, kind = DcButtonKind.Tertiary, small = true, enabled = !state.isSearching)
            DesktopButton("Type an address", { typing = true; address = "" }, kind = DcButtonKind.Tertiary, small = true)
        }
        if (typing) Field(address, { address = it.trim() }, "PC address (e.g. 192.168.1.20)")
        Text("Code", style = DesktopType.label, color = DesktopColors.TextPrimary, modifier = Modifier.padding(top = 16.dp, bottom = 10.dp))
        CodeField(pin) { pin = it }
        state.message?.let { DesktopBanner(it, Modifier.padding(top = 16.dp)) }
        val blocked = pairBlockedReason(address, pin)
        DesktopButton(
            "Pair",
            onClick = { actions.onPair(address, pin) },
            modifier = Modifier.padding(top = 20.dp).fillMaxWidth(),
            enabled = blocked == null,
            loading = state.isPairing,
            large = true
        )
        if (blocked != null) Text(blocked, style = DesktopType.supporting, color = DesktopColors.TextSecondary, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun FoundPc(found: DiscoveredHost, isChosen: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .desktopFocusRing(focused, 12.dp)
            .background(DesktopColors.SurfaceRaised, shape)
            .border(if (isChosen) 2.dp else 1.dp, if (isChosen) DesktopColors.FocusRing else DesktopColors.Outline, shape)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics { selected = isChosen }
            .heightIn(min = 60.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(DesktopIcons.DesktopWindows, contentDescription = null, tint = DesktopColors.TextSecondary, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(found.name, style = DesktopType.label, color = DesktopColors.TextPrimary)
            Text(found.address, style = DesktopType.supporting, color = DesktopColors.TextSecondary)
        }
        if (isChosen) Icon(DesktopIcons.Check, contentDescription = null, tint = DesktopColors.TextPrimary, modifier = Modifier.size(20.dp))
    }
}

/** One text field drawn as six boxes. */
@Composable
private fun CodeField(code: String, onChange: (String) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    BasicTextField(
        code,
        { onChange(pairingCodeInput(it)) },
        singleLine = true,
        interactionSource = interaction,
        modifier = Modifier.semantics { contentDescription = "Code shown on the other PC" },
        decorationBox = { CodeBoxes(code, active = if (focused) code.length.coerceAtMost(5) else null, boxHeight = 54.dp) }
    )
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier.fillMaxWidth()) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(DcTokens.Radius.CONTROL.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = DesktopColors.TextPrimary,
            unfocusedTextColor = DesktopColors.TextPrimary,
            focusedBorderColor = DesktopColors.FocusRing,
            unfocusedBorderColor = DesktopColors.Outline,
            focusedLabelColor = DesktopColors.TextPrimary,
            unfocusedLabelColor = DesktopColors.TextSecondary,
            cursorColor = DesktopColors.TextPrimary
        ),
        modifier = modifier
    )
}
