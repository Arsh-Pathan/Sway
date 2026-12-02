package com.sway.app.ui.components

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sway.app.model.InputEvent
import com.sway.app.ui.theme.SwayTheme
import kotlin.math.abs
import kotlin.math.hypot

@Composable
fun TrackpadSurface(
    modifier: Modifier = Modifier,
    sensitivity: Float = 1.0f,
    scrollSpeed: Float = 1.0f,
    hapticsEnabled: Boolean = true,
    isDeckMode: Boolean = false,
    isInvisible: Boolean = false,
    isDragLocked: Boolean = false,
    rotationQuarterTurns: Int = 0,
    onUnlockDrag: () -> Unit = {},
    onInputEvent: (InputEvent) -> Unit
) {
    val context = LocalContext.current
    val colors = SwayTheme.colors
    val vibrator = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            context.getSystemService(Vibrator::class.java)
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    val latestDragLocked by rememberUpdatedState(isDragLocked)
    val latestRotation by rememberUpdatedState(rotationQuarterTurns)
    val latestOnUnlockDrag by rememberUpdatedState(onUnlockDrag)
    val latestOnInputEvent by rememberUpdatedState(onInputEvent)

    fun triggerHaptic(type: Int) {
        if (!hapticsEnabled || vibrator == null || !vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val effect = when (type) {
                1 -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                2 -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
                else -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            }
            vibrator.vibrate(effect)
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(15)
        }
    }

    Box(
        modifier = (if (isInvisible) {
            modifier
        } else {
            modifier
                .clip(RoundedCornerShape(24.dp))
                .background(colors.trackpadFill)
                .border(
                    width = 1.5.dp,
                    color = if (isDragLocked) colors.primary else colors.trackpadBorder,
                    shape = RoundedCornerShape(24.dp)
                )
        }).pointerInput(sensitivity, scrollSpeed, hapticsEnabled, isDeckMode) {
            var lastTapUpTime = 0L
            var isDragHolding = false
            var accumX = 0f
            var accumY = 0f
            var accumScrollX = 0f
            var accumScrollY = 0f
            var prevFilteredX = 0f
            var prevFilteredY = 0f
            var activePointerId: PointerId? = null
            var multiTouchCooldownUntil = 0L

            val dpDiv = density.coerceAtLeast(1f)
            val moveSlopPx = 6f * dpDiv

            awaitEachGesture {
                val first = awaitFirstDown()
                val startTime = System.currentTimeMillis()
                val timeSinceLastTap = startTime - lastTapUpTime
                prevFilteredX = 0f
                prevFilteredY = 0f
                activePointerId = first.id

                // Double-tap and hold gesture initiates drag-select / window drag
                if (!latestDragLocked && timeSinceLastTap < 320) {
                    isDragHolding = true
                    triggerHaptic(2)
                    latestOnInputEvent(InputEvent.MouseDown(InputEvent.MouseDown.BUTTON_LEFT))
                } else {
                    isDragHolding = false
                }

                var maxPointers = 1
                var hasMoved = false
                var totalDragX = 0f
                var totalDragY = 0f

                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        var pressedCount = 0
                        var p0: androidx.compose.ui.input.pointer.PointerInputChange? = null
                        var p1: androidx.compose.ui.input.pointer.PointerInputChange? = null
                        for (i in event.changes.indices) {
                            val c = event.changes[i]
                            if (c.pressed) {
                                if (pressedCount == 0) p0 = c
                                else if (pressedCount == 1) p1 = c
                                pressedCount++
                            }
                        }
                        if (pressedCount > maxPointers) {
                            maxPointers = pressedCount
                        }

                        if (pressedCount == 0) {
                            val duration = System.currentTimeMillis() - startTime
                            if (isDragHolding) {
                                latestOnInputEvent(InputEvent.MouseUp(InputEvent.MouseDown.BUTTON_LEFT))
                                isDragHolding = false
                                lastTapUpTime = 0L
                            } else if (!hasMoved && duration < 360) {
                                if (maxPointers == 1) {
                                    if (latestDragLocked) {
                                        triggerHaptic(1)
                                        latestOnInputEvent(InputEvent.MouseUp(InputEvent.MouseDown.BUTTON_LEFT))
                                        latestOnUnlockDrag()
                                        lastTapUpTime = 0L
                                    } else {
                                        triggerHaptic(1)
                                        latestOnInputEvent(InputEvent.MouseDown(InputEvent.MouseDown.BUTTON_LEFT))
                                        latestOnInputEvent(InputEvent.MouseUp(InputEvent.MouseDown.BUTTON_LEFT))
                                        lastTapUpTime = System.currentTimeMillis()
                                    }
                                } else if (maxPointers >= 2) {
                                    triggerHaptic(2)
                                    latestOnInputEvent(InputEvent.MouseDown(InputEvent.MouseDown.BUTTON_RIGHT))
                                    latestOnInputEvent(InputEvent.MouseUp(InputEvent.MouseDown.BUTTON_RIGHT))
                                    lastTapUpTime = 0L
                                }
                            } else {
                                lastTapUpTime = 0L
                            }
                            break
                        }

                        if (pressedCount == 1 && p0 != null) {
                            val now = System.currentTimeMillis()
                            // Prevent finger-swap or multi-touch release jumps (cursor teleporting)
                            if (now < multiTouchCooldownUntil || activePointerId != p0.id) {
                                activePointerId = p0.id
                                prevFilteredX = 0f
                                prevFilteredY = 0f
                                p0.consume()
                                continue
                            }

                            val rawX = p0.position.x - p0.previousPosition.x
                            val rawY = p0.position.y - p0.previousPosition.y
                            val (dragX, dragY) = when (latestRotation and 3) {
                                1 -> rawY to -rawX
                                2 -> -rawX to -rawY
                                3 -> -rawY to rawX
                                else -> rawX to rawY
                            }

                            totalDragX += abs(rawX)
                            totalDragY += abs(rawY)
                            if (totalDragX > moveSlopPx || totalDragY > moveSlopPx) {
                                hasMoved = true
                            }

                            val dpX = dragX / dpDiv
                            val dpY = dragY / dpDiv
                            val dpDist = hypot(dpX.toDouble(), dpY.toDouble()).toFloat()

                            // Discard malformed digitizer spike (>85dp in a single 16ms frame)
                            if (dpDist > 85f) {
                                prevFilteredX = 0f
                                prevFilteredY = 0f
                                p0.consume()
                                continue
                            }

                            // Velocity-adaptive EMA: ultra-steady micro targeting + instant response on glides
                            val tAlpha = (dpDist / 14f).coerceIn(0f, 1f)
                            val alpha = 0.42f + tAlpha * 0.48f
                            val filteredX = alpha * dpX + (1f - alpha) * prevFilteredX
                            val filteredY = alpha * dpY + (1f - alpha) * prevFilteredY
                            prevFilteredX = filteredX
                            prevFilteredY = filteredY

                            val fDist = hypot(filteredX.toDouble(), filteredY.toDouble()).toFloat()
                            val speedFactor = when {
                                fDist < 2.5f -> if (isDeckMode) 0.78f else 0.76f
                                fDist < 14.0f -> 0.78f + (fDist - 2.5f) * 0.052f
                                else -> 1.38f + (fDist - 14.0f).coerceAtMost(24f) * 0.022f
                            }

                            val gain = 1.35f * sensitivity * speedFactor
                            accumX += filteredX * gain
                            accumY += filteredY * gain

                            val sendX = accumX.toInt()
                            val sendY = accumY.toInt()
                            accumX -= sendX
                            accumY -= sendY

                            if (sendX != 0 || sendY != 0) {
                                val dx = sendX.coerceIn(-32767, 32767).toShort()
                                val dy = sendY.coerceIn(-32767, 32767).toShort()
                                latestOnInputEvent(InputEvent.MouseMove(dx, dy))
                            }
                            p0.consume()
                        } else if (pressedCount >= 2 && p0 != null && p1 != null) {
                            activePointerId = null
                            multiTouchCooldownUntil = System.currentTimeMillis() + 55L
                            prevFilteredX = 0f
                            prevFilteredY = 0f

                            val rawY = ((p0.position.y - p0.previousPosition.y) + (p1.position.y - p1.previousPosition.y)) / 2f
                            val rawX = ((p0.position.x - p0.previousPosition.x) + (p1.position.x - p1.previousPosition.x)) / 2f
                            val (dragX, dragY) = when (latestRotation and 3) {
                                1 -> rawY to -rawX
                                2 -> -rawX to -rawY
                                3 -> -rawY to rawX
                                else -> rawX to rawY
                            }
                            totalDragX += abs(rawX)
                            totalDragY += abs(rawY)
                            if (totalDragX > moveSlopPx || totalDragY > moveSlopPx) {
                                hasMoved = true
                            }

                            accumScrollY += -(dragY / dpDiv) * scrollSpeed * 7.5f
                            accumScrollX += (dragX / dpDiv) * scrollSpeed * 7.5f
                            val sendScrollY = accumScrollY.toInt()
                            val sendScrollX = accumScrollX.toInt()
                            accumScrollY -= sendScrollY
                            accumScrollX -= sendScrollX

                            if (sendScrollY != 0 || sendScrollX != 0) {
                                val sY = sendScrollY.coerceIn(-32767, 32767).toShort()
                                val sX = sendScrollX.coerceIn(-32767, 32767).toShort()
                                latestOnInputEvent(InputEvent.MouseScroll(sY, sX))
                            }
                            for (i in event.changes.indices) {
                                if (event.changes[i].pressed) event.changes[i].consume()
                            }
                        }
                    }
                } finally {
                    if (isDragHolding) {
                        latestOnInputEvent(InputEvent.MouseUp(InputEvent.MouseDown.BUTTON_LEFT))
                        isDragHolding = false
                    }
                    accumX = 0f
                    accumY = 0f
                    accumScrollX = 0f
                    accumScrollY = 0f
                    prevFilteredX = 0f
                    prevFilteredY = 0f
                    activePointerId = null
                }
            }
        },
        contentAlignment = Alignment.Center
    ) {
        if (!isInvisible) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(28.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.textMuted.copy(alpha = 0.25f))
                )
                Text(
                    text = if (isDragLocked) "DRAG ACTIVE" else "TRACKPAD",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.6.sp,
                    color = colors.textMuted.copy(alpha = 0.45f)
                )
            }
        }
    }
}
