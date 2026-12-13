package co.horv.still

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

private fun Context.settings(detail: Intent, fallback: String) {
    if (runCatching { startActivity(detail) }.isSuccess) return
    runCatching { startActivity(Intent(fallback)) }.onFailure {
        Toast.makeText(this, "Open Special app access in Settings", Toast.LENGTH_SHORT).show()
    }
}

fun requestUsageAccess(context: Context) {
    val action = Settings.ACTION_USAGE_ACCESS_SETTINGS
    context.settings(Intent(action, Uri.parse("package:${context.packageName}")), action)
}

fun Context.requestMediaAccess() {
    val detail = if (Build.VERSION.SDK_INT >= 30) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(this, MediaAccess::class.java).flattenToString())
    } else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    settings(detail, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
}

@Composable
fun mediaAllowed(): Boolean {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.hasMediaAccess()) }
    LifecycleResumeEffect(context) {
        allowed = context.hasMediaAccess()
        onPauseOrDispose { }
    }
    return allowed
}
