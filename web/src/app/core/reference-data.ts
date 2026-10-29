import { httpResource } from '@angular/common/http';
import { Injectable, computed, inject } from '@angular/core';

import { API, AreaDto, IncidentType } from '../api/api';
import { LanguageService } from './language';

/** Incident types and governorates, labelled by the server in the current language. */
@Injectable({ providedIn: 'root' })
export class ReferenceData {
  private readonly lang = inject(LanguageService).current;

  // The header makes the request differ per language, so switching language re-fetches.
  readonly incidentTypes = httpResource<IncidentType[]>(
    () => ({ url: `${API}/incident-types`, headers: { 'Accept-Language': this.lang() } }),
    { defaultValue: [] },
  );

  readonly governorates = httpResource<AreaDto[]>(
    () => ({ url: `${API}/areas`, params: { level: 'GOVERNORATE' }, headers: { 'Accept-Language': this.lang() } }),
    { defaultValue: [] },
  );

  private readonly typesByCode = computed(() => new Map(this.incidentTypes.value().map((t) => [t.code!, t])));
  private readonly governoratesByCode = computed(() => new Map(this.governorates.value().map((g) => [g.code!, g])));

  type(code: string | undefined): IncidentType | undefined {
    return code ? this.typesByCode().get(code) : undefined;
  }

  typeLabel(code: string | undefined): string {
    return this.type(code)?.label ?? code ?? '';
  }

  governorateName(code: string | null | undefined): string {
    return (code && this.governoratesByCode().get(code)?.name) || code || '';
  }
}

/** Severity colours from `mockups/_shared/tokens.md` (1 = minor … 5 = critical). */
export const SEVERITY_COLORS = ['#22C55E', '#84CC16', '#F59E0B', '#F97316', '#DC2626'] as const;

export function severityColor(severity: number | undefined): string {
  const index = Math.min(Math.max((severity ?? 3) - 1, 0), 4);
  return SEVERITY_COLORS[index];
}
