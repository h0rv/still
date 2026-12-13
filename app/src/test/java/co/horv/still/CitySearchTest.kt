package co.horv.still

import java.io.File
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class CitySearchTest {
    private val groups = catalog(File("../site/sources/catalog.json").readText())
    private val city = City("São Paulo", "São Paulo, Brazil", -23.55, -46.63)

    @Test fun searchEncodesTheWholeNameAsOneParameter() {
        val url = citySearchUrl("  São Paulo &count=99  ").toHttpUrl()
        assertEquals("https", url.scheme)
        assertEquals("geocoding-api.open-meteo.com", url.host)
        assertEquals("/v1/search", url.encodedPath)
        assertEquals("São Paulo &count=99", url.queryParameter("name"))
        assertEquals(listOf("8"), url.queryParameterValues("count"))
    }

    @Test fun matchesDistinguishCitiesAndSkipInvalidCoordinatesAndLabels() {
        val matches = parseCities("""{"results":[
            {"name":"Paris","admin1":"Texas","country":"United States","latitude":33.66,"longitude":-95.55},
            {"name":"Paris","country":"France","latitude":48.85,"longitude":2.35},
            {"name":"Missing","country":"France","longitude":2},
            {"name":"Invalid","country":"France","latitude":91,"longitude":2},
            {"name":"Invalid","country":"France","latitude":48,"longitude":181},
            {"name":"Hidden\u202eText","country":"France","latitude":48,"longitude":2}
        ]}""")
        assertEquals(listOf(City("Paris", "Texas, United States", 33.66, -95.55),
            City("Paris", "France", 48.85, 2.35)), matches)
    }

    @Test fun noMatchesDifferFromSearchErrors() {
        assertEquals(emptyList<City>(), parseCities("""{"generationtime_ms":0.1}"""))
        assertNull(parseCities("""{"error":true}"""))
        assertNull(parseCities("not json"))
    }

    @Test fun weatherUsesSelectedUnitsForSearchAndQuickPicks() {
        val weather = groups.getValue("Weather").first()
        val source = weather.forCity(city, "°F")
        val url = source.url!!.toHttpUrl()
        assertEquals(city.name, source.title)
        assertEquals("-23.55", url.queryParameter("latitude"))
        assertEquals("-46.63", url.queryParameter("longitude"))
        assertEquals("fahrenheit", url.queryParameter("temperature_unit"))
        assertEquals("72°F", source.render("""{"current":{"temperature_2m":71.8},"current_units":{"temperature_2m":"°F"}}"""))
        assertEquals(weather, weather.forCity(null, "°F"))
        assertNull(weather.forCity(null, "°C").url!!.toHttpUrl().queryParameter("temperature_unit"))
        assertNull(weather.forCity(city, "°C").url!!.toHttpUrl().queryParameter("temperature_unit"))
    }

    @Test fun sunUsesLocalTimesAndRoundTripsLongNames() {
        val sun = groups.getValue("Sun").first().forCity(city.copy(name = "a".repeat(90)), null)
        assertTrue(sun.title.startsWith("Sun · "))
        assertEquals(48, sun.title.length)
        assertEquals("auto", sun.url!!.toHttpUrl().queryParameter("timezone"))
        assertEquals(60, sun.minutes)
        assertEquals("↑ 06:10  ↓ 18:30", sun.render("""{"daily":{"sunrise":["2026-03-01T06:10"],"sunset":["2026-03-01T18:30"]}}"""))
        assertEquals(sun, Source.pasted(sun.json().toString()))
    }
}
