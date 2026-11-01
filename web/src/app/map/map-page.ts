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
import { Location } from '@angular/common';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import type { ExpressionSpecification, GeoJSONSource, Map as MapLibreMap, MapLayerMouseEvent } from 'maplibre-gl';
import { Subject, Subscription, debounceTime } from 'rxjs';

import { MapQuery, PoiKind, PublicApi, ReportFeatureCollection } from '../api/api';
import { APP_CONFIG } from '../core/config';
import { LanguageService } from '../core/language';
import { ReferenceData, SEVERITY_COLORS, typeColor } from '../core/reference-data';
import { Icon } from '../shared/icon';
import { createMap, sinceFor, Period, PERIODS, viewBox } from './map-support';
import { MapView, MapViewMemory, viewParams } from './map-view-memory';

type Mode = 'points' | 'heatmap';

const EMPTY: ReportFeatureCollection = { type: 'FeatureCollection', features: [] };
const MAX_POINTS = 500; // server default limit of GET /reports

/** Kinds of the points-of-interest layer and their dot colour (distinct from the severity scale). */
const POI_KINDS: { kind: PoiKind; color: string }[] = [
  { kind: 'AIRPORT', color: '#1b1f2a' },
  { kind: 'TRAIN_STATION', color: '#0369a1' },
  { kind: 'BUS_STATION', color: '#7c3aed' },
  { kind: 'FERRY_TERMINAL', color: '#0f766e' },
  { kind: 'TAXI_RANK', color: '#a16207' },
];

@Component({
  selector: 'app-map-page',
  imports: [RouterLink, TranslocoPipe, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './map-page.html',
  styleUrl: './map-page.css',
})
export class MapPage {
  private readonly api = inject(PublicApi);
  private readonly config = inject(APP_CONFIG);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly location = inject(Location);
  private readonly memory = inject(MapViewMemory);
  private readonly lang = inject(LanguageService).current;
  protected readonly ref = inject(ReferenceData);

  private readonly container = viewChild.required<ElementRef<HTMLElement>>('map');
  private map?: MapLibreMap;
  /** Set once the sources and layers exist; the style may report itself unloaded again while glyphs load. */
  private ready = false;
  private readonly reload$ = new Subject<void>();
  private request?: Subscription;

  protected readonly mode = signal<Mode>('points');
  protected readonly period = signal<Period>('year');
  protected readonly selectedTypes = signal<ReadonlySet<string>>(new Set());
  protected readonly filtersOpen = signal(false);
  /** The points-of-interest layer (Phase 10), off until asked for. */
  protected readonly showPois = signal(false);
  protected readonly poiKinds = POI_KINDS;
  private poisLoaded: string | null = null;
  protected readonly count = signal<number | null>(null);
  protected readonly loadError = signal(false);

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
    effect(() => this.applyPois(this.showPois(), this.lang()));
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

  private async initMap(): Promise<void> {
    const map = await createMap(this.container().nativeElement, this.config, this.lang());
    this.map = map;
    // `/map?lat=36.8&lon=10.18&zoom=15` opens on a place (shared links, the back button, end-to-end tests);
    // without it, on the view left earlier in this visit (back from a report card)
    const view = this.viewFromUrl() ?? this.memory.last;
    if (view) {
      map.jumpTo({ center: [view.lon, view.lat], zoom: view.zoom });
    }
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
          'text-font': ['Noto Sans Bold'], // both base maps (OpenFreeMap, our Protomaps build) ship it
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

      // points of interest under the reports, labelled from street zoom on
      map.addSource('pois', { type: 'geojson', data: EMPTY });
      map.addLayer(
        {
          id: 'pois',
          type: 'circle',
          source: 'pois',
          layout: { visibility: 'none' },
          paint: {
            'circle-color': [
              'match', ['get', 'kind'], ...POI_KINDS.flatMap((k) => [k.kind, k.color]), '#4b5563',
            ] as unknown as ExpressionSpecification,
            'circle-radius': ['interpolate', ['linear'], ['zoom'], 6, 3, 13, 7],
            'circle-stroke-color': '#ffffff',
            'circle-stroke-width': 1.5,
          },
        },
        'heat',
      );
      map.addLayer({
        id: 'poi-labels',
        type: 'symbol',
        source: 'pois',
        minzoom: 12,
        layout: {
          visibility: 'none',
          'text-field': ['coalesce', ['get', 'name'], ''],
          'text-font': ['Noto Sans Regular'],
          'text-size': 12,
          'text-offset': [0, 1.1],
          'text-anchor': 'top',
          'text-optional': true,
        },
        paint: { 'text-color': '#1b1f2a', 'text-halo-color': '#ffffff', 'text-halo-width': 1.5 },
      });

      map.on('click', 'clusters', (e) => void this.zoomIntoCluster(e));
      map.on('click', 'report', (e) => this.openReport(e));
      for (const layer of ['clusters', 'report']) {
        map.on('mouseenter', layer, () => (map.getCanvas().style.cursor = 'pointer'));
        map.on('mouseleave', layer, () => (map.getCanvas().style.cursor = ''));
      }
      map.on('moveend', () => {
        this.rememberView(map);
        this.reload$.next();
      });
      this.rememberView(map); // the opening view, restored above, is in the URL before any move
      this.ready = true;
      this.applyPois(this.showPois(), this.lang());
      this.reload$.next();
    });
  }

  /** Shows or hides the points of interest; they are fetched once per language. */
  private applyPois(show: boolean, lang: string): void {
    const map = this.map;
    if (!map || !this.ready) return;
    for (const layer of ['pois', 'poi-labels']) map.setLayoutProperty(layer, 'visibility', show ? 'visible' : 'none');
    if (!show || this.poisLoaded === lang) return;
    this.poisLoaded = lang;
    this.api.pois(lang).subscribe({
      next: (bundle) =>
        (map.getSource('pois') as GeoJSONSource).setData({
          type: 'FeatureCollection',
          features: (bundle.pois ?? []).map((p) => ({
            type: 'Feature',
            geometry: { type: 'Point', coordinates: [p.lon!, p.lat!] },
            properties: { kind: p.kind, name: p.name ?? null },
          })),
        }),
      error: () => (this.poisLoaded = null),
    });
  }

  private viewFromUrl(): MapView | null {
    const params = this.route.snapshot.queryParamMap;
    const [lat, lon] = [Number(params.get('lat')), Number(params.get('lon'))];
    if (!params.has('lat') || !params.has('lon') || !Number.isFinite(lat) || !Number.isFinite(lon)) return null;
    return { lat, lon, zoom: Number(params.get('zoom')) || 15 };
  }

  /** The URL follows the view (without a history entry per move), so back and reload return to it. */
  private rememberView(map: MapLibreMap): void {
    const center = map.getCenter();
    const view = { lat: center.lat, lon: center.lng, zoom: map.getZoom() };
    this.memory.last = view;
    this.location.replaceState('/map', viewParams(view));
  }

  private load(): void {
    const map = this.map;
    if (!map || !this.ready) return;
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
    const pairs = types.flatMap((t) => [t.code!, typeColor(t)]);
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

  /** A tap on a point opens that report. */
  private openReport(e: MapLayerMouseEvent): void {
    const id = e.features?.[0]?.properties?.['id'];
    if (id) void this.router.navigate(['/reports', id]);
  }
}

function pointOf(feature: { geometry: unknown }): [number, number] {
  return (feature.geometry as { coordinates: [number, number] }).coordinates;
}
