package co.horv.still

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Backup(config: Config, restore: (Config) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Config?>(null) }
    fun report(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    val export = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(config.encode()) }
                }
                report("Settings exported")
            } catch (_: Exception) { report("Could not export settings") }
        }
    }
    val import = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                pending = withContext(Dispatchers.IO) {
                    val input = requireNotNull(context.contentResolver.openInputStream(uri))
                    val text = input.bufferedReader().use { reader ->
                        val buffer = CharArray(4096)
                        buildString {
                            while (true) {
                                val size = reader.read(buffer)
                                if (size < 0) break
                                require(length + size <= 1_048_576)
                                append(buffer, 0, size)
                            }
                        }
                    }
                    Config.decode(text)
                }
            } catch (_: Exception) { report("Could not read Still settings") }
        }
    }
    Row {
        TextButton({ export.launch("still.json") }) { Text("Export") }
        TextButton({ import.launch(arrayOf("application/json", "text/plain")) }) { Text("Import") }
    }
    pending?.let { settings ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text("Replace settings?") },
            text = { Text("Importing replaces your settings and clears your wallpaper." +
                if (settings.sources.values.any { it.url != null }) " Review online sources before enabling them." else "") },
            confirmButton = { TextButton({ restore(settings); pending = null }) { Text("Replace") } },
            dismissButton = { TextButton({ pending = null }) { Text("Cancel") } })
    }
}
