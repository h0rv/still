package co.horv.still

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

internal fun citySearchUrl(query: String) = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl()
    .newBuilder().addQueryParameter("name", query.trim()).addQueryParameter("count", "8")
    .addQueryParameter("language", "en").build().toString()

internal data class City(val name: String, val region: String, val latitude: Double, val longitude: Double)

private val unsafeLabel = Regex("[\\p{Cc}\\p{Cf}]")

internal fun parseCities(body: String): List<City>? = runCatching {
    val response = JSONObject(boundedJson(body))
    if (response.optBoolean("error")) return null
    if (!response.has("results")) return emptyList()
    val results = response.getJSONArray("results")
    (0 until minOf(results.length(), 8)).mapNotNull { index ->
        val entry = results.optJSONObject(index) ?: return@mapNotNull null
        fun label(key: String) = (entry.opt(key) as? String)?.trim()?.takeIf {
            it.isNotEmpty() && it.length <= 128 && !unsafeLabel.containsMatchIn(it)
        }
        val name = label("name") ?: return@mapNotNull null
        val country = label("country") ?: label("country_code") ?: return@mapNotNull null
        val latitude = entry.optDouble("latitude")
        val longitude = entry.optDouble("longitude")
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return@mapNotNull null
        val region = listOfNotNull(label("admin1"), country).distinct().joinToString(", ")
        City(name, region, latitude, longitude)
    }.distinct()
}.getOrNull()

// Reuse the registry's templates, refresh intervals and provider links for every city.
internal fun Source.forCity(city: City?, unit: String?): Source {
    val forecast = requireNotNull(url).toHttpUrl().newBuilder()
    if (city != null) {
        forecast.setQueryParameter("latitude", city.latitude.toString())
        forecast.setQueryParameter("longitude", city.longitude.toString())
    }
    // Celsius is Open-Meteo's default, as in the London quick pick.
    if (unit == "°F") forecast.setQueryParameter("temperature_unit", "fahrenheit")
    if (unit == "°C") forecast.removeAllQueryParameters("temperature_unit")
    val prefix = if (unit == null) "Sun · " else ""
    val label = if (city == null) title else (prefix + city.name).take(48).trimEnd { it.isWhitespace() || it.isHighSurrogate() }
    return copy(title = label, url = forecast.build().toString())
}

@Composable
internal fun CitySearch(items: List<Source>, sun: Boolean, config: Config, add: (Source) -> Unit) {
    var unit by remember { mutableStateOf(if (sun) null else "°F") }
    var query by remember { mutableStateOf("") }
    var request by remember { mutableStateOf<String?>(null) }
    var matches by remember { mutableStateOf<List<City>?>(null) }
    var failed by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val ready = query.trim().length >= 2 && request == null
    fun search() {
        if (!ready) return
        focus.clearFocus()
        request = query.trim()
        failed = false
        matches = null
    }
    LaunchedEffect(request) {
        val name = request ?: return@LaunchedEffect
        val body = fetchPublicJson(citySearchUrl(name))
        ensureActive()
        matches = body?.let(::parseCities)
        failed = matches == null
        request = null
    }
    OutlinedTextField(query, {
        query = it.take(100)
        request = null
        matches = null
        failed = false
    }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("City") },
        trailingIcon = { TextButton(::search, enabled = ready) { Text("Search") } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { search() }))
    Text("Search sends the city name to Open-Meteo.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (!sun) Choices(listOf("°F", "°C"), unit) { unit = it }
    val cities = matches
    when {
        request != null -> Text("Searching…")
        failed -> Text("Could not search cities. Try again.", color = MaterialTheme.colorScheme.error)
        cities == null -> {
            Text("Quick picks", style = MaterialTheme.typography.titleMedium)
            items.forEach { CatalogRow(it.forCity(null, unit), config, add) }
        }
        cities.isEmpty() -> Text("No cities found. Try another spelling.")
        else -> cities.forEach { city ->
            CatalogRow(items.first().forCity(city, unit), config, add, city.region, city.name)
        }
    }
}
