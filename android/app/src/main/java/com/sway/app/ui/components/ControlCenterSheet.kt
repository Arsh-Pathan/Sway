package com.sway.app.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.LightMode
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
import com.sway.app.ui.theme.SwayTheme

/**
 * Shared 3-mode segmented switcher (`Screen` · `Pad` · `CLI`) themed for Light & Dark modes.
 */
@Composable
fun ModeSwitcherPill(
    currentMode: ControlMode,
    onSelectMode: (ControlMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = SwayTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceVariant)
            .border(1.dp, colors.cardBorder, RoundedCornerShape(14.dp))
            .padding(3.dp),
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
    val colors = SwayTheme.colors
    Surface(
        onClick = onClick,
        color = if (selected) colors.primary else Color.Transparent,
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) colors.onPrimary else colors.textSecondary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) colors.onPrimary else colors.textSecondary
            )
        }
    }
}

/**
 * Unified 3-tab Tools & Controls sheet (`Quick` · `Display` · `Settings`) with soft pastel icon
 * badges and Light/Dark Appearance switcher.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ControlCenterSheet(
    controlMode: ControlMode,
    isDarkTheme: Boolean,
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
    onSetDarkTheme: (Boolean) -> Unit,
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
    val colors = SwayTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Quick, 1: Display, 2: Settings

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.textMuted.copy(alpha = 0.35f))
                    .align(Alignment.CenterHorizontally)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tools & Controls",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = colors.textMuted)
                }
            }

            // 3-Tab Segmented Selector (Quick · Display · Settings)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceVariant)
                    .border(1.dp, colors.cardBorder, RoundedCornerShape(14.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Quick", "Display", "Settings").forEachIndexed { idx, title ->
                    val active = selectedTab == idx
                    Surface(
                        onClick = { selectedTab = idx },
                        color = if (active) colors.primary else Color.Transparent,
                        shape = RoundedCornerShape(11.dp),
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
                                color = if (active) colors.onPrimary else colors.textSecondary
                            )
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> { // ==================== QUICK TAB ====================
                    SectionLabel("SWITCH MODE")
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PastelToggleTile(
                            modifier = Modifier.weight(1f),
                            title = "Hide Screen",
                            subtitle = if (isPrivacyEnabled) "Curtain Active" else "Screen Visible",
                            icon = if (isPrivacyEnabled) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            badgeBg = colors.tintPurple,
                            badgeTint = colors.tintPurpleIcon,
                            isActive = isPrivacyEnabled,
                            onToggle = { onTogglePrivacyCurtain(!isPrivacyEnabled) }
                        )
                        PastelToggleTile(
                            modifier = Modifier.weight(1f),
                            title = "PC Audio",
                            subtitle = if (isSpeakerAudioEnabled) "Streaming ON" else "Muted",
                            icon = if (isSpeakerAudioEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            badgeBg = colors.tintMint,
                            badgeTint = colors.tintMintIcon,
                            isActive = isSpeakerAudioEnabled,
                            onToggle = { onToggleSpeakerAudio(!isSpeakerAudioEnabled) }
                        )
                    }

                    // Paste Clipboard Card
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
                        color = colors.card,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, colors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(colors.tintAmber),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.ContentPaste, contentDescription = null, tint = colors.tintAmberIcon, modifier = Modifier.size(17.dp))
                            }
                            Column {
                                Text("Paste Clipboard to PC", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                                Text("Send copied phone text straight to Windows", fontSize = 11.sp, color = colors.textMuted)
                            }
                        }
                    }

                    SectionLabel("SHORTCUTS")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PastelToolChip("Desktop", Icons.Default.DesktopWindows, colors.tintBlue, colors.tintBlueIcon, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.SHOW_DESKTOP))
                        }
                        PastelToolChip("Alt+Tab", Icons.Default.SwitchRight, colors.tintBlue, colors.tintBlueIcon, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.ALT_TAB))
                        }
                        PastelToolChip("Close", Icons.Default.Close, colors.tintRose, colors.tintRoseIcon, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.CLOSE_WINDOW))
                        }
                        PastelToolChip("Task Mgr", Icons.Default.Build, colors.tintPurple, colors.tintPurpleIcon, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.TASK_MANAGER))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PastelToolChip("Vol -", Icons.AutoMirrored.Filled.VolumeDown, colors.tintMint, colors.tintMintIcon, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.VOLUME_DOWN))
                        }
                        PastelToolChip("Mute", Icons.AutoMirrored.Filled.VolumeMute, colors.tintAmber, colors.tintAmberIcon, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.VOLUME_MUTE))
                        }
                        PastelToolChip("Vol +", Icons.AutoMirrored.Filled.VolumeUp, colors.tintMint, colors.tintMintIcon, Modifier.weight(1f)) {
                            onSendInput(InputEvent.SystemCommand(InputEvent.SystemCommand.VOLUME_UP))
                        }
                        PastelToolChip("Lock PC", Icons.Default.Lock, colors.tintRose, colors.tintRoseIcon, Modifier.weight(1f)) {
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
                    PastelToggleTile(
                        modifier = Modifier.fillMaxWidth(),
                        title = "Vertical PC Mode (1080×1920)",
                        subtitle = if (isVerticalPc) "Portrait desktop active" else "Standard landscape desktop",
                        icon = Icons.Default.ScreenRotation,
                        badgeBg = colors.tintBlue,
                        badgeTint = colors.tintBlueIcon,
                        isActive = isVerticalPc,
                        onToggle = {
                            onToggleVerticalPc()
                            onDismiss()
                        }
                    )
                }

                else -> { // ==================== SETTINGS TAB ====================
                    SectionLabel("APPEARANCE")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceVariant)
                            .border(1.dp, colors.cardBorder, RoundedCornerShape(14.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ThemeOptionPill("Light", Icons.Default.LightMode, !isDarkTheme, Modifier.weight(1f)) {
                            onSetDarkTheme(false)
                        }
                        ThemeOptionPill("Dark", Icons.Default.DarkMode, isDarkTheme, Modifier.weight(1f)) {
                            onSetDarkTheme(true)
                        }
                    }

                    SectionLabel("TRACKPAD & INPUT")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.card)
                            .border(1.dp, colors.cardBorder, RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Pointer Sensitivity", fontSize = 12.sp, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                                Text(String.format(java.util.Locale.US, "%.1fx", sensitivity), fontSize = 12.sp, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = sensitivity,
                                onValueChange = onChangeSensitivity,
                                valueRange = 0.4f..2.5f,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.primary,
                                    activeTrackColor = colors.primary,
                                    inactiveTrackColor = colors.surfaceVariant
                                )
                            )
                        }

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Scroll Speed", fontSize = 12.sp, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                                Text(String.format(java.util.Locale.US, "%.1fx", scrollSpeed), fontSize = 12.sp, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = scrollSpeed,
                                onValueChange = onChangeScrollSpeed,
                                valueRange = 0.5f..3.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.primary,
                                    activeTrackColor = colors.primary,
                                    inactiveTrackColor = colors.surfaceVariant
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Haptic Feedback", fontSize = 12.sp, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                                Text("Subtle click & key vibration", fontSize = 11.sp, color = colors.textMuted)
                            }
                            Switch(
                                checked = hapticsEnabled,
                                onCheckedChange = onHapticsToggle,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = colors.onPrimary,
                                    checkedTrackColor = colors.primary,
                                    uncheckedThumbColor = colors.textMuted,
                                    uncheckedTrackColor = colors.surfaceVariant
                                )
                            )
                        }
                    }
                }
            }

            // Disconnect CTA
            Surface(
                onClick = onDisconnect,
                color = colors.dangerBg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.dangerBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(13.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.PowerSettingsNew, contentDescription = null, tint = colors.dangerText, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("End Sway Session", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.dangerText)
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
        }
    }
}

@Composable
private fun ThemeOptionPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = SwayTheme.colors
    Surface(
        onClick = onClick,
        color = if (selected) colors.primary else Color.Transparent,
        shape = RoundedCornerShape(11.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) colors.onPrimary else colors.textSecondary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (selected) colors.onPrimary else colors.textSecondary)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = SwayTheme.colors.textMuted,
        letterSpacing = 0.8.sp
    )
}

@Composable
private fun PastelToggleTile(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    icon: ImageVector,
    badgeBg: Color,
    badgeTint: Color,
    isActive: Boolean,
    onToggle: () -> Unit
) {
    val colors = SwayTheme.colors
    Surface(
        onClick = onToggle,
        color = if (isActive) colors.primary else colors.card,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, if (isActive) colors.primary else colors.cardBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isActive) colors.onPrimary.copy(alpha = 0.16f) else badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isActive) colors.onPrimary else badgeTint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column {
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isActive) colors.onPrimary else colors.textPrimary
                )
                Text(
                    text = subtitle,
                    fontSize = 10.sp,
                    color = if (isActive) colors.onPrimary.copy(alpha = 0.78f) else colors.textMuted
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
    val colors = SwayTheme.colors
    Surface(
        onClick = onClick,
        color = if (isSelected) colors.primary else colors.card,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (isSelected) colors.primary else colors.cardBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (isSelected) colors.onPrimary else colors.textPrimary, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (isSelected) colors.onPrimary else colors.textPrimary)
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
    val colors = SwayTheme.colors
    Surface(
        onClick = onClick,
        color = if (isSelected) colors.primary else colors.card,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (isSelected) colors.primary else colors.cardBorder),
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
                color = if (isSelected) colors.onPrimary else colors.textSecondary
            )
        }
    }
}

@Composable
private fun PastelToolChip(
    title: String,
    icon: ImageVector,
    badgeBg: Color,
    badgeTint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = SwayTheme.colors
    Surface(
        onClick = onClick,
        color = colors.card,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp),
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
                Icon(icon, contentDescription = null, tint = badgeTint, modifier = Modifier.size(15.dp))
            }
            Text(title, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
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
    val colors = SwayTheme.colors
    Surface(
        onClick = onClick,
        color = colors.card,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
        }
    }
}
