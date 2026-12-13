package co.horv.still

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LauncherTest {
    private val app = "org.example/org.example.Music"

    @Test fun autoLaunchNeedsOneMatchAndExplicitInput() {
        val single = listOf(app)
        assertNull(Config().autoTarget("music", single))
        val config = Config(autoLaunch = true)
        assertNull(config.autoTarget(" ", single))
        assertNull(config.autoTarget("none", emptyList()))
        assertNull(config.autoTarget("m", single + "maps"))
        assertEquals(app, config.autoTarget("mus", single))
    }

    @Test fun optionalFeaturesRoundTripWithoutChangingNames() {
        val config = Config(lowercase = true, names = mapOf(app to "My Music"), motion = Motion.Off,
            autoLaunch = true, dots = setOf(app), dotsEnabled = false, coverArt = true, hideOffseason = false)
        val restored = Config.decode(config.encode())
        assertEquals(config, restored)
        assertEquals("my music", restored.label(restored.names.getValue(app)))
        assertEquals("My Music", restored.copy(lowercase = false).label(restored.names.getValue(app)))
    }

    @Test fun oldBackupsPreserveSelectedDotsAndDefaultToManualSearch() {
        val old = JSONObject(Config(dots = setOf(app)).encode())
        listOf("dotsEnabled", "motion", "autoLaunch", "lowercase", "hideOffseason", "coverArt").forEach { old.remove(it) }
        val config = Config.decode(old.toString())
        assertTrue(config.dotsEnabled)
        assertFalse(config.autoLaunch)
        assertEquals(Motion.Quick, config.motion)
    }
}
