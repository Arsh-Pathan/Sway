package com.sway.app.terminal

import kotlin.math.max
import kotlin.math.min

data class StyledSpan(
    val text: String,
    val fgRgb: Int,
    val bold: Boolean,
    val inverse: Boolean
)

data class TerminalLine(
    val spans: List<StyledSpan>
)

data class TerminalSnapshot(
    val lines: List<TerminalLine>,
    val cursorLineIndex: Int,
    val cursorCol: Int,
    val cols: Int,
    val rows: Int,
    val version: Long
)

/**
 * Pure-Kotlin VT100/ANSI screen-buffer + scrollback emulator designed for real-time ConPTY
 * streams (WSL / PowerShell / CMD). Thread-safe for serialized single-producer or synchronized
 * updates and zero Android dependencies for fast JVM unit testing.
 */
class TerminalEmulator(
    initialCols: Int = 80,
    initialRows: Int = 24,
    private val maxScrollback: Int = 2000
) {
    private enum class ParseState {
        NORMAL,
        ESC,
        ESC_CHARSET,
        CSI,
        OSC,
        OSC_ESC
    }

    private data class Cell(
        var ch: Char = ' ',
        var fgRgb: Int = DEFAULT_FG,
        var bold: Boolean = false,
        var inverse: Boolean = false
    )

    private data class SavedCursor(
        val row: Int,
        val col: Int,
        val fgRgb: Int,
        val bold: Boolean,
        val inverse: Boolean
    )

    var cols: Int = initialCols.coerceIn(20, 300)
        private set
    var rows: Int = initialRows.coerceIn(5, 120)
        private set

    private var grid: Array<Array<Cell>> = newGrid(rows, cols)
    private var altGrid: Array<Array<Cell>>? = null
    private var mainScrollback = ArrayDeque<Array<Cell>>()
    private var usingAltScreen = false

    private var cursorRow = 0
    private var cursorCol = 0
    private var wrapNext = false

    private var scrollTop = 0
    private var scrollBottom = rows - 1

    private var curFgRgb = DEFAULT_FG
    private var curBold = false
    private var curInverse = false

    private var savedMain: SavedCursor? = null
    private var savedAlt: SavedCursor? = null

    private var state = ParseState.NORMAL
    private var csiPrivate = false
    private val csiBuf = StringBuilder(32)

    // Incremental UTF-8 decoder state
    private var utf8Codepoint = 0
    private var utf8Remaining = 0

    private var version = 0L

    @Synchronized
    fun clear() {
        grid = newGrid(rows, cols)
        altGrid = null
        mainScrollback.clear()
        usingAltScreen = false
        cursorRow = 0
        cursorCol = 0
        wrapNext = false
        scrollTop = 0
        scrollBottom = rows - 1
        curFgRgb = DEFAULT_FG
        curBold = false
        curInverse = false
        savedMain = null
        savedAlt = null
        state = ParseState.NORMAL
        csiBuf.clear()
        csiPrivate = false
        utf8Codepoint = 0
        utf8Remaining = 0
        version++
    }

    @Synchronized
    fun resize(newCols: Int, newRows: Int) {
        val targetCols = newCols.coerceIn(20, 300)
        val targetRows = newRows.coerceIn(5, 120)
        if (targetCols == cols && targetRows == rows) return

        grid = resizeGrid(grid, rows, cols, targetRows, targetCols)
        altGrid = altGrid?.let { resizeGrid(it, rows, cols, targetRows, targetCols) }
        cols = targetCols
        rows = targetRows
        scrollTop = 0
        scrollBottom = rows - 1
        cursorRow = cursorRow.coerceIn(0, rows - 1)
        cursorCol = cursorCol.coerceIn(0, cols - 1)
        wrapNext = false
        version++
    }

    @Synchronized
    fun feed(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        for (rawByte in bytes) {
            val b = rawByte.toInt() and 0xFF
            if (utf8Remaining > 0) {
                if ((b and 0xC0) == 0x80) {
                    utf8Codepoint = (utf8Codepoint shl 6) or (b and 0x3F)
                    utf8Remaining--
                    if (utf8Remaining == 0) {
                        emitCodepoint(utf8Codepoint)
                    }
                    continue
                } else {
                    utf8Remaining = 0
                    emitChar('\uFFFD')
                }
            }

            when {
                b < 0x80 -> handleAsciiByte(b)
                (b and 0xE0) == 0xC0 -> {
                    utf8Codepoint = b and 0x1F
                    utf8Remaining = 1
                }
                (b and 0xF0) == 0xE0 -> {
                    utf8Codepoint = b and 0x0F
                    utf8Remaining = 2
                }
                (b and 0xF8) == 0xF0 -> {
                    utf8Codepoint = b and 0x07
                    utf8Remaining = 3
                }
                else -> emitChar('\uFFFD')
            }
        }
        version++
    }

    @Synchronized
    fun snapshot(): TerminalSnapshot {
        val sbCount = if (usingAltScreen) 0 else mainScrollback.size
        var lastNonEmptyRow = 0
        for (r in rows - 1 downTo 0) {
            if (!isRowBlank(grid[r])) {
                lastNonEmptyRow = r
                break
            }
        }
        val visibleRows = max(cursorRow, lastNonEmptyRow) + 1
        val outLines = ArrayList<TerminalLine>(sbCount + visibleRows)

        if (!usingAltScreen) {
            for (row in mainScrollback) {
                outLines.add(buildTerminalLine(row, minRequiredCols = 0))
            }
        }
        for (r in 0 until visibleRows) {
            val minReq = if (r == cursorRow) (cursorCol + 1).coerceAtMost(cols) else 0
            outLines.add(buildTerminalLine(grid[r], minRequiredCols = minReq))
        }

        return TerminalSnapshot(
            lines = outLines,
            cursorLineIndex = sbCount + cursorRow,
            cursorCol = cursorCol,
            cols = cols,
            rows = rows,
            version = version
        )
    }

    @Synchronized
    fun getRecentPlainText(maxLines: Int = 100): String {
        val snap = snapshot()
        val start = (snap.lines.size - maxLines).coerceAtLeast(0)
        return snap.lines.subList(start, snap.lines.size)
            .joinToString("\n") { line -> line.spans.joinToString("") { it.text }.trimEnd() }
            .trimEnd()
    }

    private fun handleAsciiByte(b: Int) {
        val ch = b.toChar()
        when (state) {
            ParseState.NORMAL -> when (b) {
                0x1B -> state = ParseState.ESC
                0x0D -> { // \r
                    cursorCol = 0
                    wrapNext = false
                }
                0x0A, 0x0B, 0x0C -> { // \n, \v, \f
                    lineFeed()
                }
                0x08 -> { // \b
                    if (wrapNext) {
                        wrapNext = false
                    } else if (cursorCol > 0) {
                        cursorCol--
                    }
                }
                0x09 -> { // \t
                    wrapNext = false
                    val nextTab = ((cursorCol / 8) + 1) * 8
                    cursorCol = min(nextTab, cols - 1)
                }
                0x07 -> {} // bell
                in 0x00..0x1F, 0x7F -> {} // other C0/DEL ignored
                else -> emitChar(ch)
            }

            ParseState.ESC -> when (ch) {
                '[' -> {
                    csiBuf.clear()
                    csiPrivate = false
                    state = ParseState.CSI
                }
                ']' -> state = ParseState.OSC
                '(', ')', '*', '+' -> state = ParseState.ESC_CHARSET
                'M' -> {
                    reverseIndex()
                    state = ParseState.NORMAL
                }
                '7' -> {
                    saveCursor()
                    state = ParseState.NORMAL
                }
                '8' -> {
                    restoreCursor()
                    state = ParseState.NORMAL
                }
                'c' -> {
                    clear()
                    state = ParseState.NORMAL
                }
                else -> state = ParseState.NORMAL
            }

            ParseState.ESC_CHARSET -> state = ParseState.NORMAL

            ParseState.OSC -> when (b) {
                0x07 -> state = ParseState.NORMAL
                0x1B -> state = ParseState.OSC_ESC
            }

            ParseState.OSC_ESC -> {
                state = if (ch == '\\') ParseState.NORMAL else ParseState.OSC
            }

            ParseState.CSI -> {
                if ((ch == '?' || ch == '>') && csiBuf.isEmpty()) {
                    csiPrivate = true
                } else if (b in 0x20..0x3F) {
                    if (csiBuf.length < 128) csiBuf.append(ch)
                } else if (b in 0x40..0x7E) {
                    handleCsi(ch, csiBuf.toString(), csiPrivate)
                    state = ParseState.NORMAL
                } else if (b == 0x1B) {
                    state = ParseState.ESC
                } else {
                    state = ParseState.NORMAL
                }
            }
        }
    }

    private fun emitCodepoint(cp: Int) {
        if (cp <= 0xFFFF) {
            emitChar(cp.toChar())
        } else if (Character.isValidCodePoint(cp)) {
            for (c in Character.toChars(cp)) {
                emitChar(c)
            }
        }
    }

    private fun emitChar(ch: Char) {
        if (wrapNext) {
            cursorCol = 0
            lineFeed()
            wrapNext = false
        }
        val cell = grid[cursorRow][cursorCol]
        cell.ch = ch
        cell.fgRgb = curFgRgb
        cell.bold = curBold
        cell.inverse = curInverse
        if (cursorCol >= cols - 1) {
            wrapNext = true
        } else {
            cursorCol++
        }
    }

    private fun lineFeed() {
        wrapNext = false
        if (cursorRow == scrollBottom) {
            scrollUpRegion(scrollTop, scrollBottom, 1, pushScrollback = !usingAltScreen && scrollTop == 0)
        } else if (cursorRow < rows - 1) {
            cursorRow++
        }
    }

    private fun reverseIndex() {
        wrapNext = false
        if (cursorRow == scrollTop) {
            scrollDownRegion(scrollTop, scrollBottom, 1)
        } else if (cursorRow > 0) {
            cursorRow--
        }
    }

    private fun handleCsi(finalChar: Char, paramsRaw: String, isPrivate: Boolean) {
        val params = if (paramsRaw.isEmpty()) emptyList() else {
            paramsRaw.split(';').map { it.trim().toIntOrNull() ?: 0 }
        }
        fun p(index: Int, default: Int): Int {
            val v = params.getOrNull(index) ?: return default
            return if (v == 0) default else v
        }

        if (isPrivate) {
            when (finalChar) {
                'h', 'l' -> {
                    val enable = finalChar == 'h'
                    for (mode in params) {
                        if (mode == 1049 || mode == 1047 || mode == 47) {
                            setAltScreen(enable, clearAlt = (mode == 1049))
                        }
                    }
                }
            }
            return
        }

        when (finalChar) {
            'A' -> { // CUU
                wrapNext = false
                cursorRow = max(scrollTop, cursorRow - p(0, 1))
            }
            'B' -> { // CUD
                wrapNext = false
                cursorRow = min(scrollBottom, cursorRow + p(0, 1))
            }
            'C' -> { // CUF
                wrapNext = false
                cursorCol = min(cols - 1, cursorCol + p(0, 1))
            }
            'D' -> { // CUB
                wrapNext = false
                cursorCol = max(0, cursorCol - p(0, 1))
            }
            'E' -> { // CNL
                wrapNext = false
                cursorRow = min(scrollBottom, cursorRow + p(0, 1))
                cursorCol = 0
            }
            'F' -> { // CPL
                wrapNext = false
                cursorRow = max(scrollTop, cursorRow - p(0, 1))
                cursorCol = 0
            }
            'G' -> { // CHA
                wrapNext = false
                cursorCol = (p(0, 1) - 1).coerceIn(0, cols - 1)
            }
            'd' -> { // VPA
                wrapNext = false
                cursorRow = (p(0, 1) - 1).coerceIn(0, rows - 1)
            }
            'H', 'f' -> { // CUP
                wrapNext = false
                cursorRow = (p(0, 1) - 1).coerceIn(0, rows - 1)
                cursorCol = (p(1, 1) - 1).coerceIn(0, cols - 1)
            }
            'J' -> { // ED
                val mode = params.firstOrNull() ?: 0
                when (mode) {
                    0 -> {
                        clearRange(cursorRow, cursorCol, cols)
                        for (r in cursorRow + 1 until rows) clearRow(grid[r])
                    }
                    1 -> {
                        for (r in 0 until cursorRow) clearRow(grid[r])
                        clearRange(cursorRow, 0, cursorCol + 1)
                    }
                    2, 3 -> {
                        if (mode == 2 && !usingAltScreen) {
                            var lastNonBlank = -1
                            for (r in rows - 1 downTo 0) {
                                if (!isRowBlank(grid[r])) {
                                    lastNonBlank = r
                                    break
                                }
                            }
                            for (r in 0..lastNonBlank) {
                                mainScrollback.addLast(grid[r].map { it.copy() }.toTypedArray())
                                while (mainScrollback.size > maxScrollback) {
                                    mainScrollback.removeFirst()
                                }
                            }
                        } else if (mode == 3 && !usingAltScreen) {
                            mainScrollback.clear()
                        }
                        for (r in 0 until rows) clearRow(grid[r])
                    }
                }
            }
            'K' -> { // EL
                val mode = params.firstOrNull() ?: 0
                when (mode) {
                    0 -> clearRange(cursorRow, cursorCol, cols)
                    1 -> clearRange(cursorRow, 0, cursorCol + 1)
                    2 -> clearRow(grid[cursorRow])
                }
            }
            'L' -> { // IL
                if (cursorRow in scrollTop..scrollBottom) {
                    scrollDownRegion(cursorRow, scrollBottom, p(0, 1))
                }
            }
            'M' -> { // DL
                if (cursorRow in scrollTop..scrollBottom) {
                    scrollUpRegion(cursorRow, scrollBottom, p(0, 1), pushScrollback = false)
                }
            }
            '@' -> { // ICH
                val n = min(p(0, 1), cols - cursorCol)
                val row = grid[cursorRow]
                for (c in cols - 1 downTo cursorCol + n) {
                    copyCell(row[c - n], row[c])
                }
                clearRange(cursorRow, cursorCol, cursorCol + n)
            }
            'P' -> { // DCH
                val n = min(p(0, 1), cols - cursorCol)
                val row = grid[cursorRow]
                for (c in cursorCol until cols - n) {
                    copyCell(row[c + n], row[c])
                }
                clearRange(cursorRow, cols - n, cols)
            }
            'X' -> { // ECH
                val n = min(p(0, 1), cols - cursorCol)
                clearRange(cursorRow, cursorCol, cursorCol + n)
            }
            'r' -> { // DECSTBM
                val top = (p(0, 1) - 1).coerceIn(0, rows - 1)
                val bottom = (p(1, rows) - 1).coerceIn(0, rows - 1)
                if (top < bottom) {
                    scrollTop = top
                    scrollBottom = bottom
                } else {
                    scrollTop = 0
                    scrollBottom = rows - 1
                }
                cursorRow = 0
                cursorCol = 0
                wrapNext = false
            }
            's' -> saveCursor()
            'u' -> restoreCursor()
            'm' -> handleSgr(params)
        }
    }

    private fun handleSgr(params: List<Int>) {
        if (params.isEmpty()) {
            curFgRgb = DEFAULT_FG
            curBold = false
            curInverse = false
            return
        }
        var i = 0
        while (i < params.size) {
            when (val code = params[i]) {
                0 -> {
                    curFgRgb = DEFAULT_FG
                    curBold = false
                    curInverse = false
                }
                1 -> curBold = true
                2 -> curFgRgb = 0x8B949E
                7 -> curInverse = true
                22 -> curBold = false
                27 -> curInverse = false
                in 30..37 -> curFgRgb = ANSI_16[code - 30]
                39 -> curFgRgb = DEFAULT_FG
                in 90..97 -> curFgRgb = ANSI_16[8 + (code - 90)]
                38 -> {
                    val mode = params.getOrNull(i + 1)
                    if (mode == 5) {
                        val idx = params.getOrNull(i + 2)
                        if (idx != null) curFgRgb = ansi256ToRgb(idx)
                        i += 2
                    } else if (mode == 2) {
                        val r = params.getOrNull(i + 2)?.coerceIn(0, 255)
                        val g = params.getOrNull(i + 3)?.coerceIn(0, 255)
                        val b = params.getOrNull(i + 4)?.coerceIn(0, 255)
                        if (r != null && g != null && b != null) {
                            curFgRgb = (r shl 16) or (g shl 8) or b
                        }
                        i += 4
                    }
                }
                48 -> {
                    val mode = params.getOrNull(i + 1)
                    i += if (mode == 5) 2 else if (mode == 2) 4 else 0
                }
            }
            i++
        }
    }

    private fun setAltScreen(enable: Boolean, clearAlt: Boolean) {
        if (enable == usingAltScreen) return
        if (enable) {
            savedMain = SavedCursor(cursorRow, cursorCol, curFgRgb, curBold, curInverse)
            val savedGrid = grid
            val nextAlt = altGrid ?: newGrid(rows, cols)
            if (clearAlt) {
                for (r in 0 until rows) clearRow(nextAlt[r])
            }
            altGrid = savedGrid
            grid = nextAlt
            usingAltScreen = true
            cursorRow = 0
            cursorCol = 0
            wrapNext = false
            scrollTop = 0
            scrollBottom = rows - 1
        } else {
            val mainGrid = altGrid ?: newGrid(rows, cols)
            altGrid = grid
            grid = mainGrid
            usingAltScreen = false
            scrollTop = 0
            scrollBottom = rows - 1
            savedMain?.let {
                cursorRow = it.row.coerceIn(0, rows - 1)
                cursorCol = it.col.coerceIn(0, cols - 1)
                curFgRgb = it.fgRgb
                curBold = it.bold
                curInverse = it.inverse
            }
            wrapNext = false
        }
    }

    private fun saveCursor() {
        val saved = SavedCursor(cursorRow, cursorCol, curFgRgb, curBold, curInverse)
        if (usingAltScreen) savedAlt = saved else savedMain = saved
    }

    private fun restoreCursor() {
        val saved = if (usingAltScreen) savedAlt else savedMain
        if (saved != null) {
            cursorRow = saved.row.coerceIn(0, rows - 1)
            cursorCol = saved.col.coerceIn(0, cols - 1)
            curFgRgb = saved.fgRgb
            curBold = saved.bold
            curInverse = saved.inverse
            wrapNext = false
        }
    }

    private fun scrollUpRegion(top: Int, bottom: Int, count: Int, pushScrollback: Boolean) {
        val n = count.coerceIn(1, bottom - top + 1)
        for (i in 0 until n) {
            val evicted = grid[top]
            if (pushScrollback) {
                mainScrollback.addLast(evicted.map { it.copy() }.toTypedArray())
                while (mainScrollback.size > maxScrollback) {
                    mainScrollback.removeFirst()
                }
            }
            for (r in top until bottom) {
                grid[r] = grid[r + 1]
            }
            grid[bottom] = newRow(cols)
        }
    }

    private fun scrollDownRegion(top: Int, bottom: Int, count: Int) {
        val n = count.coerceIn(1, bottom - top + 1)
        for (i in 0 until n) {
            for (r in bottom downTo top + 1) {
                grid[r] = grid[r - 1]
            }
            grid[top] = newRow(cols)
        }
    }

    private fun clearRow(row: Array<Cell>) {
        for (c in row) {
            c.ch = ' '
            c.fgRgb = DEFAULT_FG
            c.bold = false
            c.inverse = false
        }
    }

    private fun clearRange(rowIdx: Int, fromCol: Int, toColExclusive: Int) {
        val row = grid[rowIdx]
        val start = fromCol.coerceIn(0, cols)
        val end = toColExclusive.coerceIn(0, cols)
        for (c in start until end) {
            row[c].ch = ' '
            row[c].fgRgb = DEFAULT_FG
            row[c].bold = false
            row[c].inverse = false
        }
    }

    private fun copyCell(src: Cell, dst: Cell) {
        dst.ch = src.ch
        dst.fgRgb = src.fgRgb
        dst.bold = src.bold
        dst.inverse = src.inverse
    }

    private fun isRowBlank(row: Array<Cell>): Boolean {
        for (c in row) {
            if (c.ch != ' ' || c.inverse) return false
        }
        return true
    }

    private fun buildTerminalLine(row: Array<Cell>, minRequiredCols: Int): TerminalLine {
        var end = 0
        for (c in row.size - 1 downTo 0) {
            val cell = row[c]
            if (cell.ch != ' ' || cell.inverse) {
                end = c + 1
                break
            }
        }
        end = max(end, minRequiredCols).coerceAtMost(row.size)
        if (end == 0) {
            return TerminalLine(emptyList())
        }

        val spans = ArrayList<StyledSpan>(4)
        var runFg = row[0].fgRgb
        var runBold = row[0].bold
        var runInverse = row[0].inverse
        val sb = StringBuilder(end)

        for (c in 0 until end) {
            val cell = row[c]
            if (cell.fgRgb != runFg || cell.bold != runBold || cell.inverse != runInverse) {
                spans.add(StyledSpan(sb.toString(), runFg, runBold, runInverse))
                sb.setLength(0)
                runFg = cell.fgRgb
                runBold = cell.bold
                runInverse = cell.inverse
            }
            sb.append(cell.ch)
        }
        if (sb.isNotEmpty()) {
            spans.add(StyledSpan(sb.toString(), runFg, runBold, runInverse))
        }
        return TerminalLine(spans)
    }

    companion object {
        const val DEFAULT_FG: Int = 0xFFFFFF

        private val ANSI_16 = intArrayOf(
            0x484F58, // 0 black (readable dark slate)
            0xFF7B72, // 1 red
            0x3FB950, // 2 green
            0xD29922, // 3 yellow
            0x58A6FF, // 4 blue
            0xBC8CFF, // 5 magenta
            0x39C5CF, // 6 cyan
            0xE6EDF3, // 7 white
            0x6E7681, // 8 bright black
            0xFFA198, // 9 bright red
            0x56D364, // 10 bright green
            0xE3B341, // 11 bright yellow
            0x79C0FF, // 12 bright blue
            0xD2A8FF, // 13 bright magenta
            0x56D4DD, // 14 bright cyan
            0xFFFFFF  // 15 bright white
        )

        private fun ansi256ToRgb(idx: Int): Int {
            val n = idx.coerceIn(0, 255)
            if (n < 16) return ANSI_16[n]
            if (n >= 232) {
                val gray = 8 + (n - 232) * 10
                return (gray shl 16) or (gray shl 8) or gray
            }
            val cube = n - 16
            val r = cube / 36
            val g = (cube % 36) / 6
            val b = cube % 6
            fun level(v: Int) = if (v == 0) 0 else 55 + v * 40
            return (level(r) shl 16) or (level(g) shl 8) or level(b)
        }

        private fun newRow(cols: Int): Array<Cell> = Array(cols) { Cell() }

        private fun newGrid(rows: Int, cols: Int): Array<Array<Cell>> = Array(rows) { newRow(cols) }

        private fun resizeGrid(
            old: Array<Array<Cell>>,
            oldRows: Int,
            oldCols: Int,
            newRows: Int,
            newCols: Int
        ): Array<Array<Cell>> {
            val next = newGrid(newRows, newCols)
            val copyRows = min(oldRows, newRows)
            val copyCols = min(oldCols, newCols)
            for (r in 0 until copyRows) {
                for (c in 0 until copyCols) {
                    val s = old[r][c]
                    next[r][c] = Cell(s.ch, s.fgRgb, s.bold, s.inverse)
                }
            }
            return next
        }
    }
}
