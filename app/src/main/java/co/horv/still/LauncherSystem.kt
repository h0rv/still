package co.horv.still

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Watch for package changes rather than reading every app label on each trip home.
@Composable
fun installedApps(active: Boolean): Map<String, String>? {
    val context = LocalContext.current
    val launcher = remember { context.getSystemService(LauncherApps::class.java) }
    var dirty by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableIntStateOf(-1) }
    var apps by remember { mutableStateOf<Map<String, String>?>(null) }
    DisposableEffect(launcher) {
        val callback = object : LauncherApps.Callback() {
            private fun changed(user: UserHandle) { if (user == Process.myUserHandle()) dirty++ }
            override fun onPackageAdded(name: String, user: UserHandle) = changed(user)
            override fun onPackageRemoved(name: String, user: UserHandle) = changed(user)
            override fun onPackageChanged(name: String, user: UserHandle) = changed(user)
            override fun onPackagesAvailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = changed(user)
            override fun onPackagesUnavailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = changed(user)
        }
        launcher.registerCallback(callback)
        onDispose { launcher.unregisterCallback(callback) }
    }
    LaunchedEffect(active, dirty) {
        if (!active || loaded == dirty) return@LaunchedEffect
        val version = dirty
        apps = withContext(Dispatchers.IO) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val pm = context.packageManager
            pm.queryIntentActivities(query, 0).filter { it.activityInfo.packageName != context.packageName }
                .associate { ComponentName(it.activityInfo.packageName, it.activityInfo.name).flattenToString() to it.loadLabel(pm).toString() }
        }
        loaded = version
    }
    return apps
}

private fun Context.isHome(): Boolean {
    if (Build.VERSION.SDK_INT >= 29) {
        val roles = getSystemService(RoleManager::class.java)
        if (roles.isRoleAvailable(RoleManager.ROLE_HOME)) return roles.isRoleHeld(RoleManager.ROLE_HOME)
    }
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    return packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName
}

/** Android owns the chooser. Returning from it is not proof that we were selected. */
@Composable
fun homeChooser(active: Boolean, directLaunch: Boolean, open: (Intent) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("device", Context.MODE_PRIVATE) }
    var defaultHome by remember { mutableStateOf(context.isHome()) }
    val request = rememberLauncherForActivityResult(StartActivityForResult()) { defaultHome = context.isHome() }
    fun settings() = open(Intent(Settings.ACTION_HOME_SETTINGS))
    fun choose() {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = context.getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
                try {
                    request.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
                    return
                } catch (_: android.content.ActivityNotFoundException) { /* Some ROMs only provide Settings. */ }
            }
        }
        settings()
    }
    LaunchedEffect(active, directLaunch) {
        if (!active) return@LaunchedEffect
        defaultHome = context.isHome()
        if (directLaunch && !prefs.getBoolean("offeredHome", false)) {
            prefs.edit().putBoolean("offeredHome", true).apply()
            if (!defaultHome && Build.VERSION.SDK_INT >= 29) choose()
        }
    }
    return if (defaultHome) null else ::settings
}
