package com.dzul27.androidrawbt.bluetooth

import java.io.ByteArrayOutputStream

/** Builds the ASCII-only ESC/POS diagnostic receipt (same content as WinRawBT's test receipt). */
object TestReceipt {
    private const val ESC = 0x1B
    private const val GS = 0x1D

    /**
     * [paperWidthMm] 80 uses 48 columns; anything else uses the 58 mm width of 32 columns.
     * The remaining parameters exist for printer diagnostics: [label] is printed first and last,
     * [init], [styles] and [cut] drop the matching commands, [eol] replaces the line ending.
     */
    fun build(
        mac: String,
        paperWidthMm: Int,
        timestamp: String,
        label: String? = null,
        init: Boolean = true,
        styles: Boolean = true,
        cut: Boolean = true,
        eol: String = "\n",
    ): ByteArray {
        val out = ByteArrayOutputStream()
        fun line(text: String) = out.write((text + eol).toByteArray(Charsets.US_ASCII))
        val rule = "-".repeat(if (paperWidthMm == 80) 48 else 32)

        // ESC @ initialize, ESC a 1 center, ESC E 1 bold on
        if (init) out.bytes(ESC, '@'.code)
        if (styles) {
            out.bytes(ESC, 'a'.code, 1)
            out.bytes(ESC, 'E'.code, 1)
        }
        if (label != null) line(ascii(label))
        line("AndroidRawBT")
        line("Bluetooth Print Bridge")
        // ESC E 0 bold off
        if (styles) out.bytes(ESC, 'E'.code, 0)
        line(rule)
        line("TEST CONNECTION")
        line("STATUS: CONNECTED")
        line(rule)
        // ESC a 0 left align
        if (styles) out.bytes(ESC, 'a'.code, 0)
        line("MAC  : ${ascii(mac)}")
        line("Time : ${ascii(timestamp)}")
        if (label != null) line(ascii(label))
        repeat(3) { line("") }
        // GS V 66 0: feed and partial cut
        if (cut) out.bytes(GS, 'V'.code, 66, 0)
        return out.toByteArray()
    }

    private fun ByteArrayOutputStream.bytes(vararg values: Int) {
        for (v in values) write(v)
    }

    /** Replaces anything outside printable ASCII so the receipt stays pure ASCII. */
    private fun ascii(value: String): String =
        value.map { if (it.code in 0x20..0x7E) it else '?' }.joinToString("")
}
