// Ikony Phosphor Fill (MIT) → bílé PNG 96 px pro Kodi. Barvu jim dává XML (colordiffuse).
// SVG jsou v kodi/tools/icons/ (staženo z Iconify, sada "ph", varianta fill).
//   npm i --no-save @resvg/resvg-js && node kodi/tools/icons.mjs
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { Resvg } from '@resvg/resvg-js';

const here = path.dirname(fileURLToPath(import.meta.url));
const src = path.join(here, 'icons');
const out = path.join(here, '..', 'plugin.video.opensosactv', 'resources', 'skins', 'Default', 'media', 'icons');
fs.mkdirSync(out, { recursive: true });

for (const file of fs.readdirSync(src).filter((f) => f.endsWith('.svg'))) {
  const svg = fs.readFileSync(path.join(src, file), 'utf8').replaceAll('currentColor', '#ffffff');
  const png = new Resvg(svg, { fitTo: { mode: 'width', value: 96 }, background: 'rgba(0,0,0,0)' }).render().asPng();
  fs.writeFileSync(path.join(out, file.replace('.svg', '.png')), png);
}
console.log('ikony hotové:', out);
