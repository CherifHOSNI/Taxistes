import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import type { components } from './schema';

/** Types generated from `api/openapi.yaml` (`npm run api:types`). */
type Schemas = components['schemas'];

export type AreaDto = Schemas['AreaDto'];
export type AreaItem = Schemas['AreaItemDto'];
export type ReportLocation = Schemas['ReportLocation'];
export type IncidentType = Schemas['IncidentTypeDto'];
export type CreateReportRequest = Schemas['CreateReportRequest'];
export type ReportCreated = Schemas['ReportCreatedResponse'];
export type ReportCard = Schemas['ReportCardDto'];
export type HeatmapResponse = Schemas['HeatmapResponse'];
export type TaxiSummary = Schemas['TaxiSummaryDto'];
export type LookupResponse = Schemas['LookupResponse'];
export type Ranking = Schemas['Ranking'];
export type TaxiReportPage = Schemas['TaxiReportPage'];
export type Rights = Schemas['RightsDto'];
export type TimeStats = Schemas['TimeStats'];
export type PoiBundle = Schemas['PoiBundle'];
export type PoiKind = NonNullable<Schemas['Poi']['kind']>;
export type Polarity = NonNullable<IncidentType['polarity']>;
export type VehicleKind = NonNullable<CreateReportRequest['vehicleKind']>;
export const VEHICLE_KINDS: VehicleKind[] = ['TAXI', 'COLLECTIVE', 'LOUAGE'];
export type Reliability = NonNullable<ReportCard['reliability']>;
export type IdentityDocumentType = NonNullable<Schemas['IdentityDocumentRequest']['type']>;
export type ChallengeResponse = Schemas['ChallengeResponse'];
export type KeyProof = Schemas['KeyProof'];
export type AuthSession = Schemas['AuthSession'];
export type TokenResponse = Schemas['TokenResponse'];
export type MeResponse = Schemas['MeResponse'];
export type OwnReport = Schemas['OwnReportDto'];
export type OwnReportPage = Schemas['OwnReportPage'];
export type Device = Schemas['DeviceDto'];
export type DeviceList = Schemas['DeviceList'];
export type FlagRequest = Schemas['FlagRequest'];
export type FlagReason = FlagRequest['reason'];
export type ReportStatus = NonNullable<OwnReport['status']>;
export type LocationMode = NonNullable<OwnReport['locationMode']>;

/** GeoJSON returned by `GET /reports`; `properties` are set by `ReportService.toFeature`. */
export interface ReportFeatureProperties {
  id: string;
  incidentType: string;
  occurredAt: string;
  governorate: string | null;
  locationMode: LocationMode;
}

export interface ReportFeatureCollection {
  type: 'FeatureCollection';
  features: {
    type: 'Feature';
    geometry: { type: 'Point'; coordinates: [number, number] };
    properties: ReportFeatureProperties;
  }[];
}

/** RFC 9457 body of every API error (`ApiExceptionHandler`, `RateLimitFilter`). */
export interface Problem {
  status: number;
  title?: string;
  detail?: string;
  code?: string;
  errors?: { field: string; message: string }[];
}

export const API = '/api/v1';

/** Header carrying a Turnstile token (`app-turnstile`), for the web writes that accept one. */
export function captchaHeaders(token: string | null | undefined): Record<string, string> {
  return token ? { 'X-Turnstile-Token': token } : {};
}

export interface MapQuery {
  bbox: [number, number, number, number];
  since?: string;
  types?: string[];
}

/** Public, anonymous endpoints. Account endpoints live in {@link AccountApi}. */
@Injectable({ providedIn: 'root' })
export class PublicApi {
  private readonly http = inject(HttpClient);

  incidentTypes(): Observable<IncidentType[]> {
    return this.http.get<IncidentType[]>(`${API}/incident-types`);
  }

  governorates(): Observable<AreaDto[]> {
    return this.http.get<AreaDto[]>(`${API}/areas`, { params: { level: 'GOVERNORATE' } });
  }

  /** Typeahead over the gazetteer in the three languages (`q` needs 2 characters or more). */
  searchAreas(q: string, lang: string): Observable<AreaItem[]> {
    return this.http.get<AreaItem[]>(`${API}/areas`, {
      params: { q, limit: 8 },
      headers: { 'Accept-Language': lang },
    });
  }

  reports(query: MapQuery): Observable<ReportFeatureCollection> {
    return this.http.get<ReportFeatureCollection>(`${API}/reports`, { params: mapParams(query) });
  }

  heatmap(query: MapQuery, zoom: number): Observable<HeatmapResponse> {
    return this.http.get<HeatmapResponse>(`${API}/reports/heatmap`, {
      params: mapParams(query).set('zoom', Math.round(zoom)),
    });
  }

  report(id: string): Observable<ReportCard> {
    return this.http.get<ReportCard>(`${API}/reports/${encodeURIComponent(id)}`);
  }

  createReport(body: CreateReportRequest, captcha?: string | null): Observable<ReportCreated> {
    return this.http.post<ReportCreated>(`${API}/reports`, body, { headers: captchaHeaders(captcha) });
  }

  /** Needs an account; always 204, also when this account already flagged the report. */
  flagReport(id: string, body: FlagRequest, captcha?: string | null): Observable<void> {
    return this.http.post<void>(`${API}/reports/${encodeURIComponent(id)}/flag`, body, {
      headers: captchaHeaders(captcha),
    });
  }

  lookupTaxi(criteria: { plate?: string; number?: string; governorate?: string }): Observable<LookupResponse> {
    let params = new HttpParams();
    for (const [key, value] of Object.entries(criteria)) {
      if (value) params = params.set(key, value);
    }
    return this.http.get<LookupResponse>(`${API}/taxis/lookup`, { params });
  }

  /** Airports, stations and taxi ranks for the map layer; names in the language sent. */
  pois(lang: string): Observable<PoiBundle> {
    return this.http.get<PoiBundle>(`${API}/pois`, { headers: { 'Accept-Language': lang } });
  }

  /** Public cards of one taxi's reports, latest first; 404 below the visibility threshold. */
  taxiReports(taxiId: string, polarity: Polarity | 'ALL', page: number, size: number): Observable<TaxiReportPage> {
    const params = new HttpParams().set('polarity', polarity).set('page', page).set('size', size);
    return this.http.get<TaxiReportPage>(`${API}/taxis/${taxiId}/reports`, { params });
  }
}

function mapParams(query: MapQuery): HttpParams {
  let params = new HttpParams().set('bbox', query.bbox.map((n) => n.toFixed(5)).join(','));
  if (query.since) params = params.set('since', query.since);
  if (query.types?.length) params = params.set('types', query.types.join(','));
  return params;
}
