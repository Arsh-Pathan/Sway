package com.sway.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SwitchRight
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sway.app.model.InputEvent
import com.sway.app.ui.screens.ControlMode
import com.sway.app.ui.theme.SwayTheme

/**
 * Clean 1ms trackpad + compact pastel macro pad (`Media` · `Window` · `Edit`) themed for both
 * Light & Dark modes.
 */
@Composable
fun DeckSurface(
    modifier: Modifier = Modifier,
    sensitivity: Float = 1.0f,
    scrollSpeed: Float = 1.0f,
    hapticsEnabled: Boolean = true,
    onInputEvent: (InputEvent) -> Unit,
    onSelectMode: (ControlMode) -> Unit,
    onOpenKeyboard: () -> Unit,
    onOpenTools: () -> Unit
) {
    val colors = SwayTheme.colors
    var selectedCategory by remember { mutableIntStateOf(0) }
    var isDragLocked by remember { mutableStateOf(false) }
    val categories = listOf("Media", "Window", "Edit")

    DisposableEffect(Unit) {
        onDispose {
            if (isDragLocked) {
                onInputEvent(InputEvent.MouseUp(InputEvent.MouseDown.BUTTON_LEFT))
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .systemBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Unified Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ModeSwitcherPill(
                currentMode = ControlMode.DECK,
                onSelectMode = onSelectMode
            )

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = onOpenKeyboard,
                    modifier = Modifier.size(34.dp),
                    colors = IconButtonDefaults.iconButtonColors(containerColor = colors.surface)
                ) {
                    Icon(Icons.Default.Keyboard, contentDescription = "Keyboard", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onOpenTools,
                    modifier = Modifier.size(34.dp),
                    colors = IconButtonDefaults.iconButtonColors(containerColor = colors.surface)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = "Tools", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Responsive Zero-Video Trackpad
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.5f)
        ) {
            TrackpadSurface(
                modifier = Modifier.fillMaxSize(),
                sensitivity = sensitivity,
                scrollSpeed = scrollSpeed,
                hapticsEnabled = hapticsEnabled,
                isDeckMode = true,
                isDragLocked = isDragLocked,
                onUnlockDrag = { isDragLocked = false },
                onInputEvent = onInputEvent
            )
        }

        // Physical Mouse Buttons + Drag Lock
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MouseButton(
                modifier = Modifier.weight(1.4f),
                label = "LEFT",
                isActive = isDragLocked,
                onDown = {
                    if (!isDragLocked) {
                        onInputEvent(InputEvent.MouseDown(InputEvent.MouseDown.BUTTON_LEFT))
                    }
                },
                onUp = {
                    if (!isDragLocked) {
                        onInputEvent(InputEvent.MouseUp(InputEvent.MouseDown.BUTTON_LEFT))
                    }
                }
            )

            Surface(
                onClick = {
                    isDragLocked = !isDragLocked
                    if (isDragLocked) {
                        onInputEvent(InputEvent.MouseDown(InputEvent.MouseDown.BUTTON_LEFT))
                    } else {
                        onInputEvent(InputEvent.MouseUp(InputEvent.MouseDown.BUTTON_LEFT))
                    }
                },
                color = if (isDragLocked) colors.primary else colors.card,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (isDragLocked) colors.primary else colors.cardBorder),
                modifier = Modifier.weight(1.1f)
            ) {
                Box(
                    modifier = Modifier.padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (isDragLocked) "DRAG ON" else "DRAG",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDragLocked) colors.onPrimary else colors.textSecondary
                    )
                }
            }

            MouseButton(
                modifier = Modifier.weight(0.8f),
                label = "MID",
                onDown = { onInputEvent(InputEvent.MouseDown(InputEvent.MouseDown.BUTTON_MIDDLE)) },
                onUp = { onInputEvent(InputEvent.MouseUp(InputEvent.MouseDown.BUTTON_MIDDLE)) }
            )

            MouseButton(
                modifier = Modifier.weight(1.3f),
                label = "RIGHT",
                onDown = { onInputEvent(InputEvent.MouseDown(InputEvent.MouseDown.BUTTON_RIGHT)) },
                onUp = { onInputEvent(InputEvent.MouseUp(InputEvent.MouseDown.BUTTON_RIGHT)) }
            )
        }

        // Clean 3-Category Segmented Macro Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceVariant)
                .border(1.dp, colors.cardBorder, RoundedCornerShape(14.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            categories.forEachIndexed { index, cat ->
                val isSelected = selectedCategory == index
                Surface(
                    onClick = { selectedCategory = index },
                    color = if (isSelected) colors.primary else Color.Transparent,
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = cat,
                            color = if (isSelected) colors.onPrimary else colors.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Pastel-Tinted 2-Row Macro Grid
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surface)
                .border(1.dp, colors.cardBorder, RoundedCornerShape(18.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when (selectedCategory) {
                0 -> { // Media (Mint tint)
                    DeckRow {
                        DeckToolButton("Play/Pause", Icons.Default.PlayArrow, colors.tintMint, colors.tintMintIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.MEDIA_PLAY_PAUSE))
                        }
                        DeckToolButton("Prev", Icons.Default.SkipPrevious, colors.tintMint, colors.tintMintIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.MEDIA_PREV))
                        }
                        DeckToolButton("Next", Icons.Default.SkipNext, colors.tintMint, colors.tintMintIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.MEDIA_NEXT))
                        }
                    }
                    DeckRow {
                        DeckToolButton("Vol -", Icons.AutoMirrored.Filled.VolumeDown, colors.tintMint, colors.tintMintIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.VOLUME_DOWN))
                        }
                        DeckToolButton("Mute", Icons.AutoMirrored.Filled.VolumeMute, colors.tintAmber, colors.tintAmberIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.VOLUME_MUTE))
                        }
                        DeckToolButton("Vol +", Icons.AutoMirrored.Filled.VolumeUp, colors.tintMint, colors.tintMintIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.VOLUME_UP))
                        }
                    }
                }
                1 -> { // Window (Blue tint)
                    DeckRow {
                        DeckToolButton("Alt+Tab", Icons.Default.SwitchRight, colors.tintBlue, colors.tintBlueIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.ALT_TAB))
                        }
                        DeckToolButton("Desktop", Icons.Default.DesktopWindows, colors.tintBlue, colors.tintBlueIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.SHOW_DESKTOP))
                        }
                        DeckToolButton("Task View", Icons.Default.Layers, colors.tintBlue, colors.tintBlueIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.WIN_TAB))
                        }
                    }
                    DeckRow {
                        DeckToolButton("Snap Left", Icons.AutoMirrored.Filled.ViewSidebar, colors.tintBlue, colors.tintBlueIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.SNAP_LEFT))
                        }
                        DeckToolButton("Snap Right", Icons.AutoMirrored.Filled.ViewSidebar, colors.tintBlue, colors.tintBlueIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.SNAP_RIGHT))
                        }
                        DeckToolButton("Close", Icons.Default.Close, colors.tintRose, colors.tintRoseIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.CLOSE_WINDOW))
                        }
                    }
                }
                else -> { // Edit (Purple tint)
                    DeckRow {
                        DeckToolButton("Copy", Icons.Default.ContentCopy, colors.tintPurple, colors.tintPurpleIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.EDIT_COPY))
                        }
                        DeckToolButton("Paste", Icons.Default.ContentPaste, colors.tintPurple, colors.tintPurpleIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.EDIT_PASTE))
                        }
                        DeckToolButton("Cut", Icons.Default.ContentCut, colors.tintPurple, colors.tintPurpleIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.EDIT_CUT))
                        }
                    }
                    DeckRow {
                        DeckToolButton("Undo", Icons.AutoMirrored.Filled.Undo, colors.tintPurple, colors.tintPurpleIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.EDIT_UNDO))
                        }
                        DeckToolButton("Redo", Icons.AutoMirrored.Filled.Redo, colors.tintPurple, colors.tintPurpleIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.EDIT_REDO))
                        }
                        DeckToolButton("Enter", Icons.AutoMirrored.Filled.KeyboardReturn, colors.tintPurple, colors.tintPurpleIcon) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.KEY_ENTER))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeckRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

