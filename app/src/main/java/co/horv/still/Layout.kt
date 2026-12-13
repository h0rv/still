package co.horv.still

const val CLOCK = "Clock"
const val DATE = "Date"
const val GAP = "Space"
const val PLAYER = "Player"
val defaults = listOf(CLOCK, DATE, GAP, PLAYER)
const val MAX_ROWS = 512
private val spaceId = Regex("space:[1-9][0-9]{0,3}")
fun String.isSpace() = this == GAP || spaceId.matches(this)

fun Config.addSpace(): Config {
    if (order.size >= MAX_ROWS) return this
    val id = if (GAP !in order) GAP else generateSequence(1) { it + 1 }.map { "space:$it" }.first { it !in order }
    val after = order.indexOfLast { it.isSpace() }.takeIf { it >= 0 } ?: order.indexOf(DATE)
    return copy(order = order.toMutableList().apply { add(after + 1, id) }, hidden = hidden - id)
}

fun Config.sourcePosition(): Int = order.indexOfFirst { it.isSpace() }.takeIf { it >= 0 }
    ?: (order.indexOfLast { it in sources || it == DATE } + 1)

fun Config.removeRow(id: String): Config {
    if (id !in sources && !id.isSpace()) return this
    return copy(order = order - id, hidden = hidden - id, sources = sources - id)
}

fun Config.restoreRow(previous: Config, id: String): Config {
    val index = previous.order.indexOf(id)
    if (index < 0 || id in order || order.size >= MAX_ROWS) return this
    val source = previous.sources[id]
    if (source == null && !id.isSpace() || source != null && sources.size >= MAX_SOURCES) return this
    return copy(order = order.toMutableList().apply { add(index.coerceAtMost(size), id) },
        hidden = if (id in previous.hidden) hidden + id else hidden,
        sources = if (source == null) sources else sources + (id to source))
}

// Keep the first visible position and fold previous daily and weekly rows into it.
fun Config.combineScreenTime(): Config {
    val screenStats = setOf(DeviceStat.TODAY, DeviceStat.WEEK, DeviceStat.SCREEN_TIME)
    val ids = order.filter { sources[it]?.device in screenStats }
    val keep = ids.firstOrNull { it !in hidden } ?: ids.firstOrNull() ?: return this
    val drop = ids.toSet() - keep
    return copy(order = order - drop, hidden = hidden - drop,
        sources = (sources - drop) + (keep to DeviceStat.SCREEN_TIME.source()))
}

fun List<String>.move(index: Int, delta: Int): List<String> {
    if (index !in indices || index + delta !in indices) return this
    return toMutableList().apply { add(index + delta, removeAt(index)) }
}

fun List<String>.toggleApp(id: String): List<String> = when {
    id in defaults || id.isSpace() || id !in this && size >= MAX_ROWS -> this
    id in this -> this - id
    else -> toMutableList().apply { add(indexOf(PLAYER).takeIf { it >= 0 } ?: size, id) }
}
