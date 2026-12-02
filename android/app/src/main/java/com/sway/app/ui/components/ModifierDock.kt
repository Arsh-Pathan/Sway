package com.sway.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sway.app.model.InputEvent
import com.sway.app.ui.theme.SwayTheme

const val VK_BACK: Short = 0x08
const val VK_TAB: Short = 0x09
const val VK_RETURN: Short = 0x0D
const val VK_ESCAPE: Short = 0x1B
const val VK_LEFT: Short = 0x25
const val VK_UP: Short = 0x26
const val VK_RIGHT: Short = 0x27
const val VK_DOWN: Short = 0x28

@Composable
fun ModifierDock(
    modifier: Modifier = Modifier,
    ctrlActive: Boolean = false,
    altActive: Boolean = false,
    shiftActive: Boolean = false,
    winActive: Boolean = false,
    onToggleCtrl: () -> Unit = {},
    onToggleAlt: () -> Unit = {},
    onToggleShift: () -> Unit = {},
    onToggleWin: () -> Unit = {},
    onClearModifiers: () -> Unit = {},
    onInputEvent: (InputEvent) -> Unit
) {
    val colors = SwayTheme.colors

    fun calculateModifierMask(): Byte {
        var mask = 0
        if (ctrlActive) mask = mask or 0x01
        if (shiftActive) mask = mask or 0x02
        if (altActive) mask = mask or 0x04
        if (winActive) mask = mask or 0x08
        return mask.toByte()
    }

    fun sendKeyPress(vkey: Short) {
        val mask = calculateModifierMask()
        onInputEvent(InputEvent.KeyDown(vkey, mask))
        onInputEvent(InputEvent.KeyUp(vkey))
        if (mask.toInt() != 0) {
            onClearModifiers()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .border(1.dp, colors.cardBorder, RoundedCornerShape(18.dp))
            .padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            ModifierKeyButton("CTRL", ctrlActive, Modifier.weight(1f), onToggleCtrl)
            ModifierKeyButton("ALT", altActive, Modifier.weight(1f), onToggleAlt)
            ModifierKeyButton("SHIFT", shiftActive, Modifier.weight(1f), onToggleShift)
            ModifierKeyButton("WIN", winActive, Modifier.weight(1f), onToggleWin)
            ActionKeyButton("ESC", Modifier.weight(1f)) { sendKeyPress(VK_ESCAPE) }
            ActionKeyButton("TAB", Modifier.weight(1f)) { sendKeyPress(VK_TAB) }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            ActionKeyButton("ENTER", Modifier.weight(1.3f)) { sendKeyPress(VK_RETURN) }
            ActionKeyButton("BKSP", Modifier.weight(1.2f)) { sendKeyPress(VK_BACK) }
            DockIconButton(Icons.AutoMirrored.Filled.ArrowBack, Modifier.weight(1f)) { sendKeyPress(VK_LEFT) }
            DockIconButton(Icons.Default.ArrowUpward, Modifier.weight(1f)) { sendKeyPress(VK_UP) }
            DockIconButton(Icons.Default.ArrowDownward, Modifier.weight(1f)) { sendKeyPress(VK_DOWN) }
            DockIconButton(Icons.AutoMirrored.Filled.ArrowForward, Modifier.weight(1f)) { sendKeyPress(VK_RIGHT) }
        }
    }
}

@Composable
fun ModifierKeyButton(
    label: String,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = SwayTheme.colors
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive) colors.keyActive else colors.surfaceVariant)
            .border(1.dp, if (isActive) colors.primary else colors.cardBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (isActive) colors.onPrimary else colors.textPrimary
        )
    }
}

@Composable
fun ActionKeyButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = SwayTheme.colors
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.card)
            .border(1.dp, colors.cardBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary
        )
    }
}

@Composable
private fun DockIconButton(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = SwayTheme.colors
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.card)
            .border(1.dp, colors.cardBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.textPrimary,
            modifier = Modifier.size(17.dp)
        )
    }
}