@Composable
private fun RowScope.DeckToolButton(
    label: String,
    icon: ImageVector,
    badgeBg: Color,
    badgeTint: Color,
    onClick: () -> Unit
) {
    val colors = SwayTheme.colors
    Surface(
        onClick = onClick,
        color = colors.card,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier.weight(1f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = badgeTint, modifier = Modifier.size(16.dp))
            }
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary, maxLines = 1)
        }
    }
}

@Composable
fun MouseButton(
    modifier: Modifier = Modifier,
    label: String,
    isActive: Boolean = false,
    onDown: () -> Unit,
    onUp: () -> Unit
) {
    val colors = SwayTheme.colors
    var isPressed by remember { mutableStateOf(false) }
    val active = isActive || isPressed
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) colors.primary else colors.card)
            .border(1.dp, if (active) colors.primary else colors.cardBorder, RoundedCornerShape(14.dp))
            .pointerInput(isActive) {
                awaitEachGesture {
                    awaitFirstDown()
                    isPressed = true
                    onDown()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            var anyPressed = false
                            for (i in event.changes.indices) {
                                if (event.changes[i].pressed) {
                                    anyPressed = true
                                    break
                                }
                            }
                            if (!anyPressed) break
                        }
                    } finally {
                        if (isPressed) {
                            isPressed = false
                            onUp()
                        }
                    }
                }
            }
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) colors.onPrimary else colors.textPrimary,
            letterSpacing = 0.5.sp
        )
    }
}
