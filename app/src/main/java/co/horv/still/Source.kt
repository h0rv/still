package co.horv.still

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

const val MAX_SOURCES = 12
private val token = Regex("""\{([A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)*)(?:\|(time|days|date|round))?\}""")
private val unsafeText = Regex("[\\p{Cc}\\p{Cf}]")

// A source describes text, never code. First template with all its fields wins.
data class Source(val title: String, val values: List<String>, val url: String? = null,
                  val link: String? = null, val minutes: Int = 15, val date: String? = null,
                  val zone: String? = null) {
    // Reserved values are whole local sources, never fields in a template.
    val device = DeviceStat.entries.firstOrNull { values.singleOrNull() == it.marker }

    init {
        require(title.isNotBlank() && title.length <= 48 && !unsafeText.containsMatchIn(title))
        require(minutes in 1..1440 && values.size in 1..5)
        if (device != null) {
            require(title == device.title && url == null && link == null && date == null && zone == null)
        } else values.forEach {
            require(it.isNotBlank() && it.length <= 256 && !unsafeText.containsMatchIn(it))
            val literal = token.replace(it, "")
            require('{' !in literal && '}' !in literal)
        }
        for (address in listOfNotNull(url, link)) {
            val parsed = address.toHttpUrl()
            require(address.length <= 2048 && parsed.isHttps && parsed.port == 443 && parsed.username.isEmpty() &&
                parsed.password.isEmpty() && parsed.host.contains('.') && !parsed.host.endsWith(".local") &&
                parsed.host.any(Char::isLetter) && !unsafeText.containsMatchIn(address))
        }
        date?.let { LocalDate.parse(it) }
        zone?.let { ZoneId.of(it) }
        if (url == null && device == null) require(render() != null)
    }

    fun json() = JSONObject().apply {
        put("title", title); put("value", if (values.size == 1) values.first() else JSONArray(values))
        put("url", url); put("link", link); put("date", date); put("zone", zone)
        if (url != null) put("minutes", minutes)
    }

    fun render(body: String? = null, today: LocalDate = LocalDate.now(), use24: Boolean = true): String? {
        if (device != null) return null
        val root = if (body == null) JSONObject().put("date", date) else JSONTokener(boundedJson(body)).nextValue()
        for (pattern in values) {
            var missing = false
            val result = token.replace(pattern) { match ->
                val (path, format) = match.destructured
                var node: Any? = root
                for (part in path.split('.')) {
                    node = when (val parent = node) {
                        is JSONObject -> parent.opt(part)
                        is JSONArray -> parent.opt(part.toIntOrNull() ?: -1)
                        else -> null
                    }
                }
                val raw = when (node) { is Number, is Boolean, is String -> node.toString().take(256); else -> "" }
                // Older copies of the SEPTA catalog omitted |time.
                val legacyDeparture = format.isEmpty() && path == "0.orig_departure_time" &&
                    url?.startsWith("https://api.septa.org/api/NextToArrive/") == true
                val text = runCatching { format(raw, if (legacyDeparture) "time" else format, today, use24) }.getOrNull()
                if (text.isNullOrBlank()) missing = true
                text.orEmpty()
            }
            if (!missing) return unsafeText.replace(result, " ").trim().take(128)
        }
        return null
    }

    private fun format(raw: String, kind: String, today: LocalDate, use24: Boolean): String = when (kind) {
        "time" -> formatSourceTime(raw, zone, use24)
        "date" -> LocalDate.parse(raw.substringBefore('T')).format(DateTimeFormatter.ofPattern("MMM d"))
        "days" -> when (val days = ChronoUnit.DAYS.between(today, LocalDate.parse(raw.substringBefore('T')))) {
            0L -> "Today"; 1L -> "Tomorrow"; -1L -> "Yesterday"
            else -> if (days > 0) "$days days" else "${-days} days ago"
        }
        "round" -> Math.round(raw.toDouble()).toString()
        else -> raw
    }

    companion object {
        fun pasted(raw: String): Source {
            require(raw.length <= 8192)
            val text = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            return parse(JSONObject(boundedJson(text)))
        }

        fun parse(json: JSONObject): Source {
            require(json.keys().asSequence().all { it in setOf("title", "value", "url", "link", "minutes", "date", "zone") })
            fun optional(key: String) = if (json.has(key)) json.get(key) as String else null
            val value = json.get("value")
            val values = if (value is JSONArray) List(value.length()) { value.get(it) as String } else listOf(value as String)
            return Source(json.get("title") as String, values, optional("url"), optional("link"),
                if (json.has("minutes")) json.get("minutes") as Int else 15, optional("date"), optional("zone"))
        }
    }
}

// Android's JSONTokener descends recursively. Reject deeply nested input before parsing it.
internal fun boundedJson(text: String): String {
    var depth = 0
    var quoted = false
    var escaped = false
    for (char in text) {
        when {
            escaped -> escaped = false
            quoted && char == '\\' -> escaped = true
            char == '"' -> quoted = !quoted
            quoted -> continue
            char == '[' || char == '{' -> require(++depth <= 48)
            char == ']' || char == '}' -> require(--depth >= 0)
            char == '\'' || char == '/' || char == '#' -> error("Expected standard JSON")
        }
    }
    require(!quoted && depth == 0)
    return text
}

fun Config.addSource(source: Source): Config {
    require(sources.size < MAX_SOURCES && order.size < MAX_ROWS)
    val id = "source:${UUID.randomUUID()}"
    val position = sourcePosition()
    return copy(order = order.toMutableList().apply { add(position, id) }, sources = sources + (id to source))
}

fun Config.removeSource(id: String) = if (id in sources) removeRow(id) else this
