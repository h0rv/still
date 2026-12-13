package co.horv.still

import android.app.Activity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun instrument(weight: FontWeight) = Font(R.font.instrument, weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

val fonts = mapOf(
    "Instrument" to FontFamily(instrument(FontWeight.Normal), instrument(FontWeight.Medium),
        instrument(FontWeight.SemiBold), instrument(FontWeight.Bold)),
    "Mono" to FontFamily(Font(R.font.mono)), "Serif" to FontFamily.Serif
)

private val ink = Color(0xFF19281D)
private val ivory = Color(0xFFF7F5E9)
private val pine = Color(0xFF10271E)
private val monochrome = darkColorScheme(
    primary = Color.White, onPrimary = Color.Black, secondary = Color.White, onSecondary = Color.Black,
    background = Color.Black, onBackground = Color.White, surface = Color.Black, onSurface = Color.White,
    surfaceTint = Color.White, surfaceContainer = Color.Black, surfaceContainerHigh = Color(0xFF181818),
    surfaceVariant = Color(0xFF181818), onSurfaceVariant = Color(0xFFBDBDBD),
    outline = Color(0xFF888888), outlineVariant = Color(0xFF444444)
)
private val light = lightColorScheme(primary = Color(0xFF155637), surface = ivory, onSurface = ink,
    surfaceContainerHigh = ivory, onSurfaceVariant = Color(0xFF48554B), outline = Color(0xFF838A80))
private val dark = darkColorScheme(primary = Color(0xFFB6E6BD), surface = pine, onSurface = ivory,
    surfaceContainerHigh = Color(0xFF193326), onSurfaceVariant = Color(0xFFCCD5C8), outline = Color(0xFF869A8E))

@Composable
fun StillTheme(config: Config, photo: Boolean, content: @Composable () -> Unit) {
    val background = Color(android.graphics.Color.parseColor("#${config.colors.getValue("Background")}"))
    val useDark = photo || background.luminance() < 0.4f
    val view = LocalView.current
    SideEffect {
        val window = (view.context as Activity).window
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = photo || background != Color.Black
        }
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !useDark
            isAppearanceLightNavigationBars = !useDark
        }
    }
    val typography = remember(config.font) {
        val family = fonts.getValue(config.font)
        fun type(size: Int, height: Int, weight: FontWeight, tracking: Double) = TextStyle(
            fontFamily = family, fontSize = size.sp, lineHeight = height.sp, fontWeight = weight,
            letterSpacing = if (config.font == "Instrument") tracking.sp else 0.sp)
        Typography(
            headlineMedium = type(32, 38, FontWeight.Bold, -1.4),
            headlineSmall = type(26, 32, FontWeight.Bold, -0.9),
            titleLarge = type(22, 28, FontWeight.SemiBold, -0.7),
            titleMedium = type(19, 25, FontWeight.SemiBold, -0.5),
            bodyLarge = type(18, 24, FontWeight.Medium, -0.35),
            bodyMedium = type(16, 22, FontWeight.Normal, -0.15),
            bodySmall = type(14, 19, FontWeight.Medium, -0.1),
            labelLarge = type(16, 21, FontWeight.SemiBold, -0.3),
            labelMedium = type(14, 19, FontWeight.Medium, -0.1)
        )
    }
    val scheme = when {
        !photo && background == Color.Black -> monochrome
        useDark -> dark
        else -> light
    }
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}

@Composable
fun SectionTitle(title: String) {
    Text(title, Modifier.padding(top = 22.dp, bottom = 6.dp), style = MaterialTheme.typography.titleLarge)
}

@Composable
fun ColorRow(name: String, hex: String, change: (String) -> Unit) {
    var draft by remember(hex) { mutableStateOf(hex) }
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp).background(Color(android.graphics.Color.parseColor("#$hex")), CircleShape)
            .border(1.dp, scheme.outline, CircleShape))
        Text(name, Modifier.weight(1f).padding(start = 12.dp))
        Text("#", color = scheme.onSurfaceVariant)
        BasicTextField(draft, { raw ->
            val input = raw.removePrefix("#").uppercase()
            if (input.matches(Regex("[A-F0-9]{0,6}"))) {
                draft = input
                if (input.length == 6) change(input)
            }
        }, Modifier.width(96.dp).onFocusChanged { if (!it.isFocused) draft = hex }
            .semantics { contentDescription = "$name hex color" }.padding(vertical = 12.dp),
            singleLine = true, cursorBrush = SolidColor(scheme.primary),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface))
    }
}

// Let the pressed background extend into the gutter without moving the label.
fun Modifier.pressBounds() = layout { measurable, constraints ->
    val inset = 10.dp.roundToPx()
    val row = measurable.measure(constraints.copy(
        minWidth = constraints.minWidth + inset,
        maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + inset else constraints.maxWidth
    ))
    layout(row.width - inset, row.height) { row.placeRelative(-inset, 0) }
}.clip(RoundedCornerShape(10.dp))

@Composable
fun ToggleRow(label: String, checked: Boolean, modifier: Modifier = Modifier,
              edit: (() -> Unit)? = null, toggle: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.heightIn(min = 48.dp).pressBounds()
        .semantics { toggleableState = ToggleableState(checked) }
        .combinedClickable(role = Role.Checkbox, onClick = { toggle(!checked) },
            onLongClickLabel = if (edit != null) "Edit app" else null, onLongClick = edit)
        .padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (checked) scheme.onSurface else scheme.onSurfaceVariant)
        if (checked) Canvas(Modifier.padding(horizontal = 10.dp).size(18.dp)) {
            val corner = Offset(size.width * .37f, size.height * .76f)
            drawLine(scheme.primary, Offset(size.width * .1f, center.y), corner, 2.dp.toPx(), StrokeCap.Round)
            drawLine(scheme.primary, corner, Offset(size.width * .91f, size.height * .21f), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
fun Choices(labels: Collection<String>, selected: String?, choose: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        labels.forEach { label ->
            val active = label == selected
            Column(Modifier.pressBounds().selectable(active, role = Role.RadioButton) { choose(label) }
                .padding(horizontal = 10.dp).heightIn(min = 48.dp).width(IntrinsicSize.Max), verticalArrangement = Arrangement.Center) {
                Text(label, color = if (active) scheme.primary else scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.padding(top = 4.dp).fillMaxWidth().height(2.dp)
                    .background(if (active) scheme.primary else Color.Transparent))
            }
        }
    }
}
