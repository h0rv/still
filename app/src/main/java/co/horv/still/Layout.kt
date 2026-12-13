package co.horv.still

const val CLOCK = "Clock"
const val DATE = "Date"
const val GAP = "Space"
const val PLAYER = "Player"
val defaults = listOf(CLOCK, DATE, GAP, PLAYER)

fun List<String>.move(index: Int, delta: Int): List<String> {
    if (index !in indices || index + delta !in indices) return this
    return toMutableList().apply { add(index + delta, removeAt(index)) }
}

fun List<String>.toggleApp(id: String): List<String> = when {
    id in defaults -> this
    id in this -> this - id
    else -> toMutableList().apply { add(indexOf(PLAYER).takeIf { it >= 0 } ?: size, id) }
}
