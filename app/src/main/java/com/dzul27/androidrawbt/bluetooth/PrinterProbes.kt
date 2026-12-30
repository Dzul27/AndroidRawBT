package com.dzul27.androidrawbt.bluetooth

import java.io.ByteArrayOutputStream
import kotlinx.coroutines.delay

/** How a probe opens its RFCOMM socket. */
enum class ProbeLink { STANDARD, INSECURE, CHANNEL_1, CHANNEL_2 }

/**
 * One numbered diagnostic print. Every probe differs from the baseline in exactly one factor, so the
 * numbers that come out on paper identify the factor the printer cares about.
 */
class Probe(
    val number: Int,
    val factor: String,
    val payload: ByteArray,
    val link: ProbeLink = ProbeLink.STANDARD,
    val paced: Boolean = true,
    val settleMs: Long = CONNECT_SETTLE_MS,
    val drainMs: Long = DRAIN_MIN_MS,
)

/** [connectMs]/[writeMs] are null when that stage was not completed. */
data class ProbeResult(
    val number: Int,
    val factor: String,
    val bytes: Int,
    val connectMs: Long? = null,
    val writeMs: Long? = null,
    /** Bytes the printer had sent back by the end of the probe; null when that could not be read. */
    val receivedBytes: Int? = null,
    val error: String? = null,
) {
    val connected: Boolean get() = connectMs != null
    val sent: Boolean get() = writeMs != null
}

object PrinterProbes {
    const val COUNT = 13

    /** Probes 1..LINK_COUNT vary only the connection; the first one is the baseline. */
    private const val LINK_COUNT = 4
    private const val LONG_SETTLE_MS = 2_000L

    /** Lets the printer release the previous link before the next probe connects. */
    private const val GAP_MS = 1_500L

    private const val CELL_BYTES = 2
    private const val CELL_ROWS = 16
    private const val GLYPH_COLS = 3
    private const val GLYPH_ROWS = 5

    /** 3x5 digit glyphs, row by row. */
    private val DIGITS = arrayOf(
        "111101101101111", "010110010010111", "111001111100111", "111001111001111", "101101111001001",
        "111100111001111", "111100111101111", "111001001001001", "111101111101111", "111101111001111",
    )

    /** [label] turns a probe number into the ASCII text printed on its receipt. */
    fun build(mac: String, paperWidthMm: Int, timestamp: String, label: (Int) -> String): List<Probe> {
        fun receipt(
            n: Int,
            init: Boolean = true,
            styles: Boolean = true,
            cut: Boolean = true,
            eol: String = "\n",
        ) = TestReceipt.build(mac, paperWidthMm, timestamp, label(n), init, styles, cut, eol)

        return listOf(
            Probe(1, "baseline (standard)", receipt(1)),
            Probe(2, "link: insecure", receipt(2), link = ProbeLink.INSECURE),
            Probe(3, "link: channel 1", receipt(3), link = ProbeLink.CHANNEL_1),
            Probe(4, "link: channel 2", receipt(4), link = ProbeLink.CHANNEL_2),
            Probe(5, "payload: no cut command", receipt(5, cut = false)),
            Probe(6, "payload: no ESC @", receipt(6, init = false)),
            Probe(7, "payload: plain text, no commands", receipt(7, init = false, styles = false, cut = false)),
            Probe(8, "payload: CR LF line ends", receipt(8, eol = "\r\n")),
            Probe(9, "payload: image instead of text", imageReceipt(9)),
            Probe(10, "write: one block, no pacing", receipt(10), paced = false),
            Probe(11, "timing: 2 s before first byte", receipt(11), settleMs = LONG_SETTLE_MS),
            Probe(12, "timing: 10 s before closing", receipt(12), drainMs = DRAIN_MAX_MS),
            // Same as probe 1: tells a first-connection (wake-up) effect apart from a real factor.
            Probe(COUNT, "baseline repeated", receipt(COUNT)),
        )
    }

    /**
     * Runs [probes] in order, one attempt each. Stops after the link probes when the baseline link did
     * not connect, because every later probe uses that link.
     */
    suspend fun run(
        probes: List<Probe>,
        onStart: (Probe) -> Unit,
        send: suspend (Probe) -> ProbeResult,
    ): List<ProbeResult> {
        val results = ArrayList<ProbeResult>(probes.size)
        for ((index, probe) in probes.withIndex()) {
            if (index == LINK_COUNT && !results.first().connected) break
            if (index > 0) delay(GAP_MS)
            onStart(probe)
            results += send(probe)
        }
        return results
    }

    private fun imageReceipt(number: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x1B, '@'.code.toByte()))
        out.write(numberImage(number))
        out.write(byteArrayOf(0x0A, 0x0A, 0x0A))
        out.write(byteArrayOf(0x1D, 'V'.code.toByte(), 66, 0))
        return out.toByteArray()
    }

    /** GS v 0 raster image showing [number] in block digits (one blank column after each digit). */
    internal fun numberImage(number: Int): ByteArray {
        val digits = number.toString().map { DIGITS[it - '0'] }
        val widthBytes = digits.size * (GLYPH_COLS + 1) * CELL_BYTES
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x1D, 'v'.code.toByte(), '0'.code.toByte(), 0))
        out.write(byteArrayOf(widthBytes.toByte(), 0, (GLYPH_ROWS * CELL_ROWS).toByte(), 0))
        for (row in 0 until GLYPH_ROWS) {
            repeat(CELL_ROWS) {
                for (glyph in digits) {
                    for (col in 0..GLYPH_COLS) {
                        val on = col < GLYPH_COLS && glyph[row * GLYPH_COLS + col] == '1'
                        repeat(CELL_BYTES) { out.write(if (on) 0xFF else 0) }
                    }
                }
            }
        }
        return out.toByteArray()
    }
}
