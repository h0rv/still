const select = document.querySelector('#source');
const manual = document.querySelector('#manual');
const request = document.querySelector('#request');

async function copyText(button, text) {
  manual.hidden = true;
  try {
    await navigator.clipboard.writeText(text);
    button.dataset.label ||= button.textContent;
    button.textContent = 'Copied';
    setTimeout(() => { button.textContent = button.dataset.label; }, 1800);
  } catch {
    manual.hidden = false;
    manual.value = text;
    manual.select();
  }
}

async function loadCatalog() {
  const response = await fetch('sources/catalog.json');
  if (!response.ok) throw Error();
  for (const [category, sources] of Object.entries(await response.json())) {
    const group = document.createElement('optgroup');
    group.label = category;
    for (const source of sources) {
      group.append(new Option(`${category} · ${source.title}`, JSON.stringify(source)));
    }
    select.append(group);
  }
  document.querySelector('#catalog').hidden = false;
}

loadCatalog().catch(() => {
  document.querySelector('#catalog').before('The catalog is also available in Still.');
});
document.querySelector('#copy-source').onclick = event => copyText(event.currentTarget, select.value);
document.querySelector('#copy-prompt').onclick = event => {
  const goal = request.value.trim() || request.placeholder;
  copyText(event.currentTarget, `Create one JSON source for my Still Android home screen. I want: ${goal}

Return only a JSON object, without Markdown or explanation. Use a short "title" (48 characters max) and "value" (one short string or up to 5 fallback strings). For live data include "url": a public HTTPS GET endpoint returning JSON under 512 KiB. No credentials, redirects, private addresses or API keys. Verify the endpoint and fields if you can. Never invent a URL. If you cannot verify a suitable source, ask me for the API docs instead.

In value, use {field.nested.0.name} for a path. Arrays count from 0. The first template with all fields present wins. Optional filters are |round, |time (ISO time or Unix seconds), |date (ISO date), |days (days until ISO date). For Unix time set "zone" to an IANA zone. No code or other expressions. Optional "minutes": integer refresh interval 1 to 1440, default 15. Optional "link": HTTPS page to open on tap. For a local countdown use {"title":"Trip","date":"2030-06-01","value":"{date|days}"}. For static text omit url. Use no other keys.

Example: {"title":"Phillies","url":"https://sprts.horv.co/api/v1/mlb/phi","value":["{live.opponent_abbrev} · {live.result}","{last.0.opponent_abbrev} · {last.0.result}"]}`);
};
