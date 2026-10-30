// Writes one MapLibre style per app language for the Protomaps basemap.
//   node styles.mjs <public tiles URL> <output dir>
// The tiles are read straight from the PMTiles archive (pmtiles:// URL, HTTP range requests): MapLibre Native
// supports it as is, the web registers the pmtiles protocol.
import { createRequire } from 'node:module';
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';

// NODE_PATH is only honoured by require(), not by ESM imports
const { layers, namedFlavor } = createRequire(import.meta.url)('@protomaps/basemaps');

const [tilesUrl, outDir] = process.argv.slice(2);
if (!tilesUrl || !outDir) {
  console.error('usage: node styles.mjs <public tiles URL> <output dir>');
  process.exit(2);
}

// app language → Protomaps label language (ar-TN reads the standard Arabic names)
const languages = { fr: 'fr', ar: 'ar', en: 'en' };

for (const [file, lang] of Object.entries(languages)) {
  const style = {
    version: 8,
    name: `Taxistes (${file})`,
    glyphs: `${tilesUrl}/fonts/{fontstack}/{range}.pbf`,
    sprite: `${tilesUrl}/sprites/light`,
    sources: {
      protomaps: {
        type: 'vector',
        url: `pmtiles://${tilesUrl}/tunisia.pmtiles`,
        attribution:
          '<a href="https://protomaps.com">Protomaps</a> © <a href="https://openstreetmap.org/copyright">OpenStreetMap</a>',
      },
    },
    layers: layers('protomaps', namedFlavor('light'), { lang }),
  };
  writeFileSync(join(outDir, `${file}.json`), JSON.stringify(style));
}
console.log(`Styles written to ${outDir}`);
