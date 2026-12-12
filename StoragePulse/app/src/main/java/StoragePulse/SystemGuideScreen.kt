package com.astrome.storagepulse

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private fun openSystemScreen(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (ignored: ActivityNotFoundException) {
            // No settings app available; nothing else we can do.
        }
    }
}

@Composable
private fun guideBullet(title: String, body: String, accent: Color? = null) {
    val palette = PulseTheme.palette
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = accent ?: palette.textPrimary,
        )
        Text(body, style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
    }
}

/** Browser & System Guide tab. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun systemGuideScreen(modifier: Modifier = Modifier) {
    val palette = PulseTheme.palette
    val context = LocalContext.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "guideBrowserData") {
            pulseCard {
                sectionHeader(Icons.Default.Info, "Clearing browser data", "What each option really removes")
                guideBullet("Cache", "Stored copies of images and scripts. Safe to clear; pages just load a little slower once.")
                guideBullet("Cookies & site data", "Keep you signed in and remember site preferences. Clearing them signs you out of sites.")
                guideBullet("Browsing history", "The list of pages you visited. Clearing it does not free much space.")
                guideBullet(
                    "Saved passwords",
                    "Your stored logins. Never tick \"Saved passwords\" when clearing browser data. This can't be undone.",
                    accent = palette.warning,
                )
            }
        }

        item(key = "guideCacheVsStorage") {
            pulseCard {
                sectionHeader(Icons.Default.Lock, "Clear cache vs. Clear storage", "Be careful with sensitive apps")
                guideBullet(
                    "Clear cache",
                    "Removes only temporary files the app can rebuild. Use this for banking, authenticator, messaging and password-manager apps.",
                    accent = palette.primary,
                )
                guideBullet(
                    "Clear storage / Clear data",
                    "Wipes accounts, logins, local databases and offline keys, like resetting the app. On authenticators or chat apps without a backup, the loss can be permanent.",
                    accent = palette.warning,
                )
            }
        }

        item(key = "guideSandbox") {
            pulseCard {
                sectionHeader(Icons.Default.Warning, "Why other apps' caches are off limits", "Android's sandbox, not a bug")
                Text(
                    "Each app's cache lives in its private /data/data folder, and since Android 11 the Android/data and " +
                        "Android/obb folders are blocked for third-party apps. StoragePulse stays within what you grant " +
                        "through the system folder picker. To clear another app's cache, use the system screens below: " +
                        "All apps > pick the app > Storage > Clear cache.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                )
            }
        }

        item(key = "guideRam") {
            pulseCard {
                sectionHeader(Icons.Default.Memory, "How RAM cleaning works", "Honest expectations")
                Text(
                    "Android keeps recently used apps cached in RAM on purpose so they reopen fast, and it frees that memory " +
                        "automatically when needed. Clean RAM only asks Android to stop background processes of ordinary " +
                        "apps. Foreground apps, system services and saved credentials are never touched, and stopped apps " +
                        "may restart by themselves.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                )
            }
        }

        item(key = "guideShortcuts") {
            pulseCard {
                sectionHeader(Icons.Default.Settings, "System shortcuts", "Open Android's own tools")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    shortcutButton("Storage settings", Icons.Default.Storage) {
                        openSystemScreen(context, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
                    }
                    shortcutButton("Free up space", Icons.Default.Storage) {
                        openSystemScreen(context, Intent(StorageManager.ACTION_MANAGE_STORAGE))
                    }
                    shortcutButton("All apps (clear cache)", Icons.Default.Settings) {
                        openSystemScreen(context, Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS))
                    }
                    shortcutButton("StoragePulse app info", Icons.Default.Info) {
                        openSystemScreen(
                            context,
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun shortcutButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val palette = PulseTheme.palette
    OutlinedButton(onClick = onClick, shape = RoundedCornerShape(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = palette.primary, modifier = Modifier.size(16.dp))
            Text(label, color = palette.textPrimary)
        }
    }
}
