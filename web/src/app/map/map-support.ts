import type { Map as MapLibreMap } from 'maplibre-gl';

import { AppConfig } from '../core/config';

/** Tunisia, framed on first display. */
export const TUNISIA_BOUNDS: [[number, number], [number, number]] = [
  [7.5, 30.2],
  [11.6, 37.6],
];

/** Generous margin so the map can't be panned to the other side of the world. */
const PAN_LIMITS: [[number, number], [number, number]] = [
  [1, 26],
  [18, 41],
];

/** Style file of our base map per UI language (`infra/tiles/styles.mjs`). */
const STYLE_LANGUAGE: Record<string, string> = { fr: 'fr', en: 'en', 'ar-TN': 'ar' };

/** `mapStyleUrl` may contain `{lang}`, replaced by the style language of the UI language. */
export function styleUrlFor(template: string, lang: string): string {
  return template.replace('{lang}', STYLE_LANGUAGE[lang] ?? 'fr');
}

let setUp: Promise<void> | undefined;

/** Once per page: the worker URL, the pmtiles:// protocol of the self-hosted tiles and Arabic shaping. */
function setUpMapLibre(maplibre: typeof import('maplibre-gl')): Promise<void> {
  setUp ??= (async () => {
    // MapLibre looks for its worker next to its own module, which bundling breaks: serve it as an asset.
    maplibre.setWorkerUrl(new URL('maplibre/maplibre-gl-worker.mjs', document.baseURI).href);
    const { Protocol } = await import('pmtiles');
    maplibre.addProtocol('pmtiles', new Protocol().tile);
    // Arabic labels need contextual shaping and right-to-left layout; loaded only when a label needs it.
    maplibre.setRTLTextPlugin(new URL('maplibre/mapbox-gl-rtl-text.js', document.baseURI).href, true)
      .catch(() => undefined); // labels stay readable left to right without it
  })();
  return setUp;
}

/** MapLibre is loaded on demand so the first paint of other pages doesn't pay for it. */
export async function createMap(container: HTMLElement, config: AppConfig, lang: string): Promise<MapLibreMap> {
  const maplibre = await import('maplibre-gl');
  await setUpMapLibre(maplibre);
  const { Map, NavigationControl, AttributionControl } = maplibre;
  const map = new Map({
    container,
    style: styleUrlFor(config.mapStyleUrl, lang),
    bounds: TUNISIA_BOUNDS,
    fitBoundsOptions: { padding: 24 },
    maxBounds: PAN_LIMITS,
    attributionControl: false,
    dragRotate: false,
    pitchWithRotate: false,
  });
  map.touchZoomRotate.disableRotation();
  // on a phone the top of the map belongs to the filters: zoom buttons go to the bottom
  const narrow = window.matchMedia('(max-width: 760px)').matches;
  map.addControl(new NavigationControl({ showCompass: false }), narrow ? 'bottom-right' : 'top-right');
  map.addControl(new AttributionControl({ compact: true }), 'bottom-right');
  return map;
}

/** Visible area as `west,south,east,north`, clamped to valid coordinates. */
export function viewBox(map: MapLibreMap): [number, number, number, number] {
  const b = map.getBounds();
  return [
    Math.max(b.getWest(), -180),
    Math.max(b.getSouth(), -90),
    Math.min(b.getEast(), 180),
    Math.min(b.getNorth(), 90),
  ];
}

export const PERIODS = ['week', 'month', 'year', 'all'] as const;
export type Period = (typeof PERIODS)[number];

const DAY = 86_400_000;
const PERIOD_DAYS: Record<Exclude<Period, 'all'>, number> = { week: 7, month: 30, year: 365 };

/** `since` query parameter for a period, rounded to the day so requests stay cacheable. */
export function sinceFor(period: Period, now = Date.now()): string | undefined {
  if (period === 'all') return undefined;
  const start = new Date(now - PERIOD_DAYS[period] * DAY);
  start.setUTCHours(0, 0, 0, 0);
  return start.toISOString();
}
