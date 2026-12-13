const picker = document.querySelector('input');
const film = document.querySelector('.film');
const paper = document.querySelector('.paper');
const amoled = document.querySelector('.amoled');
const note = document.querySelector('aside');
const result = document.querySelector('#result');
let revision = 0;

document.querySelector('#choose').onclick = () => picker.click();
document.querySelector('#reset').onclick = reset;
function reset() {
  revision++;
  for (const phone of [paper, amoled, film]) phone.removeAttribute('style');
  amoled.nextElementSibling.textContent = 'AMOLED';
  film.classList.remove('custom');
  note.hidden = true;
}

// Use the strongest color in a small, averaged grid rather than one bright pixel.
function palette(image) {
  const sample = document.createElement('canvas');
  sample.width = sample.height = 12;
  const ctx = sample.getContext('2d');
  ctx.drawImage(image, 0, 0, 12, 12);
  const pixels = ctx.getImageData(0, 0, 12, 12).data;
  let best = -1;
  let rgb = [48, 75, 61];
  for (let i = 0; i < pixels.length; i += 4) {
    const color = Array.from(pixels.slice(i, i + 3));
    const score = Math.max(...color) - Math.min(...color);
    if (pixels[i + 3] > 200 && score > best) {
      best = score;
      rgb = color;
    }
  }
  const tint = (base, amount) => '#' + rgb.map(channel =>
    Math.round(base + amount * channel).toString(16).padStart(2, '0')).join('');
  return [tint(220, .13), tint(12, .32)];
}

picker.onchange = async () => {
  const file = picker.files[0];
  picker.value = '';
  if (!file) return;
  reset();
  const id = revision;
  let image;
  try {
    if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) throw Error();
    image = await createImageBitmap(file);
    if (id !== revision) return;
    const [light, dark] = palette(image);
    const canvas = document.createElement('canvas');
    const scale = Math.min(1, 1800 / Math.max(image.width, image.height));
    canvas.width = Math.max(1, Math.round(image.width * scale));
    canvas.height = Math.max(1, Math.round(image.height * scale));
    canvas.getContext('2d').drawImage(image, 0, 0, canvas.width, canvas.height);
    film.style.setProperty('--photo', `url(${canvas.toDataURL('image/jpeg', .85)})`);
    film.classList.add('custom');
    amoled.nextElementSibling.textContent = 'Dark';
    for (const [phone, bg, ink] of [[paper, light, dark], [amoled, dark, light]]) {
      phone.style.setProperty('--bg', bg);
      phone.style.setProperty('--ink', ink);
      phone.style.setProperty('--accent', ink);
    }
    result.textContent = `Your photo stays in this browser. Try ${light} and ${dark} in Still’s color settings.`;
  } catch {
    if (id !== revision) return;
    result.textContent = 'Choose a JPEG, PNG or WebP photo.';
  } finally {
    image?.close();
  }
  note.hidden = false;
};
