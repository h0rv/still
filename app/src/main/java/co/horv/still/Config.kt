package co.horv.still

import org.json.JSONArray
import org.json.JSONObject

val paper = mapOf("Background" to "F7F5E9", CLOCK to "155637", DATE to "19281D", "Apps" to "19281D", PLAYER to "19281D")
val forest = paper.mapValues { if (it.key == "Background") "10271E" else "F7F5E9" }
val amoled = paper.mapValues { if (it.key == "Background") "000000" else "FFFFFF" }
val palettes = mapOf("AMOLED" to amoled, "Paper" to paper, "Forest" to forest)

enum class Motion(val millis: Int) { Off(0), Quick(145), Gentle(230) }

data class Config(
    val order: List<String> = defaults,
    val hidden: Set<String> = emptySet(),
    val colors: Map<String, String> = amoled,
    val font: String = "Instrument",
    val names: Map<String, String> = emptyMap(),
    val excluded: Set<String> = emptySet(),
    val dots: Set<String> = emptySet(),
    val left: String = "",
    val right: String = "",
    val sources: Map<String, Source> = emptyMap(),
    val motion: Motion = Motion.Quick,
    val dotsEnabled: Boolean = dots.isNotEmpty(),
    val lowercase: Boolean = false,
    val autoLaunch: Boolean = false,
    val coverArt: Boolean = false,
    val hideOffseason: Boolean = true,
    val clockFormat: ClockFormat = ClockFormat.System,
    val compactHeader: Boolean = true
) {
    fun label(name: String) = if (lowercase) name.lowercase() else name

    fun autoTarget(query: String, matches: List<String>): String? =
        if (autoLaunch && query.isNotBlank()) matches.singleOrNull() else null

    fun encode(): String = JSONObject().apply {
        put("version", 1)
        put("order", JSONArray(order))
        put("hidden", JSONArray(hidden))
        put("colors", JSONObject(colors))
        put("font", font)
        put("names", JSONObject(names))
        put("excluded", JSONArray(excluded))
        put("dots", JSONArray(dots))
        put("dotsEnabled", dotsEnabled)
        put("motion", motion.name)
        put("lowercase", lowercase)
        put("autoLaunch", autoLaunch)
        put("coverArt", coverArt)
        put("hideOffseason", hideOffseason)
        put("clockFormat", clockFormat.name)
        put("compactHeader", compactHeader)
        put("left", left)
        put("right", right)
        put("sources", JSONObject(sources.mapValues { it.value.json() }))
    }.toString(2)

    fun matches(apps: Map<String, String>, query: String, manage: Boolean): List<String> =
        apps.keys.filter { id ->
            (manage || id !in excluded) && (apps.getValue(id).contains(query.trim(), true) || names[id]?.contains(query.trim(), true) == true)
        }.sortedBy { (names[it] ?: apps.getValue(it)).lowercase() }

    companion object {
        fun decode(text: String): Config {
            val json = JSONObject(boundedJson(text))
            require(json.getInt("version") == 1)
            fun list(key: String): List<String> {
                val array = json.getJSONArray(key)
                return List(array.length()) { array.get(it) as String }
            }
            fun map(key: String): Map<String, String> {
                val obj = json.getJSONObject(key)
                return obj.keys().asSequence().associateWith { obj.get(it) as String }
            }
            val entries = json.optJSONObject("sources") ?: JSONObject()
            require(entries.length() <= MAX_SOURCES)
            val feeds = entries.keys().asSequence().associateWith { id ->
                require(id.matches(Regex("source:[a-f0-9-]{36}")))
                Source.parse(entries.getJSONObject(id))
            }
            val dots = list("dots").toSet()
            val config = Config(
                order = list("order"), hidden = list("hidden").toSet(), colors = map("colors"),
                font = json.getString("font"), names = map("names"), excluded = list("excluded").toSet(),
                dots = dots, left = json.getString("left"), right = json.getString("right"), sources = feeds,
                motion = Motion.valueOf(json.optString("motion", Motion.Quick.name)),
                dotsEnabled = json.optBoolean("dotsEnabled", dots.isNotEmpty()),
                lowercase = json.optBoolean("lowercase"), autoLaunch = json.optBoolean("autoLaunch"),
                coverArt = json.optBoolean("coverArt"), hideOffseason = json.optBoolean("hideOffseason", true),
                clockFormat = ClockFormat.valueOf(json.optString("clockFormat", ClockFormat.System.name)),
                compactHeader = json.optBoolean("compactHeader", true)
            )
            val component = Regex("[a-zA-Z0-9_.]+/[^/|\\s]+")
            with(config) {
                require(order.containsAll(defaults - GAP) && order.distinct() == order && order.size <= MAX_ROWS)
                require(order.containsAll(sources.keys))
                require((order + hidden).all { it in defaults || it.isSpace() || it in sources || component.matches(it) })
                require((names.keys + excluded + dots + listOfNotNull(left.ifEmpty { null }, right.ifEmpty { null })).all(component::matches))
                require(names.values.all { it.isNotBlank() && it.length <= 64 && it.none(Char::isISOControl) })
                require(colors.keys == paper.keys && colors.values.all { it.matches(Regex("[0-9a-fA-F]{6}")) })
                require(font in setOf("Instrument", "Mono", "Serif"))
            }
            return config
        }
    }
}
