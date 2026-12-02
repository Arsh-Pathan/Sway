package com.sway.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalEmulatorTest {

    private fun TerminalSnapshot.lineText(index: Int): String =
        lines[index].spans.joinToString(separator = "") { it.text }

    @Test
    fun plainTextAndCrOverwriteWork() {
        val term = TerminalEmulator(initialCols = 40, initialRows = 10)
        term.feed("hello\r\nloading 10%\rloading 100%".toByteArray())
        val snap = term.snapshot()
        assertEquals("hello", snap.lineText(0))
        assertEquals("loading 100%", snap.lineText(1).trimEnd())
        assertEquals(1, snap.cursorLineIndex)
        assertEquals(12, snap.cursorCol)
    }

    @Test
    fun backspaceAndEraseLineWork() {
        val term = TerminalEmulator(initialCols = 40, initialRows = 10)
        term.feed("abcde\b\b\b\u001B[Kxy".toByteArray())
        val snap = term.snapshot()
        assertEquals("abxy", snap.lineText(0).trimEnd())
        assertEquals(4, snap.cursorCol)
    }

    @Test
    fun ansiSgrColorsAndBoldProduceStyledSpans() {
        val term = TerminalEmulator(initialCols = 40, initialRows = 10)
        term.feed("\u001B[1;32mOK\u001B[0m: ready".toByteArray())
        val spans = term.snapshot().lines[0].spans
        assertTrue(spans.size >= 2)
        assertEquals("OK", spans[0].text)
        assertTrue(spans[0].bold)
        assertEquals(0x3FB950, spans[0].fgRgb)
        assertEquals(": ready", spans[1].text.trimEnd())
        assertEquals(TerminalEmulator.DEFAULT_FG, spans[1].fgRgb)
    }

    @Test
    fun oscTitleSequenceIsConsumedSilently() {
        val term = TerminalEmulator(initialCols = 40, initialRows = 10)
        term.feed("\u001B]0;user@ubuntu: ~\u0007prompt$ ".toByteArray())
        val snap = term.snapshot()
        assertEquals("prompt$", snap.lineText(0).trimEnd())
    }

    @Test
    fun clearScreenAndAlternateBufferRestoreMainGrid() {
        val term = TerminalEmulator(initialCols = 40, initialRows = 10)
        term.feed("main-line\r\nsecond".toByteArray())
        term.feed("\u001B[?1049h\u001B[2J\u001B[Hvim-screen".toByteArray())
        assertEquals("vim-screen", term.snapshot().lineText(0).trimEnd())

        term.feed("\u001B[?1049l".toByteArray())
        val restored = term.snapshot()
        assertEquals("main-line", restored.lineText(0))
        assertEquals("second", restored.lineText(1).trimEnd())
    }

    @Test
    fun splitUtf8SequenceAcrossPacketsDecodesCleanly() {
        val term = TerminalEmulator(initialCols = 40, initialRows = 10)
        val full = "➜ ".toByteArray(Charsets.UTF_8) // '➜' is 3 bytes
        term.feed(full.copyOfRange(0, 2))
        term.feed(full.copyOfRange(2, full.size))
        assertEquals("➜", term.snapshot().lineText(0).trimEnd())
    }
}
