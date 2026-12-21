package com.nexvps.app.runtime

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Emulator teks sederhana untuk keluaran shell. Mendukung \r, \b, \t, \n, serta urutan CSI
 * umum (K, C, D, G, P, J). Warna dan atribut diabaikan. Hanya boleh dipanggil dari thread utama.
 */
class AnsiLineBuffer(private val maxLines: Int = 2000) {

    private enum class Mode { NORMAL, ESC, CSI, OSC }

    val lines = mutableStateListOf<String>()

    var current by mutableStateOf("")
        private set

    private val line = StringBuilder()
    private var cursor = 0
    private var mode = Mode.NORMAL
    private val params = StringBuilder()

    fun feed(text: String) {
        for (ch in text) {
            when (mode) {
                Mode.NORMAL -> normal(ch)
                Mode.ESC -> escape(ch)
                Mode.CSI -> csi(ch)
                Mode.OSC -> osc(ch)
            }
        }
        current = line.toString()
    }

    fun clear() {
        lines.clear()
        line.setLength(0)
        cursor = 0
        current = ""
    }

    private fun normal(ch: Char) {
        when (ch) {
            '\u001b' -> mode = Mode.ESC
            '\n' -> commit()
            '\r' -> cursor = 0
            '\b' -> cursor = (cursor - 1).coerceAtLeast(0)
            '\t' -> {
                do {
                    put(' ')
                } while (cursor % 8 != 0)
            }
            '\u007f' -> Unit
            else -> if (ch >= ' ') put(ch)
        }
    }

    private fun put(ch: Char) {
        while (line.length < cursor) line.append(' ')
        if (cursor < line.length) {
            line.setCharAt(cursor, ch)
        } else {
            line.append(ch)
        }
        cursor++
    }

    private fun commit() {
        lines.add(line.toString())
        val overflow = lines.size - maxLines
        if (overflow > 0) {
            repeat(overflow) { lines.removeAt(0) }
        }
        line.setLength(0)
        cursor = 0
    }

    private fun escape(ch: Char) {
        mode = when (ch) {
            '[' -> {
                params.setLength(0)
                Mode.CSI
            }
            ']' -> Mode.OSC
            else -> Mode.NORMAL
        }
    }

    private fun csi(ch: Char) {
        if (ch in '\u0040'..'\u007e') {
            mode = Mode.NORMAL
            runCsi(ch, params.toString())
        } else {
            params.append(ch)
        }
    }

    private fun osc(ch: Char) {
        mode = when (ch) {
            '\u0007' -> Mode.NORMAL
            '\u001b' -> Mode.ESC
            else -> Mode.OSC
        }
    }

    private fun runCsi(final: Char, raw: String) {
        val p = raw.removePrefix("?").split(';').map { it.toIntOrNull() }

        fun arg(index: Int, default: Int): Int {
            val v = p.getOrNull(index)
            return if (v == null || v == 0) default else v
        }

        when (final) {
            'K' -> when (p.firstOrNull() ?: 0) {
                0 -> if (cursor < line.length) line.setLength(cursor)
                2 -> {
                    line.setLength(0)
                    cursor = 0
                }
            }
            'C' -> cursor += arg(0, 1)
            'D' -> cursor = (cursor - arg(0, 1)).coerceAtLeast(0)
            'G' -> cursor = (arg(0, 1) - 1).coerceAtLeast(0)
            'P' -> {
                val n = arg(0, 1)
                if (cursor < line.length) {
                    line.delete(cursor, minOf(line.length, cursor + n))
                }
            }
            'J' -> {
                val mode = p.firstOrNull() ?: 0
                if (mode == 2 || mode == 3) clear()
            }
            else -> Unit
        }
    }
}
