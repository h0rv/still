# Still sources

A source adds one row to your home screen. Still displays the title on the left and the value on the right. It never runs code from a source.

Hold the home screen and tap Sources. If you have saved sources, tap + Add source. Pick a built-in row, or copy one JSON object and tap Paste JSON. Check the destination before tapping Add. Swipe right on a saved row to remove it.

```json
{
  "title": "Phillies",
  "url": "https://sprts.horv.co/api/v1/mlb/phi",
  "value": [
    "{live.opponent_abbrev} · {live.result}",
    "{last.0.opponent_abbrev} · {last.0.result}"
  ],
  "minutes": 5,
  "link": "https://sprts.horv.co/mlb/phi?format=html"
}
```

## Contribute

1. Add an object to a category in [catalog.json](site/sources/catalog.json). Use a public endpoint that allows this use. Never include tokens, personal details or private URLs.
2. Check the response, including what happens when no data is available. Run `./gradlew testDebugUnitTest` if you have the Android SDK. GitHub runs the same checks on pull requests.
3. [Open a pull request](https://github.com/h0rv/still/compare). Include the provider’s documentation and any attribution requirements. A source change needs no Kotlin or JavaScript.

After review, the website offers the new row to copy. The next app build includes it offline. Previously saved sources do not change.

## Format

`title` is required and limited to 48 characters. `value` is a short string or up to five alternatives. Still picks the first alternative with all fields present. Use dots between keys and count array entries from zero. For example, `{last.0.result}` selects the first result. For a response that starts with an array, use `{0.name}`.

| Optional field | What it does |
| --- | --- |
| `url` | Requests public JSON over HTTPS. No redirects or authentication. Limit: 512 KiB and 10 seconds. |
| `link` | Opens an HTTPS page when you tap the row. Without a link, tap to refresh online data. |
| `minutes` | Sets the refresh interval while home is open. Default: 15. Range: 1 to 1440. |
| `date` | Sets a local date in `YYYY-MM-DD` format. |
| `zone` | Sets an IANA time zone for Unix timestamps. Default: UTC. |

Use `{temp|round}` for whole numbers, `{arrival|time}` for an ISO clock time or Unix seconds, `{event|date}` for a month and day, and `{event|days}` for days from today. ISO timestamps keep the clock time supplied by the provider. Still uses your chosen clock format for display.

For battery and screen time, open Sources > Device. Still never substitutes these readings into a URL or online template. For weather and sunrise times, search by city under Weather or Sun.

Local rows need no server. Examples:

```json
{"title":"Library","value":"Closes at 6 pm"}
```

```json
{"title":"Trip","date":"2030-06-01","value":"{date|days}"}
```

Still caches the last successful value on the device. A stale value is not a live prediction. Check the transport provider before traveling. Hiding a source stops refreshes. Exported settings include source URLs and local values.

## Providers

Weather and sun data come from [Open-Meteo](https://open-meteo.com/) under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Still rounds temperatures and formats times. Transit examples use [Subway Now](https://www.subwaynow.app/), [SEPTA](https://www.septa.org/), [MBTA](https://www.mbta.com/developers) and [Transport for London](https://tfl.gov.uk/info-for/open-data-users/). Powered by TfL Open Data. Sports use [sprts](https://sprts.horv.co/llms.txt).
