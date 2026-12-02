package com.sway.app.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SwitchRight
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sway.app.model.InputEvent
import com.sway.app.ui.screens.ControlMode
import com.sway.app.ui.screens.ViewFitMode
import com.sway.app.ui.theme.SurfaceCard
import com.sway.app.ui.theme.SurfaceCardBorder
import com.sway.app.ui.theme.SurfaceDark
import com.sway.app.ui.theme.TextMuted
import com.sway.app.ui.theme.TextPrimary
import com.sway.app.ui.theme.TextSecondary

/**
 * Shared 3-mode switcher (`Screen` · `Pad` · `CLI`) used across headers so switching modes feels
 * instant and consistent anywhere in the session.
 */
@Composable
fun ModeSwitcherPill(
    currentMode: ControlMode,
    onSelectMode: (ControlMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceDark)
            .border(1.dp, SurfaceCardBorder, RoundedCornerShape(10.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ModeSegment("Screen", Icons.Default.Tv, currentMode == ControlMode.TRACKPAD) {
            onSelectMode(ControlMode.TRACKPAD)
        }
        ModeSegment("Pad", Icons.Default.Gamepad, currentMode == ControlMode.DECK) {
            onSelectMode(ControlMode.DECK)
        }
        ModeSegment("CLI", Icons.Default.Terminal, currentMode == ControlMode.TERMINAL) {
            onSelectMode(ControlMode.TERMINAL)
        }
    }
}

@Composable
private fun ModeSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (selected) Color.White else Color.Transparent,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) Color.Black else TextSecondary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.Black else TextSecondary
            )
        }
    }
}

