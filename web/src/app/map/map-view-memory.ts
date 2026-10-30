import { Injectable } from '@angular/core';

export interface MapView {
  lat: number;
  lon: number;
  zoom: number;
}

/**
 * The last place the map showed during this visit, so leaving it (to open a report, to search a taxi) and
 * coming back through any link lands on the same view. Kept in memory only: a new visit starts on Tunisia.
 */
@Injectable({ providedIn: 'root' })
export class MapViewMemory {
  last: MapView | null = null;
}

/** `?lat=&lon=&zoom=` of the map URL, rounded to about a metre. */
export function viewParams(view: MapView): string {
  return `lat=${view.lat.toFixed(5)}&lon=${view.lon.toFixed(5)}&zoom=${view.zoom.toFixed(2)}`;
}
