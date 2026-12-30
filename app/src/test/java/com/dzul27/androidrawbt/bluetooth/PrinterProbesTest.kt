package com.dzul27.androidrawbt.bluetooth

import com.dzul27.androidrawbt.settings.Settings
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrinterProbesTest {
    private val mac = "DC:0D:51:AA:BB:CC"
    private val probes = PrinterProbes.build(mac, 80, "2026-12-30 10:00:00") { "TEST $it" }

    private fun ok(p: Probe) = ProbeResult(p.number, p.factor, p.payload.size, 1, 1, 0)

    /** Payload with the probe's own number removed, so payloads of different probes can be compared. */
    private fun content(p: Probe) = String(p.payload, Charsets.ISO_8859_1).replace("TEST ${p.number}\n", "")

    @Test
    fun everyProbeChangesExactlyOneFactor() {
        assertEquals((1..PrinterProbes.COUNT).toList(), probes.map { it.number })
        val base = probes.first()
        for (p in probes.drop(1).dropLast(1)) {
            val changed = listOf(
                p.link != base.link,
                p.paced != base.paced,
                p.settleMs != base.settleMs,
                p.drainMs != base.drainMs,
                content(p) != content(base),
            ).count { it }
            assertEquals("TEST ${p.number} ${p.factor}", 1, changed)
        }
        val repeat = probes.last()
        assertEquals(content(base), content(repeat))
        assertEquals(base.link, repeat.link)
    }

    @Test
    fun plainTextProbeHasNoPrinterCommands() {
        val plain = probes.single { it.factor.contains("plain text") }
        assertTrue(plain.payload.all { it >= 0x20 || it == '\n'.code.toByte() })
    }

    @Test
    fun imageHeaderMatchesItsDataLength() {
        for (n in listOf(9, 13)) {
            val image = PrinterProbes.numberImage(n)
            val width = image[4].toInt() and 0xFF
            val height = image[6].toInt() and 0xFF
            assertEquals(8 + width * height, image.size)
        }
    }

    @Test
    fun runsEveryProbeOnceEvenWhenLaterOnesFail() = runTest {
        val sent = mutableListOf<Int>()
        val results = PrinterProbes.run(probes, {}) { p ->
            sent += p.number
            if (p.number == 4) ProbeResult(4, p.factor, p.payload.size, error = "refused") else ok(p)
        }
        assertEquals((1..PrinterProbes.COUNT).toList(), sent)
        assertEquals(PrinterProbes.COUNT, results.size)
    }

    @Test
    fun stopsAfterLinkProbesWhenBaselineCannotConnect() = runTest {
        val results = PrinterProbes.run(probes, {}) { p ->
            if (p.link == ProbeLink.STANDARD) ProbeResult(p.number, p.factor, p.payload.size, error = "x") else ok(p)
        }
        assertEquals(listOf(1, 2, 3, 4), results.map { it.number })
    }

    @Test
    fun reportMarksPrintedNumbersAndHidesTheAddress() {
        val run = DiagnosticsRun(
            mac = mac,
            info = PrinterInfo("BP-ECO80D", "classic", "0x0680", listOf("00001101-0000-1000-8000-00805f9b34fb")),
            settings = Settings(printerMac = mac, paperWidthMm = 80),
            results = listOf(
                ProbeResult(1, "baseline", 230, 800, 15, 0),
                ProbeResult(2, "link: insecure", 230, error = "IOException: ${mac.lowercase()} refused"),
            ),
        )
        val report = PrinterDiagnostics.report(run, setOf(1), "0.1.5-beta", "Phone")
        assertTrue(report.lines().any { it.startsWith("TEST 1 ") && it.endsWith("printed: YES") })
        assertTrue(report.lines().any { it.startsWith("TEST 2 ") && it.contains("refused") && it.endsWith("printed: no") })
        assertFalse(report.contains("AA:BB:CC", ignoreCase = true))
        assertTrue(report.contains("DC:0D:51:xx:xx:xx"))
    }
}
