package com.sway.app.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.OverScroller
import com.sway.app.terminal.TerminalEmulator
import com.sway.app.terminal.TerminalSnapshot
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Authentic Termux-style native Canvas terminal view with direct `InputType.TYPE_NULL` +
 * `BaseInputConnection` IME handling, smooth scrollback fling, pinch-to-zoom font scaling,
 * Light & Dark terminal palettes, and a blinking block cursor.
 */
class TermuxTerminalView(context: Context) : View(context) {

    var onSendBytes: ((ByteArray) -> Unit)? = null
    var onGridSizeChanged: ((cols: Int, rows: Int) -> Unit)? = null
    var onLongPressMenu: (() -> Unit)? = null
    var consumeCtrl: (() -> Boolean)? = null
    var consumeAlt: (() -> Boolean)? = null
    var onFontSizeChanged: ((Float) -> Unit)? = null
    var onScrollStateChanged: ((scrolledLines: Int) -> Unit)? = null

    private var snapshot: TerminalSnapshot? = null
    private var fontSizeSp: Float = 13f
    private var isLightTheme: Boolean = false
    private var charWidth: Float = 16f
    private var lineHeight: Float = 32f
    private var baselineOffset: Float = 24f

    private var measuredCols: Int = 0
    private var measuredRows: Int = 0
    private var scrollOffsetLines: Int = 0
    private var scrollRemainderPx: Float = 0f
    private var lastReportedScroll: Int = -1
    private var lastScaleEndMs: Long = 0L

    private var cursorVisible: Boolean = true
    private val mainHandler = Handler(Looper.getMainLooper())
    private val blinkRunnable = object : Runnable {
        override fun run() {
            if (hasFocus()) {
                cursorVisible = !cursorVisible
                invalidate()
                mainHandler.postDelayed(this, 530L)
            }
        }
    }

