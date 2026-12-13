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
