package com.sway.app.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sway.app.model.InputEvent
import com.sway.app.terminal.TerminalEmulator
import com.sway.app.terminal.TerminalLine
import com.sway.app.ui.theme.SurfaceCard
import com.sway.app.ui.theme.SurfaceCardBorder
import com.sway.app.ui.theme.SurfaceDark
import com.sway.app.ui.theme.TextMuted
import com.sway.app.ui.theme.TextSecondary
import com.sway.app.webrtc.RtcConnectionState
import com.sway.app.webrtc.WebRtcManager
import kotlinx.coroutines.launch

@Composable
fun TerminalSurface(
    webRtcManager: WebRtcManager,
    rtcState: RtcConnectionState,
    hapticsEnabled: Boolean,
    onSwitchToStream: () -> Unit,
    onDisconnect: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val liveRtt by webRtcManager.rttMs.collectAsState()

    var activeShell by remember { mutableStateOf(InputEvent.TerminalStart.SHELL_WSL) }
    var restartEpoch by remember { mutableIntStateOf(0) }
    var fontSizeSp by remember { mutableFloatStateOf(12f) }
    var ctrlSticky by remember { mutableStateOf(false) }

    val emulator = remember { TerminalEmulator(initialCols = 80, initialRows = 24) }
    var snapshot by remember { mutableStateOf(emulator.snapshot()) }

    var measuredCols by remember { mutableIntStateOf(80) }
    var measuredRows by remember { mutableIntStateOf(24) }
    var lastStartedKey by remember { mutableStateOf<Triple<Boolean, Byte, Int>?>(null) }
    var lastSentCols by remember { mutableIntStateOf(80) }
    var lastSentRows by remember { mutableIntStateOf(24) }

    val baseBuffer = "  "
    var inputBuffer by remember {
        mutableStateOf(TextFieldValue(baseBuffer, TextRange(baseBuffer.length)))
    }

    fun sendBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        webRtcManager.sendInput(InputEvent.TerminalInput(bytes))
    }

    fun sendKeyText(text: String) {
        sendBytes(text.toByteArray(Charsets.UTF_8))
    }

    fun sendControlChar(ch: Char): Boolean {
        val code = when (ch) {
            in 'a'..'z' -> ch.code - 'a'.code + 1
            in 'A'..'Z' -> ch.code - 'A'.code + 1
            '@', ' ' -> 0
            '[' -> 27
            '\\' -> 28
            ']' -> 29
            '^' -> 30
            '_' -> 31
            else -> return false
        }
        sendBytes(byteArrayOf(code.toByte()))
        return true
    }

    fun tapHaptic() {
        if (hapticsEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // Collect real-time PTY stdout frames from SignalingClient -> WebRtcManager
    LaunchedEffect(webRtcManager) {
        webRtcManager.terminalOutput.collect { chunk ->
            emulator.feed(chunk)
            snapshot = emulator.snapshot()
        }
    }

    val isConnected = rtcState is RtcConnectionState.Connected

    // Start (or restart on reconnect / shell pill switch) headless ConPTY shell on host
    LaunchedEffect(isConnected, activeShell, restartEpoch) {
        if (!isConnected) {
            lastStartedKey = null
            return@LaunchedEffect
        }
        val key = Triple(true, activeShell, restartEpoch)
        if (lastStartedKey != key) {
            lastStartedKey = key
            emulator.clear()
            emulator.resize(measuredCols, measuredRows)
            snapshot = emulator.snapshot()
            lastSentCols = measuredCols
            lastSentRows = measuredRows
            webRtcManager.sendInput(InputEvent.TerminalStart(activeShell, measuredCols, measuredRows))
        }
    }

    // Sync terminal dimensions dynamically (e.g., soft keyboard open/close or font resize)
    LaunchedEffect(isConnected, measuredCols, measuredRows) {
        if (!isConnected || lastStartedKey == null) return@LaunchedEffect
        if (measuredCols != lastSentCols || measuredRows != lastSentRows) {
            lastSentCols = measuredCols
            lastSentRows = measuredRows
            emulator.resize(measuredCols, measuredRows)
            snapshot = emulator.snapshot()
            webRtcManager.sendInput(InputEvent.TerminalResize(measuredCols, measuredRows))
        }
    }

    val isNearBottom by remember {
        derivedStateOf {
            val total = snapshot.lines.size
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total <= 1 || lastVisible >= total - 3
        }
    }

    LaunchedEffect(snapshot.version) {
        val target = (snapshot.lines.size - 1).coerceAtLeast(0)
        if (target > 0 && isNearBottom) {
            listState.scrollToItem(target)
        }
    }

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val monoStyle = remember(fontSizeSp) {
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.28f).sp
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0A))
            .systemBarsPadding()
            .imePadding()
    ) {
        // ==================== TOP STEALTH TERMINAL BAR ====================
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                    text = if (isConnected) "HIDDEN · ${liveRtt}ms" else "OFFLINE",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            // Shell Switcher Pills (WSL / PS / CMD)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ShellPill("WSL", activeShell == InputEvent.TerminalStart.SHELL_WSL) {
                    tapHaptic()
                    if (activeShell == InputEvent.TerminalStart.SHELL_WSL) {
                        restartEpoch++
                    } else {
                        activeShell = InputEvent.TerminalStart.SHELL_WSL
                    }
                }
                ShellPill("PS", activeShell == InputEvent.TerminalStart.SHELL_POWERSHELL) {
                    tapHaptic()
                    if (activeShell == InputEvent.TerminalStart.SHELL_POWERSHELL) {
                        restartEpoch++
                    } else {
                        activeShell = InputEvent.TerminalStart.SHELL_POWERSHELL
                    }
                }
                ShellPill("CMD", activeShell == InputEvent.TerminalStart.SHELL_CMD) {
                    tapHaptic()
                    if (activeShell == InputEvent.TerminalStart.SHELL_CMD) {
                        restartEpoch++
                    } else {
                        activeShell = InputEvent.TerminalStart.SHELL_CMD
                    }
                }
            }

            // Font +/-, Paste, Stream View, Disconnect
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "A-",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary,
                    modifier = Modifier
                        .clickable { fontSizeSp = (fontSizeSp - 1f).coerceAtLeast(9f) }
                        .padding(horizontal = 5.dp, vertical = 4.dp)
                )
                Text(
                    text = "A+",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary,
                    modifier = Modifier
                        .clickable { fontSizeSp = (fontSizeSp + 1f).coerceAtMost(18f) }
                        .padding(horizontal = 5.dp, vertical = 4.dp)
                )
                IconButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clip = clipboard?.primaryClip
                        val text = if (clip != null && clip.itemCount > 0) {
                            clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
                        } else ""
                        if (text.isNotEmpty()) {
                            sendKeyText(text.replace("\r\n", "\r").replace("\n", "\r"))
                        } else {
                            Toast.makeText(context, "Clipboard empty", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.size(30.dp),
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = "Paste", modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = onSwitchToStream,
                    modifier = Modifier.size(30.dp),
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
                ) {
                    Icon(Icons.Default.Tv, contentDescription = "Show Screen Stream", modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = onDisconnect,
                    modifier = Modifier.size(30.dp),
                    colors = IconButtonDefaults.iconButtonColors(contentColor = Color(0xFFFF7B72))
                ) {
                    Icon(Icons.Default.PowerSettingsNew, contentDescription = "Disconnect", modifier = Modifier.size(16.dp))
                }
            }
        }

        // ==================== TERMINAL VIEWPORT ====================
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    focusRequester.requestFocus()
                    keyboardController?.show()
                }
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            val charMetrics = remember(fontSizeSp) {
                textMeasurer.measure("M", style = monoStyle).size
            }
            val cw = charMetrics.width.coerceAtLeast(1)
            val lh = charMetrics.height.coerceAtLeast(1)
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }

            val nextCols = (widthPx / cw).toInt().coerceIn(32, 240)
            val nextRows = (heightPx / lh).toInt().coerceIn(8, 80)
            LaunchedEffect(nextCols, nextRows) {
                measuredCols = nextCols
                measuredRows = nextRows
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                itemsIndexed(snapshot.lines) { idx, line ->
                    val cursorCol = if (idx == snapshot.cursorLineIndex) snapshot.cursorCol else -1
                    Text(
                        text = buildLineAnnotatedString(line, cursorCol),
                        style = monoStyle,
                        softWrap = false
                    )
                }
            }

            // Reconnect prompt when WebSocket/Relay link drops
            if (!isConnected) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp),
                    color = SurfaceDark.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SurfaceCardBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Reconnecting to host...",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Button(
                            onClick = { webRtcManager.reconnect() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Retry", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Scroll-to-bottom pill when scrolled up in history
            if (!isNearBottom && snapshot.lines.isNotEmpty()) {
                Surface(
                    onClick = {
                        scope.launch {
                            listState.scrollToItem((snapshot.lines.size - 1).coerceAtLeast(0))
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                    color = SurfaceCard.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SurfaceCardBorder)
                ) {
                    Text(
                        text = "↓ Bottom",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Hidden real-time IME + hardware keyboard input bridge
        BasicTextField(
            value = inputBuffer,
            onValueChange = { newValue ->
                val newText = newValue.text
                var commonPrefix = 0
                val minLen = minOf(baseBuffer.length, newText.length)
                while (commonPrefix < minLen && baseBuffer[commonPrefix] == newText[commonPrefix]) {
                    commonPrefix++
                }
                val deleted = baseBuffer.length - commonPrefix
                val added = if (newText.length > commonPrefix) newText.substring(commonPrefix) else ""

                if (deleted > 0) {
                    sendBytes(ByteArray(deleted) { 0x7F.toByte() })
                }
                if (added.isNotEmpty()) {
                    if (ctrlSticky && added.length == 1) {
                        val c = added[0]
                        if (!sendControlChar(c)) {
                            sendKeyText(added.replace('\n', '\r'))
                        }
                        ctrlSticky = false
                    } else {
                        ctrlSticky = false
                        sendKeyText(added.replace('\n', '\r'))
                    }
                }
                inputBuffer = TextFieldValue(baseBuffer, TextRange(baseBuffer.length))
            },
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                capitalization = KeyboardCapitalization.None,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Send
            ),
            keyboardActions = KeyboardActions(
                onSend = {
                    ctrlSticky = false
                    sendBytes(byteArrayOf('\r'.code.toByte()))
                }
            ),
            modifier = Modifier
                .size(1.dp)
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.Enter, Key.NumPadEnter -> {
                            sendBytes(byteArrayOf(0x0D))
                            true
                        }
                        Key.Backspace -> {
                            sendBytes(byteArrayOf(0x7F))
                            true
                        }
                        Key.Tab -> {
                            sendBytes(byteArrayOf(0x09))
                            true
                        }
                        Key.Escape -> {
                            sendBytes(byteArrayOf(0x1B))
                            true
                        }
                        Key.DirectionUp -> {
                            sendKeyText("\u001B[A")
                            true
                        }
                        Key.DirectionDown -> {
                            sendKeyText("\u001B[B")
                            true
                        }
                        Key.DirectionRight -> {
                            sendKeyText("\u001B[C")
                            true
                        }
                        Key.DirectionLeft -> {
                            sendKeyText("\u001B[D")
                            true
                        }
                        else -> false
                    }
                }
        )

        // ==================== QUICK TERMINAL ACCESSORY KEY STRIP ====================
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TermKeyChip("ESC", false) { tapHaptic(); sendBytes(byteArrayOf(0x1B)) }
            TermKeyChip("TAB", false) { tapHaptic(); sendBytes(byteArrayOf(0x09)) }
            TermKeyChip("CTRL", ctrlSticky) { tapHaptic(); ctrlSticky = !ctrlSticky }
            TermKeyChip("^C", false) { tapHaptic(); ctrlSticky = false; sendBytes(byteArrayOf(0x03)) }
            TermKeyChip("^D", false) { tapHaptic(); ctrlSticky = false; sendBytes(byteArrayOf(0x04)) }
            TermKeyChip("^Z", false) { tapHaptic(); ctrlSticky = false; sendBytes(byteArrayOf(0x1A)) }
            TermKeyChip("^L", false) { tapHaptic(); ctrlSticky = false; sendBytes(byteArrayOf(0x0C)) }
            TermKeyChip("↑", false) { tapHaptic(); sendKeyText("\u001B[A") }
            TermKeyChip("↓", false) { tapHaptic(); sendKeyText("\u001B[B") }
            TermKeyChip("←", false) { tapHaptic(); sendKeyText("\u001B[D") }
            TermKeyChip("→", false) { tapHaptic(); sendKeyText("\u001B[C") }
            TermKeyChip("|", false) { tapHaptic(); sendKeyText("|") }
            TermKeyChip("/", false) { tapHaptic(); sendKeyText("/") }
            TermKeyChip("~", false) { tapHaptic(); sendKeyText("~") }
            TermKeyChip("-", false) { tapHaptic(); sendKeyText("-") }
            TermKeyChip("_", false) { tapHaptic(); sendKeyText("_") }
            TermKeyChip("HOME", false) { tapHaptic(); sendKeyText("\u001B[H") }
            TermKeyChip("END", false) { tapHaptic(); sendKeyText("\u001B[F") }
            Surface(
                onClick = {
                    tapHaptic()
                    focusRequester.requestFocus()
                    keyboardController?.show()
                },
                color = SurfaceCard,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, SurfaceCardBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Keyboard, contentDescription = "Keyboard", tint = Color.White, modifier = Modifier.size(13.dp))
                    Text("KB", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun buildLineAnnotatedString(line: TerminalLine, cursorCol: Int): AnnotatedString {
    return buildAnnotatedString {
        var col = 0
        for (span in line.spans) {
            val fg = if (span.inverse) Color(0xFF0A0A0A) else Color(0xFF000000L or (span.fgRgb.toLong() and 0xFFFFFFL))
            val bg = if (span.inverse) Color(0xFFE6EDF3) else Color.Transparent
            val weight = if (span.bold) FontWeight.Bold else FontWeight.Normal

            for (ch in span.text) {
                val isCursor = col == cursorCol
                pushStyle(
                    SpanStyle(
                        color = if (isCursor) Color(0xFF0A0A0A) else fg,
                        background = if (isCursor) Color(0xFFE6EDF3) else bg,
                        fontWeight = weight
                    )
                )
                append(ch)
                pop()
                col++
            }
        }
        if (cursorCol >= col) {
            while (col < cursorCol) {
                append(' ')
                col++
            }
            pushStyle(SpanStyle(color = Color(0xFF0A0A0A), background = Color(0xFFE6EDF3)))
            append(' ')
            pop()
        }
    }
}

@Composable
private fun ShellPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (selected) Color.White else SurfaceCard,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, if (selected) Color.White else SurfaceCardBorder)
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color.Black else TextMuted,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun TermKeyChip(label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (active) Color.White else SurfaceCard,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, if (active) Color.White else SurfaceCardBorder)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) Color.Black else Color.White,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
        )
    }
}
