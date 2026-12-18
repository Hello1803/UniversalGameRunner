package com.gamerunner.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import com.gamerunner.compat.CompatibilityScanner
import com.gamerunner.storage.GameInfo

/** Advisory compatibility report, matched to launcher styling. */
object CompatibilityUi {
    fun show(activity: Activity, game: GameInfo, report: CompatibilityScanner.Report?, play: () -> Unit) {
        val panel = LanRoomPanel(activity, "Compatibility check", game.name)
        if (report == null) {
            panel.text("The package was imported, but the dependency scan could not complete.", color = LauncherUi.danger)
        } else {
            val count = report.findings.size
            val clean = count == 0 && !report.limited
            val summary = when {
                clean -> "No obvious dependency issues"
                count == 0 -> "Partial scan"
                count == 1 -> "1 potential issue"
                else -> "$count potential issues"
            }
            panel.status(summary)
            panel.text("Entry: ${game.entry} · ${report.filesScanned} source files checked")
            if (report.limited) panel.text("Scan limit reached; some source or references were not inspected.")
            if (count > 0) {
                report.findings.forEach { finding ->
                    panel.text(finding.kind, 15f, LauncherUi.danger, true)
                    panel.text(finding.detail, 14f, LauncherUi.ink)
                    panel.text(finding.source, 12f, LauncherUi.muted)
                }
            }
            panel.text("Static inspection is advisory. Dynamic requests and device-specific behavior may only be detected while playing.")
        }
        panel.button("Play game", true) { panel.dialog.dismiss(); play() }
        if (report != null) panel.button("Copy report") {
            val text = buildString {
                appendLine("Compatibility: ${game.name}")
                appendLine("Entry: ${game.entry}; scanned ${report.filesScanned}; partial: ${report.limited}")
                report.findings.forEach { appendLine("${it.kind}: ${it.detail} (${it.source})") }
                if (report.findings.isEmpty()) appendLine("No obvious dependency issues.")
            }
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Game compatibility", text))
            Toast.makeText(activity, "Report copied", Toast.LENGTH_SHORT).show()
        }
        panel.show()
    }
}