    private val padX = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 8f, resources.displayMetrics)
    private val padY = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 6f, resources.displayMetrics)

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.MONOSPACE
        color = Color.WHITE
    }
    private val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.MONOSPACE
        isFakeBoldText = true
        color = Color.WHITE
    }
    private val bgPaint = Paint()
    private val cursorPaint = Paint().apply {
        color = 0xFFE6EDF3.toInt()
    }
    private val scrollbarPaint = Paint().apply {
        color = 0x66FFFFFF
    }
    private val rectTmp = RectF()

    private val scroller = OverScroller(context)

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            if (!scroller.isFinished) scroller.forceFinished(true)
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (System.currentTimeMillis() - lastScaleEndMs < 180L) return false
            showKeyboard()
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            if (System.currentTimeMillis() - lastScaleEndMs < 180L) return
            onLongPressMenu?.invoke()
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (System.currentTimeMillis() - lastScaleEndMs < 160L) return true
            scrollByPixels(distanceY)
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (System.currentTimeMillis() - lastScaleEndMs < 160L) return false
            val maxLines = maxScrollLines()
            if (maxLines <= 0) return false
            val maxPx = (maxLines * lineHeight).toInt()
            val curPx = ((maxLines - scrollOffsetLines) * lineHeight).toInt()
            scroller.fling(0, curPx, 0, (-velocityY).toInt(), 0, 0, 0, maxPx)
            postInvalidateOnAnimation()
            return true
        }
    })

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val next = (fontSizeSp * detector.scaleFactor).coerceIn(8f, 24f)
            if (abs(next - fontSizeSp) >= 0.15f) {
                setTerminalFontSizeSp(next)
                onFontSizeChanged?.invoke(next)
            }
            return true
        }

        override fun onScaleEnd(detector: ScaleGestureDetector) {
            lastScaleEndMs = System.currentTimeMillis()
        }
    })

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        setBackgroundColor(Color.BLACK)
        recalcMetrics()
    }

    fun setLightTheme(light: Boolean) {
        if (isLightTheme == light) return
        isLightTheme = light
        setBackgroundColor(if (light) LIGHT_BG else Color.BLACK)
        scrollbarPaint.color = if (light) 0x5518181B else 0x66FFFFFF
        invalidate()
    }

    fun adjustFontSize(deltaSp: Float) {
        val next = (fontSizeSp + deltaSp).coerceIn(8f, 24f)
        setTerminalFontSizeSp(next)
        onFontSizeChanged?.invoke(next)
    }

    fun setTerminalFontSizeSp(sp: Float) {
        val clamped = sp.coerceIn(8f, 24f)
        if (abs(clamped - fontSizeSp) < 0.05f) return
        fontSizeSp = clamped
        recalcMetrics()
        notifyGridSizeIfChanged()
        invalidate()
    }

    fun updateSnapshot(newSnapshot: TerminalSnapshot) {
        val wasAtBottom = scrollOffsetLines == 0
        snapshot = newSnapshot
        if (wasAtBottom) {
            scrollOffsetLines = 0
        } else {
            scrollOffsetLines = scrollOffsetLines.coerceIn(0, maxScrollLines())
        }
        reportScrollState()
        cursorVisible = true
        invalidate()
    }

    fun scrollToBottom() {
        if (scrollOffsetLines != 0 || scrollRemainderPx != 0f) {
            scroller.forceFinished(true)
            scrollOffsetLines = 0
            scrollRemainderPx = 0f
            reportScrollState()
            invalidate()
        }
    }

    fun showKeyboard() {
        requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }

    fun hideKeyboard() {
        clearFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(windowToken, 0)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (hasFocus()) startBlink()
    }

    override fun onDetachedFromWindow() {
        mainHandler.removeCallbacks(blinkRunnable)
        super.onDetachedFromWindow()
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        mainHandler.removeCallbacks(blinkRunnable)
        cursorVisible = true
        if (gainFocus) {
            startBlink()
        }
        invalidate()
    }

    private fun startBlink() {
        mainHandler.removeCallbacks(blinkRunnable)
        mainHandler.postDelayed(blinkRunnable, 530L)
    }

    private fun recalcMetrics() {
        val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, fontSizeSp, resources.displayMetrics)
        textPaint.textSize = px
        boldPaint.textSize = px
        charWidth = textPaint.measureText("M").coerceAtLeast(1f)
        val fm = textPaint.fontMetrics
        lineHeight = ((fm.descent - fm.ascent) * 1.18f).coerceAtLeast(1f)
        baselineOffset = -fm.ascent
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        notifyGridSizeIfChanged()
    }

    private fun visibleRowCapacity(): Int {
        val usableH = (height - padY * 2f).coerceAtLeast(lineHeight)
        return (usableH / lineHeight).toInt().coerceIn(8, 80)
    }

    private fun notifyGridSizeIfChanged() {
        if (width <= 0 || height <= 0) return
        val usableW = (width - padX * 2f).coerceAtLeast(charWidth)
        val nextCols = (usableW / charWidth).toInt().coerceIn(32, 240)
        val nextRows = visibleRowCapacity()
        if (nextCols != measuredCols || nextRows != measuredRows) {
            measuredCols = nextCols
            measuredRows = nextRows
            onGridSizeChanged?.invoke(nextCols, nextRows)
        }
    }

    private fun maxScrollLines(): Int {
        val total = snapshot?.lines?.size ?: 0
        return max(0, total - visibleRowCapacity())
    }

    private fun reportScrollState() {
        if (scrollOffsetLines != lastReportedScroll) {
            lastReportedScroll = scrollOffsetLines
            onScrollStateChanged?.invoke(scrollOffsetLines)
        }
    }

    private fun scrollByPixels(dyPx: Float) {
        // Finger dragged down -> distanceY < 0 -> increase scrollOffsetLines (view older history).
        scrollRemainderPx += dyPx
        val deltaLines = (scrollRemainderPx / lineHeight).toInt()
        if (deltaLines != 0) {
            scrollRemainderPx -= deltaLines * lineHeight
            scrollOffsetLines = (scrollOffsetLines - deltaLines).coerceIn(0, maxScrollLines())
            reportScrollState()
            invalidate()
        }
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            val maxLines = maxScrollLines()
            val curLineFromTop = (scroller.currY / lineHeight).roundToInt()
            scrollOffsetLines = (maxLines - curLineFromTop).coerceIn(0, maxLines)
            reportScrollState()
            postInvalidateOnAnimation()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress && event.pointerCount <= 1) {
            gestureDetector.onTouchEvent(event)
        }
        return true
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_NULL
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_NONE
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val s = text?.toString().orEmpty()
                if (s.isNotEmpty()) {
                    dispatchTypedText(s)
                }
                return true
            }

            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val s = text?.toString().orEmpty()
                if (s.isNotEmpty()) {
                    dispatchTypedText(s)
                }
                finishComposingText()
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                if (beforeLength > 0) {
                    sendTerminalBytes(ByteArray(beforeLength.coerceAtMost(32)) { 0x7F.toByte() })
                }
                return true
            }

            override fun sendKeyEvent(event: KeyEvent?): Boolean {
                if (event != null && event.action == KeyEvent.ACTION_DOWN) {
                    if (handleTerminalKeyEvent(event)) return true
                }
                return super.sendKeyEvent(event)
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (event != null && handleTerminalKeyEvent(event)) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun handleTerminalKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return false
        val ctrl = event.isCtrlPressed || (consumeCtrl?.invoke() == true)
        val alt = event.isAltPressed || (consumeAlt?.invoke() == true)

        val seq: ByteArray? = when (event.keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> byteArrayOf(0x0D)
            KeyEvent.KEYCODE_DEL -> byteArrayOf(0x7F)
            KeyEvent.KEYCODE_FORWARD_DEL -> "\u001B[3~".toByteArray()
            KeyEvent.KEYCODE_TAB -> byteArrayOf(0x09)
            KeyEvent.KEYCODE_ESCAPE -> byteArrayOf(0x1B)
            KeyEvent.KEYCODE_DPAD_UP -> "\u001B[A".toByteArray()
            KeyEvent.KEYCODE_DPAD_DOWN -> "\u001B[B".toByteArray()
            KeyEvent.KEYCODE_DPAD_RIGHT -> "\u001B[C".toByteArray()
            KeyEvent.KEYCODE_DPAD_LEFT -> "\u001B[D".toByteArray()
            KeyEvent.KEYCODE_MOVE_HOME -> "\u001B[H".toByteArray()
            KeyEvent.KEYCODE_MOVE_END -> "\u001B[F".toByteArray()
            KeyEvent.KEYCODE_PAGE_UP -> "\u001B[5~".toByteArray()
            KeyEvent.KEYCODE_PAGE_DOWN -> "\u001B[6~".toByteArray()
            else -> {
                val u = event.unicodeChar
                if (u > 0) {
                    encodeCharWithModifiers(u.toChar(), ctrl, alt)
                } else null
            }
        }

        if (seq != null) {
            sendTerminalBytes(seq)
            return true
        }
        return false
    }

    private fun dispatchTypedText(text: String) {
        val ctrl = consumeCtrl?.invoke() == true
        val alt = consumeAlt?.invoke() == true
        if ((ctrl || alt) && text.length == 1) {
            sendTerminalBytes(encodeCharWithModifiers(text[0], ctrl, alt))
        } else {
            val normalized = text.replace("\r\n", "\r").replace('\n', '\r')
            sendTerminalBytes(normalized.toByteArray(Charsets.UTF_8))
        }
    }

    private fun encodeCharWithModifiers(ch: Char, ctrl: Boolean, alt: Boolean): ByteArray {
        val baseBytes = if (ctrl) {
            val code = when (ch) {
                in 'a'..'z' -> ch.code - 'a'.code + 1
                in 'A'..'Z' -> ch.code - 'A'.code + 1
                '@', ' ' -> 0
                '[' -> 27
                '\\' -> 28
                ']' -> 29
                '^' -> 30
                '_' -> 31
                else -> ch.code
            }
            byteArrayOf(code.toByte())
        } else {
            val out = if (ch == '\n') '\r' else ch
            out.toString().toByteArray(Charsets.UTF_8)
        }
        return if (alt) byteArrayOf(0x1B) + baseBytes else baseBytes
    }

    private fun sendTerminalBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        scrollToBottom()
        onSendBytes?.invoke(bytes)
    }

    private fun resolveFgColor(rgb: Int): Int {
        val masked = rgb and 0xFFFFFF
        if (!isLightTheme) {
            return 0xFF000000.toInt() or masked
        }
        if (masked == (TerminalEmulator.DEFAULT_FG and 0xFFFFFF) || masked == 0xE6EDF3) {
            return LIGHT_INK
        }
        // Darken light pastel ANSI shades on white paper so text remains sharp
        val r = (masked ushr 16) and 0xFF
        val g = (masked ushr 8) and 0xFF
        val b = masked and 0xFF
        val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        if (lum > 0.58f) {
            val scale = 0.56f
            val nr = (r * scale).toInt().coerceIn(0, 255)
            val ng = (g * scale).toInt().coerceIn(0, 255)
            val nb = (b * scale).toInt().coerceIn(0, 255)
            return Color.rgb(nr, ng, nb)
        }
        return 0xFF000000.toInt() or masked
    }

    override fun onDraw(canvas: Canvas) {
        val bgColor = if (isLightTheme) LIGHT_BG else Color.BLACK
        canvas.drawColor(bgColor)
        val snap = snapshot ?: return

        val totalLines = snap.lines.size
        val visRows = visibleRowCapacity()
        val clampedScroll = scrollOffsetLines.coerceIn(0, max(0, totalLines - visRows))
        val endIdx = totalLines - clampedScroll
        val startIdx = max(0, endIdx - visRows)

        for (lineIdx in startIdx until endIdx) {
            val rowScreen = lineIdx - startIdx
            val topY = padY + rowScreen * lineHeight
            val baseY = topY + baselineOffset
            val line = snap.lines[lineIdx]
            var col = 0

            for (span in line.spans) {
                val len = span.text.length
                val x = padX + col * charWidth
                val fg = resolveFgColor(span.fgRgb)

                if (span.inverse) {
                    bgPaint.color = fg
                    rectTmp.set(x, topY, x + len * charWidth, topY + lineHeight)
                    canvas.drawRect(rectTmp, bgPaint)
                }

                val paint = if (span.bold) boldPaint else textPaint
                paint.color = if (span.inverse) bgColor else fg
                canvas.drawText(span.text, x, baseY, paint)
                col += len
            }

            if (lineIdx == snap.cursorLineIndex) {
                val cx = padX + snap.cursorCol * charWidth
                rectTmp.set(cx, topY + 2f, cx + charWidth, topY + lineHeight - 1f)
                val cursorFill = if (isLightTheme) 0xCC14161A.toInt() else 0xD9FFFFFF.toInt()
                val cursorStroke = if (isLightTheme) 0x9914161A.toInt() else 0xAAFFFFFF.toInt()
                if (!hasFocus()) {
                    cursorPaint.style = Paint.Style.STROKE
                    cursorPaint.strokeWidth = 2f
                    cursorPaint.color = cursorStroke
                    canvas.drawRect(rectTmp, cursorPaint)
                    cursorPaint.style = Paint.Style.FILL
                } else if (cursorVisible) {
                    cursorPaint.style = Paint.Style.FILL
                    cursorPaint.color = cursorFill
                    canvas.drawRect(rectTmp, cursorPaint)

                    val chUnder = charAtCol(line.spans, snap.cursorCol)
                    if (chUnder != null && chUnder != ' ') {
                        textPaint.color = bgColor
                        canvas.drawText(chUnder.toString(), cx, baseY, textPaint)
                    }
                }
            }
        }

        // Scrollback indicator bar on right edge when scrolled up
        if (clampedScroll > 0 && totalLines > visRows) {
            val ratio = (visRows.toFloat() / totalLines).coerceIn(0.08f, 1f)
            val trackH = height - padY * 2f
            val thumbH = max(28f, trackH * ratio)
            val progress = 1f - (clampedScroll.toFloat() / max(1, totalLines - visRows))
            val thumbTop = padY + progress * (trackH - thumbH)
            rectTmp.set(width - 7f, thumbTop, width - 2f, thumbTop + thumbH)
            canvas.drawRoundRect(rectTmp, 3f, 3f, scrollbarPaint)
        }
    }

    private fun charAtCol(spans: List<com.sway.app.terminal.StyledSpan>, targetCol: Int): Char? {
        var c = 0
        for (s in spans) {
            val len = s.text.length
            if (targetCol < c + len) {
                return s.text[targetCol - c]
            }
            c += len
        }
        return null
    }

    companion object {
        private const val LIGHT_BG = 0xFFFAFAFC.toInt()
        private const val LIGHT_INK = 0xFF14161A.toInt()
    }
}
