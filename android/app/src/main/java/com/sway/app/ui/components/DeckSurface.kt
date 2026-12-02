package com.sway.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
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
import androidx.compose.material.icons.filled.ViewSidebar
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sway.app.model.InputEvent
import com.sway.app.ui.screens.ControlMode
import com.sway.app.ui.theme.BackgroundDark
import com.sway.app.ui.theme.SurfaceCard
import com.sway.app.ui.theme.SurfaceCardBorder
import com.sway.app.ui.theme.SurfaceDark
import com.sway.app.ui.theme.TextSecondary

/**
 * Clean 1ms trackpad + compact macro pad (`Media` · `Window` · `Edit`) with zero video overhead.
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
            .background(BackgroundDark)
            .systemBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Unified Clean Header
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
                    colors = IconButtonDefaults.iconButtonColors(containerColor = SurfaceDark)
                ) {
                    Icon(Icons.Default.Keyboard, contentDescription = "Keyboard", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onOpenTools,
                    modifier = Modifier.size(34.dp),
                    colors = IconButtonDefaults.iconButtonColors(containerColor = SurfaceDark)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = "Tools", tint = Color.White, modifier = Modifier.size(18.dp))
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
                color = if (isDragLocked) Color.White else SurfaceCard,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (isDragLocked) Color.White else SurfaceCardBorder),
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
                        color = if (isDragLocked) Color.Black else TextSecondary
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
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceDark)
                .border(1.dp, SurfaceCardBorder, RoundedCornerShape(10.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            categories.forEachIndexed { index, cat ->
                val isSelected = selectedCategory == index
                Surface(
                    onClick = { selectedCategory = index },
                    color = if (isSelected) Color.White else Color.Transparent,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = cat,
                            color = if (isSelected) Color.Black else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Compact 2-Row Macro Grid
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceDark)
                .border(1.dp, SurfaceCardBorder, RoundedCornerShape(12.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when (selectedCategory) {
                0 -> { // Media
                    DeckRow {
                        DeckToolButton("Play/Pause", Icons.Default.PlayArrow) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.MEDIA_PLAY_PAUSE))
                        }
                        DeckToolButton("Prev", Icons.Default.SkipPrevious) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.MEDIA_PREV))
                        }
                        DeckToolButton("Next", Icons.Default.SkipNext) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.MEDIA_NEXT))
                        }
                    }
                    DeckRow {
                        DeckToolButton("Vol -", Icons.AutoMirrored.Filled.VolumeDown) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.VOLUME_DOWN))
                        }
                        DeckToolButton("Mute", Icons.AutoMirrored.Filled.VolumeMute) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.VOLUME_MUTE))
                        }
                        DeckToolButton("Vol +", Icons.AutoMirrored.Filled.VolumeUp) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.VOLUME_UP))
                        }
                    }
                }
                1 -> { // Window
                    DeckRow {
                        DeckToolButton("Alt+Tab", Icons.Default.SwitchRight) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.ALT_TAB))
                        }
                        DeckToolButton("Desktop", Icons.Default.DesktopWindows) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.SHOW_DESKTOP))
                        }
                        DeckToolButton("Task View", Icons.Default.Layers) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.WIN_TAB))
                        }
                    }
                    DeckRow {
                        DeckToolButton("Snap Left", Icons.Default.ViewSidebar) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.SNAP_LEFT))
                        }
                        DeckToolButton("Snap Right", Icons.Default.ViewSidebar) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.SNAP_RIGHT))
                        }
                        DeckToolButton("Close", Icons.Default.Close) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.CLOSE_WINDOW))
                        }
                    }
                }
                else -> { // Edit
                    DeckRow {
                        DeckToolButton("Copy", Icons.Default.ContentCopy) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.EDIT_COPY))
                        }
                        DeckToolButton("Paste", Icons.Default.ContentPaste) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.EDIT_PASTE))
                        }
                        DeckToolButton("Cut", Icons.Default.ContentCut) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.EDIT_CUT))
                        }
                    }
                    DeckRow {
                        DeckToolButton("Undo", Icons.AutoMirrored.Filled.Undo) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.EDIT_UNDO))
                        }
                        DeckToolButton("Redo", Icons.AutoMirrored.Filled.Redo) {
                            onInputEvent(InputEvent.SystemCommand(InputEvent.SystemCommand.EDIT_REDO))
                        }
                        DeckToolButton("Enter", Icons.AutoMirrored.Filled.KeyboardReturn) {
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
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = SurfaceCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, SurfaceCardBorder),
        modifier = Modifier.weight(1f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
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
    var isPressed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive || isPressed) Color.White else SurfaceCard)
            .border(1.dp, if (isActive || isPressed) Color.White else SurfaceCardBorder, RoundedCornerShape(10.dp))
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
            color = if (isActive || isPressed) Color.Black else Color.White,
            letterSpacing = 0.5.sp
        )
    }
}
