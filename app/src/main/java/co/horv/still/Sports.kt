package co.horv.still

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.json.JSONObject
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val schedule = Regex("https://sprts\\.horv\\.co/api/v1/[a-z]+/[a-z0-9]+")
internal val Source.isTeam: Boolean get() = url?.matches(schedule) == true &&
    values.first() == "{live.opponent_abbrev} · {live.result}"

internal val Source.nextGame: Boolean get() = url?.matches(schedule) == true &&
    values.first() == "{next.0.opponent_abbrev} · {next.0.status}"

// Only the bundled templates get schedule handling. Custom templates still work as written.
internal fun teamReading(body: String, hideIdle: Boolean, today: LocalDate = LocalDate.now(),
                         zone: ZoneId = ZoneId.systemDefault(), use24: Boolean = true, nextOnly: Boolean = false): String? {
    val json = JSONObject(boundedJson(body))
    if (!json.has("team") || !json.has("last") || !json.has("next")) return null
    fun JSONObject.text(key: String) = (opt(key) as? String)?.takeIf { it.isNotBlank() }
    val live = json.optJSONObject("live")
    if (!nextOnly && live != null) {
        val result = live.text("result") ?: live.text("status") ?: return null
        return "${live.text("opponent_abbrev") ?: "Live"} · $result"
    }
    val games = listOf("last", "extra_past", "next", "extra_next").flatMap { field ->
        val list = json.optJSONArray(field) ?: return@flatMap emptyList()
        (0 until list.length()).mapNotNull { list.optJSONObject(it) }
    }
    val dated = games.mapNotNull { game ->
        val date = runCatching { OffsetDateTime.parse(game.getString("date")).atZoneSameInstant(zone) }.getOrNull()
        date?.let { it to game }
    }
    if (games.isNotEmpty() && dated.isEmpty()) return null
    val last = dated.filter { it.second.text("state") == "post" }.maxByOrNull { it.first }
    val next = dated.filter { it.second.text("state") == "pre" && it.first.toLocalDate() >= today }.minByOrNull { it.first }
    if (nextOnly) {
        if (next == null) return "No game scheduled"
        val day = next.first.format(DateTimeFormatter.ofPattern("MMM d"))
        return "${next.second.text("opponent_abbrev") ?: "Next"} · $day ${formatClock(next.first.toLocalTime(), use24)}"
    }
    val previousDays = last?.let { ChronoUnit.DAYS.between(it.first.toLocalDate(), today) } ?: Long.MAX_VALUE
    val upcomingDays = next?.let { ChronoUnit.DAYS.between(today, it.first.toLocalDate()) } ?: Long.MAX_VALUE
    // A successful but quiet schedule is distinct from a failed request.
    if (hideIdle && previousDays > 14 && upcomingDays > 14) return ""
    if (next != null && (upcomingDays == 0L || previousDays > 1)) {
        val time = if (upcomingDays == 0L) formatClock(next.first.toLocalTime(), use24)
            else next.first.format(DateTimeFormatter.ofPattern("MMM d"))
        return "${next.second.text("opponent_abbrev") ?: "Next"} · $time"
    }
    if (last == null) return "No games"
    val result = last.second.text("result") ?: last.second.text("status") ?: return null
    return "${last.second.text("opponent_abbrev") ?: "Final"} · $result"
}

internal fun Config.phillyTeams(items: List<Source>): List<Source> = items.filter { team ->
    team.isTeam && team.url!!.endsWith("/phi") && sources.values.none { it.isTeam && it.url == team.url }
}

@Composable
fun SportsCatalog(items: List<Source>, config: Config, add: (Source) -> Unit, update: (Config) -> Unit) {
    val missing = config.phillyTeams(items)
    ToggleRow("Hide offseason teams", config.hideOffseason, Modifier.fillMaxWidth()) { update(config.copy(hideOffseason = it)) }
    Text("Hide scores when there’s no game within two weeks.", style = MaterialTheme.typography.bodySmall)
    if (missing.isNotEmpty()) {
        val fits = config.sources.size + missing.size <= MAX_SOURCES && config.order.size + missing.size <= 512
        OutlinedButton({ update(missing.fold(config) { layout, team -> layout.addSource(team) }) },
            Modifier.fillMaxWidth(), enabled = fits) { Text(if (fits) "Add Philly teams" else "Not enough room for all teams") }
    }
    items.forEach { CatalogRow(it, config, add) }
}