/**
 * Single organized 3-tab bottom sheet (`Quick` · `Display` · `Settings`) consolidating all host
 * toggles, shortcuts, display sizing, tuning sliders, and disconnect actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ControlCenterSheet(
    controlMode: ControlMode,
    isVerticalPc: Boolean,
    isPrivacyEnabled: Boolean,
    viewFitMode: ViewFitMode,
    currentResMode: Byte,
    currentQuality: Int,
    sensitivity: Float,
    scrollSpeed: Float,
    hapticsEnabled: Boolean,
    isSpeakerAudioEnabled: Boolean,
    monitorCount: Int,
    onSelectMode: (ControlMode) -> Unit,
    onToggleVerticalPc: () -> Unit,
    onTogglePrivacyCurtain: (Boolean) -> Unit,
    onChangeFitMode: (ViewFitMode) -> Unit,
    onChangeResMode: (Byte) -> Unit,
    onChangeQuality: (Int) -> Unit,
    onChangeSensitivity: (Float) -> Unit,
    onChangeScrollSpeed: (Float) -> Unit,
    onHapticsToggle: (Boolean) -> Unit,
    onToggleSpeakerAudio: (Boolean) -> Unit,
    onToggleOrientation: () -> Unit,
    onSwitchMonitor: () -> Unit,
    onSendInput: (InputEvent) -> Unit,
    onDismiss: () -> Unit,
    onDisconnect: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Quick, 1: Display, 2: Settings

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceDark,
        tonalElevation = 10.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(TextMuted.copy(alpha = 0.5f))
                    .align(Alignment.CenterHorizontally)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tools & Controls",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMuted)
                }
            }

            // 3-Tab Segmented Header (Quick · Display · Settings)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceCard)
                    .border(1.dp, SurfaceCardBorder, RoundedCornerShape(12.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Quick", "Display", "Settings").forEachIndexed { idx, title ->
                    val active = selectedTab == idx
                    Surface(
                        onClick = { selectedTab = idx },
                        color = if (active) Color.White else Color.Transparent,
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = title,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) Color.Black else TextSecondary
                            )
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> { // ==================== QUICK TAB ====================
                    SectionLabel("MODE")
                    ModeSwitcherPill(
                        currentMode = controlMode,
                        onSelectMode = {
                            onSelectMode(it)
                            onDismiss()
                        },
                        modifier = Modifier.align(Alignment.Start)
                    )

                    SectionLabel("HOST CONTROLS")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ToggleTile(
                            modifier = Modifier.weight(1f),
                            title = "Hide Screen",
                            subtitle = if (isPrivacyEnabled) "Black Curtain ON" else "Visible",
                            icon = if (isPrivacyEnabled) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            isActive = isPrivacyEnabled,
                            onToggle = { onTogglePrivacyCurtain(!isPrivacyEnabled) }
                        )
                        ToggleTile(
                            modifier = Modifier.weight(1f),
                            title = "PC Audio",
                            subtitle = if (isSpeakerAudioEnabled) "Streaming ON" else "Muted",
                            icon = if (isSpeakerAudioEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            isActive = isSpeakerAudioEnabled,
                            onToggle = { onToggleSpeakerAudio(!isSpeakerAudioEnabled) }
                        )
                    }

                    // Paste Clipboard CTA
                    Surface(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = clipboard?.primaryClip
                            val text = if (clip != null && clip.itemCount > 0) {
                                clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
                            } else ""
                            if (text.isNotEmpty()) {
                                onSendInput(InputEvent.ClipboardSync(text))
                                Toast.makeText(context, "Sent clipboard to PC", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Phone clipboard is empty", Toast.LENGTH_SHORT).show()
                            }
                            onDismiss()
                        },
                        color = SurfaceCard,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SurfaceCardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Paste Phone Clipboard to PC", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }

                    SectionLabel("SHORTCUTS")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ToolChip("Desktop", Icons.Default.DesktopWindows, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.SHOW_DESKTOP))
                        }
                        ToolChip("Alt+Tab", Icons.Default.SwitchRight, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.ALT_TAB))
                        }
                        ToolChip("Close App", Icons.Default.Close, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.CLOSE_WINDOW))
                        }
                        ToolChip("Task Mgr", Icons.Default.Build, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.TASK_MANAGER))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ToolChip("Vol -", Icons.AutoMirrored.Filled.VolumeDown, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.VOLUME_DOWN))
                        }
                        ToolChip("Mute", Icons.AutoMirrored.Filled.VolumeMute, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.VOLUME_MUTE))
                        }
                        ToolChip("Vol +", Icons.AutoMirrored.Filled.VolumeUp, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.VOLUME_UP))
                        }
                        ToolChip("Lock PC", Icons.Default.Lock, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.LOCK))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ActionRowChip("Rotate App", Icons.Default.ScreenRotation, Modifier.weight(1f)) {
                            onToggleOrientation()
                            onDismiss()
                        }
                        ActionRowChip("Display (${monitorCount}x)", Icons.Default.DesktopWindows, Modifier.weight(1f)) {
                            onSwitchMonitor()
                        }
                    }
                }

                1 -> { // ==================== DISPLAY TAB ====================
                    SectionLabel("STREAM QUALITY")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OptionChip("Saver", currentQuality == InputEvent.SetQuality.DATA_SAVER.toInt(), Modifier.weight(1f)) {
                            onChangeQuality(InputEvent.SetQuality.DATA_SAVER.toInt())
                        }
                        OptionChip("Turbo", currentQuality == InputEvent.SetQuality.TURBO.toInt(), Modifier.weight(1f)) {
                            onChangeQuality(InputEvent.SetQuality.TURBO.toInt())
                        }
                        OptionChip("Balanced", currentQuality == InputEvent.SetQuality.BALANCED.toInt(), Modifier.weight(1f)) {
                            onChangeQuality(InputEvent.SetQuality.BALANCED.toInt())
                        }
                        OptionChip("HD", currentQuality == InputEvent.SetQuality.NATIVE.toInt(), Modifier.weight(1f)) {
                            onChangeQuality(InputEvent.SetQuality.NATIVE.toInt())
                        }
                    }

                    SectionLabel("SCREEN FIT")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FitModeButton("Fit", Icons.Default.AspectRatio, viewFitMode == ViewFitMode.FIT, Modifier.weight(1f)) {
                            onChangeFitMode(ViewFitMode.FIT)
                        }
                        FitModeButton("Fill", Icons.Default.Fullscreen, viewFitMode == ViewFitMode.FILL, Modifier.weight(1f)) {
                            onChangeFitMode(ViewFitMode.FILL)
                        }
                        FitModeButton("Rotate 90°", Icons.Default.Rotate90DegreesCw, viewFitMode == ViewFitMode.ROTATE_90, Modifier.weight(1f)) {
                            onChangeFitMode(ViewFitMode.ROTATE_90)
                        }
                    }

                    SectionLabel("PC RESOLUTION & ORIENTATION")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OptionChip("Native", currentResMode == InputEvent.ChangeResolution.DEFAULT && !isVerticalPc, Modifier.weight(1f)) {
                            onChangeResMode(InputEvent.ChangeResolution.DEFAULT)
                        }
                        OptionChip("720p", currentResMode == InputEvent.ChangeResolution.MOBILE_720P, Modifier.weight(1f)) {
                            onChangeResMode(InputEvent.ChangeResolution.MOBILE_720P)
                        }
                        OptionChip("900p", currentResMode == InputEvent.ChangeResolution.BALANCED_900P, Modifier.weight(1f)) {
                            onChangeResMode(InputEvent.ChangeResolution.BALANCED_900P)
                        }
                        OptionChip("1080p", currentResMode == InputEvent.ChangeResolution.DESKTOP_1080P, Modifier.weight(1f)) {
                            onChangeResMode(InputEvent.ChangeResolution.DESKTOP_1080P)
                        }
                    }
                    ToggleTile(
                        modifier = Modifier.fillMaxWidth(),
                        title = "Vertical PC Mode (1080×1920)",
                        subtitle = if (isVerticalPc) "Portrait desktop active" else "Standard landscape desktop",
                        icon = Icons.Default.ScreenRotation,
                        isActive = isVerticalPc,
                        onToggle = {
                            onToggleVerticalPc()
                            onDismiss()
                        }
                    )
                }

                else -> { // ==================== SETTINGS TAB ====================
                    SectionLabel("TRACKPAD & INPUT")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceCard)
                            .border(1.dp, SurfaceCardBorder, RoundedCornerShape(12.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Pointer Sensitivity", fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text(String.format(java.util.Locale.US, "%.1fx", sensitivity), fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = sensitivity,
                                onValueChange = onChangeSensitivity,
                                valueRange = 0.5f..3.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = Color.White,
                                    inactiveTrackColor = SurfaceDark
                                )
                            )
                        }

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Scroll Speed", fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text(String.format(java.util.Locale.US, "%.1fx", scrollSpeed), fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = scrollSpeed,
                                onValueChange = onChangeScrollSpeed,
                                valueRange = 0.5f..3.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = Color.White,
                                    inactiveTrackColor = SurfaceDark
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Haptic Feedback", fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text("Tactile vibration on clicks & keys", fontSize = 11.sp, color = TextSecondary)
                            }
                            Switch(
                                checked = hapticsEnabled,
                                onCheckedChange = onHapticsToggle,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.Black,
                                    checkedTrackColor = Color.White,
                                    uncheckedThumbColor = TextMuted,
                                    uncheckedTrackColor = SurfaceDark
                                )
                            )
                        }
                    }
                }
            }

            // Consistent Disconnect Button
            Surface(
                onClick = onDisconnect,
                color = Color(0xFF1A1111),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color(0xFF4D2323)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(13.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.PowerSettingsNew, contentDescription = null, tint = Color(0xFFFF7B72), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("End Sway Session", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF7B72))
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = TextSecondary,
        letterSpacing = 0.8.sp
    )
}

@Composable
private fun ToggleTile(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    icon: ImageVector,
    isActive: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        onClick = onToggle,
        color = if (isActive) Color.White else SurfaceCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (isActive) Color.White else SurfaceCardBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isActive) Color.Black else Color.White,
                modifier = Modifier.size(19.dp)
            )
            Column {
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isActive) Color.Black else Color.White
                )
                Text(
                    text = subtitle,
                    fontSize = 10.sp,
                    color = if (isActive) Color(0xFF333333) else TextSecondary
                )
            }
        }
    }
}

@Composable
private fun FitModeButton(
    title: String,
    icon: ImageVector,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (isSelected) Color.White else SurfaceCard,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (isSelected) Color.White else SurfaceCardBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (isSelected) Color.Black else Color.White, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (isSelected) Color.Black else Color.White)
        }
    }
}

@Composable
private fun OptionChip(
    title: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (isSelected) Color.White else SurfaceCard,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (isSelected) Color.White else SurfaceCardBorder),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.padding(vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) Color.Black else TextSecondary
            )
        }
    }
}

@Composable
private fun ToolChip(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = SurfaceCard,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, SurfaceCardBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            Text(title, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = Color.White)
        }
    }
}

@Composable
private fun ActionRowChip(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = SurfaceCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, SurfaceCardBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
    }
}
