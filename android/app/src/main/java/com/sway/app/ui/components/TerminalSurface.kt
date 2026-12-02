package com.sway.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.sway.app.model.InputEvent
import com.sway.app.terminal.TerminalEmulator
import com.sway.app.ui.theme.SurfaceCard
import com.sway.app.ui.theme.SurfaceCardBorder
import com.sway.app.ui.theme.SurfaceDark
import com.sway.app.ui.theme.TextMuted
import com.sway.app.webrtc.RtcConnectionState
import com.sway.app.webrtc.WebRtcManager

@Composable
fun TerminalSurface(
    webRtcManager: WebRtcManager,
    rtcState: RtcConnectionState,
    hapticsEnabled: Boolean,
    onSwitchToScreen: () -> Unit,
    onOpenTools: () -> Unit,
    onDisconnect: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val liveRtt by webRtcManager.rttMs.collectAsState()

    var activeShell by remember { mutableStateOf(InputEvent.TerminalStart.SHELL_WSL) }
    var restartEpoch by remember { mutableIntStateOf(0) }
    var fontSizeSp by remember { mutableFloatStateOf(13f) }
    var ctrlSticky by remember { mutableStateOf(false) }
    var altSticky by remember { mutableStateOf(false) }
    var showLongPressActions by remember { mutableStateOf(false) }

    val emulator = remember { TerminalEmulator(initialCols = 80, initialRows = 24) }
    var terminalViewRef by remember { mutableStateOf<TermuxTerminalView?>(null) }

    var measuredCols by remember { mutableIntStateOf(0) }
    var measuredRows by remember { mutableIntStateOf(0) }
    var lastStartedKey by remember { mutableStateOf<Triple<Boolean, Byte, Int>?>(null) }
    var lastSentCols by remember { mutableIntStateOf(0) }
    var lastSentRows by remember { mutableIntStateOf(0) }

    val isConnected = rtcState is RtcConnectionState.Connected

    fun sendBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        terminalViewRef?.scrollToBottom()
        webRtcManager.sendInput(InputEvent.TerminalInput(bytes))
    }

    fun sendText(text: String) {
        sendBytes(text.toByteArray(Charsets.UTF_8))
    }

    fun pasteClipboard() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip
        val text = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
        } else ""
        if (text.isNotEmpty()) {
            sendText(text.replace("\r\n", "\r").replace("\n", "\r"))
        } else {
            Toast.makeText(context, "Clipboard empty", Toast.LENGTH_SHORT).show()
        }
    }

    fun copyRecentText() {
        val text = emulator.getRecentPlainText(120)
        if (text.isNotEmpty()) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Sway CLI Output", text))
            Toast.makeText(context, "Copied terminal output", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Terminal empty", Toast.LENGTH_SHORT).show()
        }
    }

    fun tapHaptic() {
        if (hapticsEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // Stream incoming ConPTY ANSI chunks directly into the native View with zero Compose recomposition.
    LaunchedEffect(webRtcManager) {
        webRtcManager.terminalOutput.collect { chunk ->
            emulator.feed(chunk)
            terminalViewRef?.updateSnapshot(emulator.snapshot())
        }
    }

    // Start shell once the Termux canvas knows exact (cols, rows) and connection is live.
    LaunchedEffect(isConnected, activeShell, restartEpoch, measuredCols, measuredRows) {
        if (!isConnected) {
            lastStartedKey = null
            return@LaunchedEffect
        }
        if (measuredCols <= 0 || measuredRows <= 0) return@LaunchedEffect

        val key = Triple(true, activeShell, restartEpoch)
        if (lastStartedKey != key) {
            lastStartedKey = key
            emulator.clear()
            emulator.resize(measuredCols, measuredRows)
            terminalViewRef?.updateSnapshot(emulator.snapshot())
            lastSentCols = measuredCols
            lastSentRows = measuredRows
            webRtcManager.sendInput(InputEvent.TerminalStart(activeShell, measuredCols, measuredRows))
            terminalViewRef?.post { terminalViewRef?.showKeyboard() }
        } else if (measuredCols != lastSentCols || measuredRows != lastSentRows) {
            lastSentCols = measuredCols
            lastSentRows = measuredRows
            emulator.resize(measuredCols, measuredRows)
            terminalViewRef?.updateSnapshot(emulator.snapshot())
            webRtcManager.sendInput(InputEvent.TerminalResize(measuredCols, measuredRows))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .systemBarsPadding()
            .imePadding()
    ) {
        // ==================== TERMUX TOP BAR ====================
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0B0B0B))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Hidden-screen & latency pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isConnected) Color(0xFF3FB950) else Color(0xFFD29922))
                )
                Icon(
                    Icons.Default.VisibilityOff,
                    contentDescription = "Screen Hidden",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (isConnected) "${liveRtt}ms" else "OFFLINE",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = Color.White
                )
            }

            // Shell tabs (WSL / PS / CMD)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ShellTab("WSL", activeShell == InputEvent.TerminalStart.SHELL_WSL) {
                    tapHaptic()
                    if (activeShell == InputEvent.TerminalStart.SHELL_WSL) restartEpoch++
                    else activeShell = InputEvent.TerminalStart.SHELL_WSL
                }
                ShellTab("PS", activeShell == InputEvent.TerminalStart.SHELL_POWERSHELL) {
                    tapHaptic()
                    if (activeShell == InputEvent.TerminalStart.SHELL_POWERSHELL) restartEpoch++
                    else activeShell = InputEvent.TerminalStart.SHELL_POWERSHELL
                }
                ShellTab("CMD", activeShell == InputEvent.TerminalStart.SHELL_CMD) {
                    tapHaptic()
                    if (activeShell == InputEvent.TerminalStart.SHELL_CMD) restartEpoch++
                    else activeShell = InputEvent.TerminalStart.SHELL_CMD
                }
            }

            // Screen mode return, Keyboard, Tools, Exit
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = { terminalViewRef?.showKeyboard() },
                    modifier = Modifier.size(30.dp),
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
                ) {
                    Icon(Icons.Default.Keyboard, contentDescription = "Keyboard", modifier = Modifier.size(16.dp))
                }
                Surface(
                    onClick = onSwitchToScreen,
                    color = SurfaceCard,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, SurfaceCardBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Default.Tv, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                        Text("Screen", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
                IconButton(
                    onClick = onOpenTools,
                    modifier = Modifier.size(30.dp),
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = "Tools", modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = onDisconnect,
                    modifier = Modifier.size(30.dp),
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color(0xFFFF7B72))
                ) {
                    Icon(Icons.Default.PowerSettingsNew, contentDescription = "Disconnect", modifier = Modifier.size(15.dp))
                }
            }
        }
        HorizontalDivider(color = Color(0xFF1F1F1F), thickness = 1.dp)

        // ==================== FULL-SCREEN TERMUX CANVAS ====================
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    TermuxTerminalView(ctx).apply {
                        setTerminalFontSizeSp(fontSizeSp)
                        onSendBytes = { sendBytes(it) }
                        onGridSizeChanged = { c, r ->
                            measuredCols = c
                            measuredRows = r
                        }
                        onFontSizeChanged = { fontSizeSp = it }
                        consumeCtrl = {
                            val was = ctrlSticky
                            if (was) ctrlSticky = false
                            was
                        }
                        consumeAlt = {
                            val was = altSticky
                            if (was) altSticky = false
                            was
                        }
                        onLongPressMenu = { showLongPressActions = true }
                        updateSnapshot(emulator.snapshot())
                        terminalViewRef = this
                    }
                },
                update = { view ->
                    terminalViewRef = view
                    view.setTerminalFontSizeSp(fontSizeSp)
                }
            )

            // Reconnect banner when link drops
            if (!isConnected) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp),
                    color = SurfaceDark.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SurfaceCardBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Reconnecting...",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Button(
                            onClick = { webRtcManager.reconnect() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(26.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.Black, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Retry", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Termux-style quick Copy / Paste / Restart bar on long-press
            if (showLongPressActions) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(12.dp),
                    color = SurfaceDark,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TermuxMenuBtn("Copy", Icons.Default.ContentCopy) {
                            copyRecentText()
                            showLongPressActions = false
                        }
                        TermuxMenuBtn("Paste", Icons.Default.ContentPaste) {
                            pasteClipboard()
                            showLongPressActions = false
                        }
                        TermuxMenuBtn("Restart", Icons.Default.Refresh) {
                            restartEpoch++
                            showLongPressActions = false
                        }
                        Text(
                            text = "Dismiss",
                            fontSize = 11.sp,
                            color = TextMuted,
                            modifier = Modifier
                                .clickable { showLongPressActions = false }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // ==================== AUTHENTIC 2-ROW TERMUX EXTRA KEYS ====================
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF111111))
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ExtraKey("ESC", Modifier.weight(1f)) { tapHaptic(); sendBytes(byteArrayOf(0x1B)) }
                ExtraKey("^C", Modifier.weight(1f)) { tapHaptic(); ctrlSticky = false; sendBytes(byteArrayOf(0x03)) }
                ExtraKey("/", Modifier.weight(1f)) { tapHaptic(); sendText("/") }
                ExtraKey("-", Modifier.weight(1f)) { tapHaptic(); sendText("-") }
                ExtraKey("HOME", Modifier.weight(1f)) { tapHaptic(); sendText("\u001B[H") }
                ExtraKey("↑", Modifier.weight(1f)) { tapHaptic(); sendText("\u001B[A") }
                ExtraKey("END", Modifier.weight(1f)) { tapHaptic(); sendText("\u001B[F") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ExtraKey("TAB", Modifier.weight(1f)) { tapHaptic(); sendBytes(byteArrayOf(0x09)) }
                ExtraKey("CTRL", Modifier.weight(1f), active = ctrlSticky) { tapHaptic(); ctrlSticky = !ctrlSticky }
                ExtraKey("ALT", Modifier.weight(1f), active = altSticky) { tapHaptic(); altSticky = !altSticky }
                ExtraKey("~", Modifier.weight(1f)) { tapHaptic(); sendText("~") }
                ExtraKey("←", Modifier.weight(1f)) { tapHaptic(); sendText("\u001B[D") }
                ExtraKey("↓", Modifier.weight(1f)) { tapHaptic(); sendText("\u001B[B") }
                ExtraKey("→", Modifier.weight(1f)) { tapHaptic(); sendText("\u001B[C") }
            }
        }
    }
}

@Composable
private fun ShellTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (selected) Color.White else Color.Transparent,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, if (selected) Color.White else SurfaceCardBorder)
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = if (selected) Color.Black else TextMuted,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ExtraKey(
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) Color.White else Color(0xFF1D1D1D))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = if (active) Color.Black else Color.White
        )
    }
}

@Composable
private fun TermuxMenuBtn(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = SurfaceCard,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, SurfaceCardBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(14.dp))
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
    }
}
