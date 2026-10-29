import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  computed,
  effect,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import type { ExpressionSpecification, GeoJSONSource, Map as MapLibreMap, MapLayerMouseEvent } from 'maplibre-gl';
import { Subject, Subscription, debounceTime } from 'rxjs';

import { MapQuery, PublicApi, ReportFeatureCollection } from '../api/api';
import { APP_CONFIG } from '../core/config';
import { LanguageService } from '../core/language';
import { ReferenceData, SEVERITY_COLORS, severityColor } from '../core/reference-data';
import { Icon } from '../shared/icon';
import { createMap, sinceFor, Period, PERIODS, viewBox } from './map-support';

type Mode = 'points' | 'heatmap';

const EMPTY: ReportFeatureCollection = { type: 'FeatureCollection', features: [] };
const MAX_POINTS = 500; // server default limit of GET /reports

@Component({
  selector: 'app-map-page',
  imports: [FormsModule, RouterLink, TranslocoPipe, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './map-page.html',
  styleUrl: './map-page.css',
})
export class MapPage {
  private readonly api = inject(PublicApi);
  private readonly config = inject(APP_CONFIG);
  private readonly router = inject(Router);
  private readonly transloco = inject(TranslocoService);
  private readonly lang = inject(LanguageService).current;
  protected readonly ref = inject(ReferenceData);

  private readonly container = viewChild.required<ElementRef<HTMLElement>>('map');
  private map?: MapLibreMap;
  private readonly reload$ = new Subject<void>();
  private request?: Subscription;

  protected readonly mode = signal<Mode>('points');
  protected readonly period = signal<Period>('year');
  protected readonly selectedTypes = signal<ReadonlySet<string>>(new Set());
  protected readonly filtersOpen = signal(false);
  protected readonly count = signal<number | null>(null);
  protected readonly loadError = signal(false);
  protected readonly plate = signal('');

  protected readonly periods = PERIODS;
  protected readonly severityColors = SEVERITY_COLORS;
  protected readonly truncated = computed(() => (this.count() ?? 0) >= MAX_POINTS);

  constructor() {
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => void this.initMap());
    destroyRef.onDestroy(() => {
      this.request?.unsubscribe();
      this.map?.remove();
    });

    this.reload$.pipe(debounceTime(250)).subscribe(() => this.load());

    // Filters, mode and language changes re-query the visible area.
    effect(() => {
      this.mode();
      this.period();
      this.selectedTypes();
      this.reload$.next();
    });
    // Colour by severity needs the taxonomy; the label in popups follows the language.
    effect(() => {
      this.ref.incidentTypes.value();
      this.applySeverityColors();
    });
  }

  protected toggleType(code: string): void {
    const next = new Set(this.selectedTypes());
    if (next.has(code)) next.delete(code);
    else next.add(code);
    this.selectedTypes.set(next);
  }

  protected clearTypes(): void {
    this.selectedTypes.set(new Set());
  }

  protected searchPlate(): void {
    const plate = this.plate().trim();
    if (plate) void this.router.navigate(['/taxi'], { queryParams: { plate } });
  }

  private async initMap(): Promise<void> {
    const map = await createMap(this.container().nativeElement, this.config);
    this.map = map;
    map.on('load', () => {
      map.addSource('reports', {
        type: 'geojson',
        data: EMPTY,
        cluster: true,
        clusterRadius: 48,
        clusterMaxZoom: 14,
      });
      map.addSource('heat', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } });

      map.addLayer({
        id: 'heat',
        type: 'heatmap',
        source: 'heat',
        paint: {
          'heatmap-weight': ['interpolate', ['linear'], ['get', 'count'], 1, 0.3, 20, 1],
          'heatmap-intensity': ['interpolate', ['linear'], ['zoom'], 5, 0.8, 14, 2],
          'heatmap-radius': ['interpolate', ['linear'], ['zoom'], 5, 14, 14, 40],
          'heatmap-opacity': 0.85,
          'heatmap-color': [
            'interpolate', ['linear'], ['heatmap-density'],
            0, 'rgba(255,199,39,0)', 0.2, '#ffe08a', 0.45, '#ffc727', 0.7, '#f97316', 1, '#dc2626',
          ],
        },
      });
      map.addLayer({
        id: 'clusters',
        type: 'circle',
        source: 'reports',
        filter: ['has', 'point_count'],
        paint: {
          'circle-color': '#1b1f2a',
          'circle-stroke-color': '#ffc727',
          'circle-stroke-width': 3,
          'circle-radius': ['step', ['get', 'point_count'], 16, 10, 20, 50, 26, 200, 32],
        },
      });
      map.addLayer({
        id: 'cluster-count',
        type: 'symbol',
        source: 'reports',
        filter: ['has', 'point_count'],
        layout: {
          'text-field': ['get', 'point_count_abbreviated'],
          'text-font': ['Noto Sans Bold'],
          'text-size': 13,
          'text-allow-overlap': true,
        },
        paint: { 'text-color': '#ffffff' },
      });
      map.addLayer({
        id: 'report',
        type: 'circle',
        source: 'reports',
        filter: ['!', ['has', 'point_count']],
        paint: {
          'circle-color': '#f59e0b',
          'circle-radius': 8,
          'circle-stroke-color': '#ffffff',
          'circle-stroke-width': 2,
        },
      });
      this.applySeverityColors();

      map.on('click', 'clusters', (e) => void this.zoomIntoCluster(e));
      map.on('click', 'report', (e) => this.openReport(e));
      for (const layer of ['clusters', 'report']) {
        map.on('mouseenter', layer, () => (map.getCanvas().style.cursor = 'pointer'));
        map.on('mouseleave', layer, () => (map.getCanvas().style.cursor = ''));
      }
      map.on('moveend', () => this.reload$.next());
      this.reload$.next();
    });
  }

  private load(): void {
    const map = this.map;
    if (!map?.isStyleLoaded() || !map.getSource('reports')) return;
    const types = [...this.selectedTypes()];
    const query: MapQuery = { bbox: viewBox(map), since: sinceFor(this.period()), types };
    const heat = this.mode() === 'heatmap';

    map.setLayoutProperty('heat', 'visibility', heat ? 'visible' : 'none');
    for (const layer of ['clusters', 'cluster-count', 'report']) {
      map.setLayoutProperty(layer, 'visibility', heat ? 'none' : 'visible');
    }

    this.request?.unsubscribe();
    this.loadError.set(false);
    if (heat) {
      this.request = this.api.heatmap(query, map.getZoom()).subscribe({
        next: (grid) => {
          const cells = grid.cells ?? [];
          (map.getSource('heat') as GeoJSONSource).setData({
            type: 'FeatureCollection',
            features: cells.map((c) => ({
              type: 'Feature',
              geometry: { type: 'Point', coordinates: [c.lon!, c.lat!] },
              properties: { count: c.count },
            })),
          });
          this.count.set(cells.reduce((sum, c) => sum + (c.count ?? 0), 0));
        },
        error: () => this.loadError.set(true),
      });
    } else {
      this.request = this.api.reports(query).subscribe({
        next: (fc) => {
          (map.getSource('reports') as GeoJSONSource).setData(fc);
          this.count.set(fc.features.length);
        },
        error: () => this.loadError.set(true),
      });
    }
  }

  private applySeverityColors(): void {
    const types = this.ref.incidentTypes.value();
    if (!this.map?.getLayer('report') || !types.length) return;
    const pairs = types.flatMap((t) => [t.code!, severityColor(t.severity)]);
    const match = ['match', ['get', 'incidentType'], ...pairs, '#f59e0b'] as unknown as ExpressionSpecification;
    this.map.setPaintProperty('report', 'circle-color', match);
  }

  private async zoomIntoCluster(e: MapLayerMouseEvent): Promise<void> {
    const feature = e.features?.[0];
    if (!feature || !this.map) return;
    const source = this.map.getSource('reports') as GeoJSONSource;
    const zoom = await source.getClusterExpansionZoom(feature.properties['cluster_id'] as number);
    this.map.easeTo({ center: pointOf(feature), zoom });
  }

  private async openReport(e: MapLayerMouseEvent): Promise<void> {
    const feature = e.features?.[0];
    if (!feature || !this.map) return;
    const { Popup } = await import('maplibre-gl');
    const p = feature.properties as Record<string, string>;

    // Built with DOM nodes, never innerHTML: labels come from the network.
    const root = document.createElement('div');
    root.className = 'report-popup';
    const title = document.createElement('strong');
    title.textContent = this.ref.typeLabel(p['incidentType']);
    const meta = document.createElement('div');
    meta.className = 'muted small';
    const date = new Date(p['occurredAt']).toLocaleDateString(this.lang(), { dateStyle: 'medium' });
    meta.textContent = [date, this.ref.governorateName(p['governorate'])].filter(Boolean).join(' · ');
    const link = document.createElement('a');
    link.href = `/reports/${encodeURIComponent(p['id'])}`;
    link.textContent = this.transloco.translate('map.openReport');
    link.addEventListener('click', (event) => {
      event.preventDefault();
      void this.router.navigate(['/reports', p['id']]);
    });
    root.append(title, meta, link);

    new Popup({ closeButton: true, maxWidth: '260px' })
      .setLngLat(pointOf(feature))
      .setDOMContent(root)
      .addTo(this.map);
  }
}

function pointOf(feature: { geometry: unknown }): [number, number] {
  return (feature.geometry as { coordinates: [number, number] }).coordinates;
}
