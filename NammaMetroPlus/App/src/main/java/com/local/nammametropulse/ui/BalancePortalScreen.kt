package com.local.nammametropulse.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.local.nammametropulse.domain.CardRules
import com.local.nammametropulse.domain.MetroCard

/** Whether [host] is the portal host or one of its subdomains. */
internal fun isPortalHost(host: String?, portalHost: String?): Boolean {
    if (host == null || portalHost == null) return false
    val h = host.lowercase()
    val p = portalHost.lowercase()
    return h == p || h.endsWith(".$p")
}

/**
 * JavaScript that types the card number into the first visible box that looks like a card-number field. It only
 * touches a box that is empty, never submits anything, and the number it carries is digits only.
 */
internal fun autofillScript(digits: String): String {
    require(digits.all { it.isDigit() }) { "Only digits may be injected" }
    return """
        (function(n) {
          var boxes = document.querySelectorAll('input:not([type=hidden]):not([type=password]):not([type=checkbox]):not([type=radio]):not([type=submit]):not([type=button])');
          var pattern = /card|ncmc|smart/i;
          var target = null;
          for (var i = 0; i < boxes.length; i++) {
            var b = boxes[i];
            var hint = (b.name || '') + ' ' + (b.id || '') + ' ' + (b.placeholder || '') + ' ' + (b.getAttribute('aria-label') || '');
            if (pattern.test(hint) && !b.value) { target = b; break; }
          }
          if (!target) return 'none';
          var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
          setter.call(target, n);
          target.dispatchEvent(new Event('input', { bubbles: true }));
          target.dispatchEvent(new Event('change', { bubbles: true }));
          return 'filled';
        })('$digits')
    """.trimIndent()
}

/**
 * The official balance and top-up portal, inside the app. The card number was copied to the clipboard before this
 * screen opened, and the page is offered the number when it loads. Only the configured portal host (and its
 * subdomains) can be browsed here; links to other sites are blocked. The money itself is read off the page by the
 * commuter, who then types it into the wallet with "Update balance".
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BalancePortalScreen(card: MetroCard, portalUrl: String, onClose: () -> Unit, onUpdateBalance: () -> Unit) {
    val address = remember(portalUrl) { Uri.parse(portalUrl.trim()) }
    val portalHost = address.host
    val isUsable = address.scheme.equals("https", ignoreCase = true) && portalHost != null
    var status by remember { mutableStateOf("Card number copied. Paste it if it is not filled in for you.") }
    var webView by remember { mutableStateOf<WebView?>(null) }

    fun fill(view: WebView) {
        view.evaluateJavascript(autofillScript(CardRules.digitsOnly(card.cardNumber))) { result ->
            status = if (result.contains("filled")) {
                "Card number filled in. Check it, then carry on in the page."
            } else {
                "Could not find the card number box. The number is copied: paste it."
            }
        }
    }

    BackHandler {
        val view = webView
        if (view != null && view.canGoBack()) view.goBack() else onClose()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) { Text("✕ Close", fontWeight = FontWeight.Bold) }
                Column(Modifier.weight(1f)) {
                    Text(card.nickname, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(portalHost ?: "no address", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { webView?.reload() }) { Text("Reload") }
            }
        }

        if (!isUsable) {
            Text(
                "The portal address must be an https address. Change it in the wallet settings.",
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(16.dp),
            )
        } else {
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.setSupportMultipleWindows(false)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val allowed = request.url.scheme == "https" && isPortalHost(request.url.host, portalHost)
                                if (!allowed) status = "Blocked a link to ${request.url.host ?: "another site"}: only $portalHost can be opened here."
                                return !allowed
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                if (isPortalHost(url?.let { Uri.parse(it).host }, portalHost)) fill(view)
                            }
                        }
                        webView = this
                        loadUrl(portalUrl.trim())
                    }
                },
                onRelease = { view ->
                    view.stopLoading()
                    view.destroy()
                    webView = null
                },
            )
        }

        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(status, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { webView?.let(::fill) }, enabled = isUsable) { Text("Fill number again") }
                    Button(onClick = onUpdateBalance) { Text("Update balance", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}
