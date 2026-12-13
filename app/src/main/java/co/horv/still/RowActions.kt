package co.horv.still

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun RemovableRow(remove: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState(positionalThreshold = { it * .4f })
    SwipeToDismissBox(state, modifier = Modifier.semantics {
        customActions = listOf(CustomAccessibilityAction("Remove") { remove(); true })
    }, enableDismissFromEndToStart = false, onDismiss = { remove() }, backgroundContent = {
        Box(Modifier.fillMaxSize().padding(start = 10.dp), contentAlignment = Alignment.CenterStart) {
            Text("Remove", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }) {
        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) { content() }
    }
}

@Composable
fun RowActions(config: Config, update: (Config) -> Unit, content: @Composable ((String) -> Unit) -> Unit) {
    val context = LocalContext.current
    val host = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(config)
    val save by rememberUpdatedState(update)
    fun remove(id: String) {
        val before = current
        if (id !in before.order) return
        val title = before.sources[id]?.title ?: GAP
        save(before.removeRow(id))
        if (id in before.sources) {
            context.getSharedPreferences("source-cache", Context.MODE_PRIVATE).edit()
                .remove(id).remove("$id.time").remove("$id.source").apply()
        }
        host.currentSnackbarData?.dismiss()
        scope.launch {
            if (host.showSnackbar("$title removed", "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                save(current.restoreRow(before, id))
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        content(::remove)
        SnackbarHost(host, Modifier.align(Alignment.BottomCenter))
    }
}
