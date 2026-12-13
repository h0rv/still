package co.horv.still

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

class SportsTest {
    private val today = LocalDate.parse("2026-12-13")
    private val old = """{"date":"2026-09-17T19:00Z","state":"post","opponent_abbrev":"TB","result":"W 7-3"}"""
    private val recent = """{"date":"2026-12-12T18:00Z","state":"post","opponent_abbrev":"NY","result":"W 2-1"}"""
    private val future = """{"date":"2026-12-17T18:00Z","state":"pre","opponent_abbrev":"DC"}"""
    private fun score(fields: String, hide: Boolean = true) =
        teamReading("""{"team":{},"last":[$old],$fields}""", hide, today, ZoneOffset.UTC)

    @Test fun idleHidesOnlyAfterSuccessfulLookup() {
        assertEquals("", score("\"next\":[]"))
        assertEquals("TB · W 7-3", score("\"next\":[]", false))
        assertNull(teamReading("""{"error":"scores unavailable"}""", true, today))
    }

    @Test fun useActualDatesAndPreferLiveScores() {
        assertEquals("DC · Dec 17", score(""""next":[$future]"""))
        assertEquals("NY · W 2-1", score(""""next":[$future],"extra_past":[$recent]"""))
        assertEquals("IND · 0-7", score(""""next":[],"live":{"opponent_abbrev":"IND","result":"0-7"}"""))
    }

    @Test fun clockPreferenceOnlyChangesTodaysKickoff() {
        val game = future.replace("2026-12-17T18:00Z", "2026-12-13T21:35Z")
        val body = """{"team":{},"last":[],"next":[$game]}"""
        val zone = ZoneOffset.ofHours(-5)
        assertEquals("DC · 16:35", teamReading(body, true, today, zone))
        assertEquals("DC · 4:35 PM", teamReading(body, true, today, zone, use24 = false))
        assertEquals("DC · Dec 13", teamReading(body, true, today.minusDays(1), zone, use24 = false))
    }

    @Test fun phillyGroupDoesNotDuplicateExistingTeams() {
        val sports = catalog(File("../site/sources/catalog.json").readText()).getValue("Sports")
        val withEagles = Config().addSource(sports.single { it.title == "Eagles" })
        val missing = withEagles.phillyTeams(sports)
        assertEquals(setOf("Flyers", "Phillies", "Sixers", "Union"), missing.map { it.title }.toSet())
        val complete = missing.fold(withEagles) { current, source -> current.addSource(source) }
        assertTrue(complete.phillyTeams(sports).isEmpty())
        assertTrue(complete.order.indexOf(GAP) > complete.order.indexOf(complete.sources.keys.last()))
    }
}
