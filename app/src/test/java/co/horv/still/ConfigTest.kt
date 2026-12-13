package co.horv.still

import org.junit.Assert.*
import org.junit.Test

class ConfigTest {
    private val id = "org.example/org.example.Player"
    private val config = Config(order = defaults.toggleApp(id), hidden = setOf(DATE), names = mapOf(id to "Books"),
        colors = forest, font = "Mono", excluded = setOf(id), dots = setOf(id), left = id)

    @Test fun settingsRoundTrip() {
        assertEquals(config, Config.decode(config.encode()))
        assertEquals(Config(), Config.decode(Config().encode()))
    }

    @Test fun hiddenAppsRemainManageable() {
        val apps = mapOf(id to "Player")
        for (query in listOf("", "boOk", "play")) {
            assertEquals(emptyList<String>(), config.matches(apps, query, false))
            assertEquals(listOf(id), config.matches(apps, query, true))
        }
    }

    @Test fun malformedSettingsAreRejectedBeforeReplacement() {
        for (bad in listOf(config.copy(order = defaults + DATE), config.copy(colors = mapOf("Apps" to "abc")),
            config.copy(left = "not a component"), config.copy(font = "Missing"))) {
            assertThrows(IllegalArgumentException::class.java) { Config.decode(bad.encode()) }
        }
    }
}
