package co.horv.still

import java.io.File
import java.net.InetAddress
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SourceTest {
    @Test fun bundledCatalogIsValid() {
        val groups = catalog(File("../site/sources/catalog.json").readText())
        assertTrue(groups.isNotEmpty())
        for ((name, items) in groups) {
            assertTrue(name.isNotBlank() && items.isNotEmpty())
            assertEquals(items.size, items.distinctBy { it.title }.size)
            for (item in items) {
                assertNotNull(item.url)
                assertEquals(item, Source.pasted(item.json().toString()))
            }
        }
    }

    @Test fun liveScoreFallsBackAndPreservesZero() {
        val feed = Source("Score", listOf("{live.score}", "{last.0.result}", "No game"), "https://example.org")
        assertEquals("0", feed.render("""{"live":{"score":0}}"""))
        assertEquals("W 7-3", feed.render("""{"live":null,"last":[{"result":"W 7-3"}]}"""))
        assertEquals("No game", feed.render("{}"))
    }

    @Test fun pastedSourcesHandleMarkdownButRejectDeepNesting() {
        val source = Source("Book", listOf("Page 5"))
        assertEquals(source, Source.pasted("```json\n${source.json()}\n```"))
        assertThrows(IllegalArgumentException::class.java) { Source.pasted("[".repeat(1000)) }
    }

    @Test fun localAndRemoteDates() {
        val today = LocalDate.parse("2026-01-31")
        val source = Source("Trip", listOf("{date|days}"), date = "2026-02-01")
        assertEquals("Tomorrow", source.render(today = today))
        assertEquals("Today", source.render(today = today.plusDays(1)))
        val remote = Source("Train", listOf("{0.sun|time} {0.arrival|time} {0.temp|round}"), "https://example.org", zone = "America/New_York")
        assertEquals("06:04 19:00 53", remote.render("""[{"sun":"2026-06-01T06:04","arrival":0,"temp":52.8}]"""))
    }

    @Test fun timeUsesProviderClockForIsoAndSourceZoneForUnixSeconds() {
        val source = Source("Time", listOf("{sun|time} {train|time} {midnight|time} {noon|time} {epoch|time}"),
            "https://example.org", zone = "America/New_York")
        val body = """{"sun":"2026-06-01T06:04","train":"2026-06-01T16:35:08.000+02:00","midnight":"00:00Z","noon":"12:00","epoch":0}"""
        assertEquals("06:04 16:35 00:00 12:00 19:00", source.render(body))
        assertEquals("6:04 AM 4:35 PM 12:00 AM 12:00 PM 7:00 PM", source.render(body, use24 = false))
    }

    @Test fun septaDeparturesWorkWithNewAndSavedTemplates() {
        val source = Source("Train", listOf("{0.orig_departure_time|time} · {0.orig_delay}", "No train"),
            "https://api.septa.org/api/NextToArrive/index.php?req1=Suburban")
        val saved = source.copy(values = listOf("{0.orig_departure_time} · {0.orig_delay}"))
        val body = """[{"orig_departure_time":"2:20PM","orig_delay":"On time"}]"""
        for (train in listOf(source, saved)) {
            assertEquals("14:20 · On time", train.render(body))
            assertEquals("2:20 PM · On time", train.render(body, use24 = false))
        }
        assertEquals("No train", source.render(body.replace("2:20PM", "13:20PM")))
        assertEquals("2:20PM · On time", saved.copy(url = "https://example.org").render(body))
    }

    @Test fun rejectsCodeLocalTargetsAndCredentials() {
        for (url in listOf("file:///etc/hosts", "http://example.org", "https://localhost", "https://127.0.0.1", "https://user:pass@example.org")) {
            assertThrows(IllegalArgumentException::class.java) { Source("Test", listOf("{score}"), url) }
        }
        assertThrows(IllegalArgumentException::class.java) { Source("Test", listOf("{eval(x)}"), "https://example.org") }
        for (ip in listOf("127.0.0.1", "10.0.2.2", "169.254.169.254", "::1", "fc00::1")) assertFalse(publicAddress(InetAddress.getByName(ip)))
    }

    @Test fun backupRoundTripsAndRemovalRestoresLayout() {
        val source = Source("Book", listOf("42%"))
        val config = Config().addSource(source)
        val id = config.sources.keys.single()
        assertEquals(config, Config.decode(config.encode()))
        assertEquals(Config(), config.copy(hidden = setOf(id)).removeSource(id))
        assertEquals(Config(), Config.decode(JSONObject(Config().encode()).apply { remove("sources") }.toString()))
    }
}
