package com.hydropulse.UI

import android.content.Context
import android.content.Intent
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hydropulse.Data.HealthReport
import com.hydropulse.Data.Level
import java.time.LocalDate

@Composable
fun ReportScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val report by vm.report.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()

    Section("Health report · $today") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Overall", style = MaterialTheme.typography.titleMedium)
            Pill(report.verdict.label, report.verdict, big = true)
        }
        Text(report.narrative)
    }
    report.cards.forEach { card ->
        Section(card.title, trailing = { Pill(card.level.label, card.level) }) {
            Text(card.headline, fontWeight = FontWeight.SemiBold)
            Hint(card.detail)
        }
    }
    Section("Export") {
        ExportBar(vm, ExportKind.REPORT)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { shareText(context, report, today) }) { Text("Share text") }
            OutlinedButton(onClick = { printReport(context, report, today) }) { Text("Print / PDF") }
        }
        Hint("This report is for self-tracking, not a diagnosis.")
    }
}

private fun plainText(report: HealthReport, date: LocalDate): String = buildString {
    appendLine("HydroPulse health report — $date")
    appendLine("Overall: ${report.verdict.label}")
    appendLine(report.narrative)
    report.cards.forEach { appendLine("\n${it.title} [${it.level.label}]\n${it.headline}\n${it.detail}") }
}

private fun shareText(context: Context, report: HealthReport, date: LocalDate) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, "HydroPulse report $date")
        .putExtra(Intent.EXTRA_TEXT, plainText(report, date))
    context.startActivity(Intent.createChooser(send, "Share report"))
}

private fun esc(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

private fun hex(level: Level) = "#%06X".format(levelColor(level).toArgb() and 0xFFFFFF)

// Held until printing starts; a WebView that is garbage-collected mid-load never prints.
private var printView: WebView? = null

private fun printReport(context: Context, report: HealthReport, date: LocalDate) {
    val pill = { level: Level -> "<span style='background:${hex(level)};color:#fff;border-radius:10px;padding:2px 10px'>${level.label}</span>" }
    val html = buildString {
        append("<html><body style='font-family:sans-serif;padding:16px'>")
        append("<h2 style='color:#0A6CB4'>HydroPulse health report — $date</h2>")
        append("<p><b>Overall:</b> ${pill(report.verdict)}</p><p>${esc(report.narrative)}</p>")
        report.cards.forEach {
            append("<div style='border:1px solid #B7C9D8;border-radius:10px;padding:10px;margin:8px 0'>")
            append("<b>${esc(it.title)}</b> ${pill(it.level)}<br>${esc(it.headline)}<br><small>${esc(it.detail)}</small></div>")
        }
        append("<p><small>For self-tracking, not a diagnosis.</small></p></body></html>")
    }
    val view = WebView(context)
    printView = view
    view.webViewClient = object : WebViewClient() {
        override fun onPageFinished(webView: WebView, url: String?) {
            val manager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
            manager.print("HydroPulse report $date", webView.createPrintDocumentAdapter("HydroPulse_$date"), PrintAttributes.Builder().build())
            printView = null
        }
    }
    view.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
}
