package com.dzul27.androidrawbt.bluetooth

import android.content.Context
import android.os.Build
import com.dzul27.androidrawbt.BuildConfig
import com.dzul27.androidrawbt.core.ActivityLog
import com.dzul27.androidrawbt.printing.PrintQueue
import com.dzul27.androidrawbt.settings.Settings
import java.time.LocalDateTime

/** What Android knows about the paired printer. */
data class PrinterInfo(val name: String?, val type: String, val deviceClass: String, val services: List<String>)

data class DiagnosticsRun(
    val mac: String,
    val info: PrinterInfo,
    val settings: Settings,
    val results: List<ProbeResult>,
)

object PrinterDiagnostics {
    /** Prints all probes while holding the print queue, so no POS job can slip in between them. */
    suspend fun run(
        context: Context,
        mac: String,
        settings: Settings,
        label: (Int) -> String,
        onStart: (Probe) -> Unit,
    ): DiagnosticsRun {
        val transport = BluetoothPrinterTransport(context)
        val info = BluetoothDevices(context).describe(mac)
        ActivityLog.info(
            "Diagnostics: type=${info.type}, class=${info.deviceClass}, services=${info.services.joinToString()}",
        )
        val timestamp = LocalDateTime.now().format(TestPrint.timestampFormat)
        val probes = PrinterProbes.build(mac, settings.paperWidthMm, timestamp, label)
        val results = PrintQueue.exclusive {
            PrinterProbes.run(probes, onStart) { probe ->
                transport.probe(mac, probe).also { ActivityLog.info("Diagnostics: ${describe(it)}") }
            }
        }
        return DiagnosticsRun(mac, info, settings, results)
    }

    /** Shareable plain-text report. The printer address is masked and no print job content is included. */
    fun report(run: DiagnosticsRun, printed: Set<Int>): String = report(
        run = run,
        printed = printed,
        appVersion = BuildConfig.VERSION_NAME,
        phone = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
    )

    internal fun report(run: DiagnosticsRun, printed: Set<Int>, appVersion: String, phone: String): String {
        val masked = maskMac(run.mac)
        val text = buildString {
            appendLine("AndroidRawBT printer report")
            appendLine("App: $appVersion")
            appendLine("Phone: $phone")
            appendLine("Printer: ${run.info.name ?: "(unnamed)"} ($masked)")
            appendLine("Bluetooth: type=${run.info.type}, class=${run.info.deviceClass}")
            appendLine("Services: ${run.info.services.joinToString().ifEmpty { "none reported" }}")
            appendLine("Settings: method=${run.settings.btConnectMode}, paper=${run.settings.paperWidthMm} mm")
            appendLine("Paper output as confirmed by the user:")
            for (r in run.results) {
                appendLine("${describe(r)} | printed: ${if (r.number in printed) "YES" else "no"}")
            }
        }
        // Android error texts may quote the address.
        return text.replace(run.mac, masked, ignoreCase = true)
    }

    private fun describe(r: ProbeResult): String = buildString {
        append("TEST ${r.number} ${r.factor}")
        append(if (r.connected) " | connected ${r.connectMs} ms" else " | not connected")
        if (r.sent) {
            append(" | sent ${r.bytes} B in ${r.writeMs} ms")
            append(" | received ${r.receivedBytes?.let { "$it B" } ?: "unreadable"}")
        }
        if (r.error != null) append(" | error: ${r.error}")
    }

    /** Keeps the vendor half, which identifies the Bluetooth module maker, and hides the unique half. */
    private fun maskMac(mac: String): String = mac.take(8) + ":xx:xx:xx"
}
