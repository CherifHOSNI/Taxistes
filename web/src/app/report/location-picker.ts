import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  effect,
  inject,
  model,
  signal,
  viewChild,
} from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';
import type { Map as MapLibreMap, Marker } from 'maplibre-gl';

import { APP_CONFIG } from '../core/config';
import { LanguageService } from '../core/language';
import { Icon } from '../shared/icon';
import { createMap } from '../map/map-support';

export interface LatLon {
  lat: number;
  lon: number;
}

/**
 * Tap the map (or use the device position) to drop a draggable pin. The position stays in the
 * browser until the report is sent; nothing is looked up with a third-party geocoder.
 */
@Component({
  selector: 'app-location-picker',
  imports: [TranslocoPipe, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div #map class="picker-map" role="application" [attr.aria-label]="'report.where.mapLabel' | transloco"></div>
    <div class="row picker-actions">
      <button type="button" class="btn btn-small" (click)="locate()" [disabled]="locating()">
        <app-icon name="locate" [size]="18" />{{ 'report.where.useMyPosition' | transloco }}
      </button>
      @if (point()) {
        <button type="button" class="btn btn-small" (click)="point.set(null)">
          <app-icon name="close" [size]="18" />{{ 'report.where.removePin' | transloco }}
        </button>
        <span class="muted small ltr-input">{{ point()!.lat.toFixed(4) }}, {{ point()!.lon.toFixed(4) }}</span>
      } @else {
        <span class="muted small">{{ 'report.where.tapHint' | transloco }}</span>
      }
    </div>
    @if (geoError()) {
      <p class="field-error">{{ geoError()! | transloco }}</p>
    }
  `,
  styles: `
    .picker-map {
      height: 300px;
      border-radius: var(--radius-card);
      overflow: hidden;
      border: 1px solid var(--border);
    }
    .picker-actions {
      margin-block-start: 8px;
    }
  `,
})
export class LocationPicker {
  readonly point = model<LatLon | null>(null);

  private readonly config = inject(APP_CONFIG);
  private readonly lang = inject(LanguageService).current;
  private readonly container = viewChild.required<ElementRef<HTMLElement>>('map');
  private map?: MapLibreMap;
  private marker?: Marker;

  protected readonly locating = signal(false);
  protected readonly geoError = signal<string | null>(null);

  constructor() {
    afterNextRender(() => void this.init());
    inject(DestroyRef).onDestroy(() => this.map?.remove());
    effect(() => this.syncMarker(this.point()));
  }

  protected locate(): void {
    if (!('geolocation' in navigator)) {
      this.geoError.set('report.where.geoUnavailable');
      return;
    }
    this.locating.set(true);
    this.geoError.set(null);
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        this.locating.set(false);
        const point = { lat: pos.coords.latitude, lon: pos.coords.longitude };
        this.point.set(point);
        this.map?.flyTo({ center: [point.lon, point.lat], zoom: Math.max(this.map.getZoom(), 15) });
      },
      (err) => {
        this.locating.set(false);
        this.geoError.set(err.code === err.PERMISSION_DENIED ? 'report.where.geoDenied' : 'report.where.geoUnavailable');
      },
      { enableHighAccuracy: true, timeout: 15_000, maximumAge: 60_000 },
    );
  }

  private async init(): Promise<void> {
    const { Marker } = await import('maplibre-gl');
    this.map = await createMap(this.container().nativeElement, this.config, this.lang());
    this.marker = new Marker({ color: '#1b1f2a', draggable: true });
    this.marker.on('dragend', () => {
      const { lat, lng } = this.marker!.getLngLat();
      this.point.set({ lat, lon: lng });
    });
    this.map.on('click', (e) => this.point.set({ lat: e.lngLat.lat, lon: e.lngLat.lng }));
    this.syncMarker(this.point());
  }

  private syncMarker(point: LatLon | null): void {
    if (!this.map || !this.marker) return;
    if (point) this.marker.setLngLat([point.lon, point.lat]).addTo(this.map);
    else this.marker.remove();
  }
}
