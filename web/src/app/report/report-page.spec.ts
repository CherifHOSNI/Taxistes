import { ReportDraft, toLocalInput, toRequest } from './report-page';

const blank: ReportDraft = {
  incidentType: 'REFUSED_TO_STOP',
  vehicleKind: 'TAXI',
  plate: '',
  taxiNumber: '',
  occurredAt: '',
  mode: 'APPROXIMATE',
  point: null,
  area: null,
  description: '',
};

describe('toRequest', () => {
  it('sends only the incident type and the vehicle when nothing else is filled in', () => {
    expect(toRequest(blank)).toEqual({ incidentType: 'REFUSED_TO_STOP', vehicleKind: 'TAXI' });
  });

  it('sends the kind of vehicle', () => {
    expect(toRequest({ ...blank, incidentType: 'OVERLOADED', vehicleKind: 'LOUAGE' })).toEqual({
      incidentType: 'OVERLOADED',
      vehicleKind: 'LOUAGE',
    });
  });

  it('trims text and drops blank fields', () => {
    const request = toRequest({ ...blank, plate: '  123 TU 4567 ', taxiNumber: '   ', description: ' late ' });
    expect(request).toEqual({
      incidentType: 'REFUSED_TO_STOP',
      vehicleKind: 'TAXI',
      plate: '123 TU 4567',
      description: 'late',
    });
  });

  it('snaps an approximate pin to the 100 m grid before sending it', () => {
    const point = { lat: 36.80651, lon: 10.18149 };
    expect(toRequest({ ...blank, point }).location).toEqual({ mode: 'APPROXIMATE', point: { lat: 36.807, lon: 10.181 } });
    expect(toRequest({ ...blank, point, mode: 'EXACT' }).location).toEqual({ mode: 'EXACT', point });
  });

  it('sends only the area code in AREA mode, never the pin', () => {
    const area = { code: 'TN-12-51', name: 'Ariana Médina', level: 'DELEGATION' as const };
    const request = toRequest({ ...blank, mode: 'AREA', area, point: { lat: 36.8, lon: 10.1 } });
    expect(request.location).toEqual({ mode: 'AREA', areaCode: 'TN-12-51' });
    expect(JSON.stringify(request)).not.toContain('36.8');
  });

  it('sends no location when nothing was placed', () => {
    expect(toRequest({ ...blank, mode: 'AREA' }).location).toBeUndefined();
    expect(toRequest({ ...blank, mode: 'EXACT' }).location).toBeUndefined();
  });

  it('turns the local date-time input into an ISO instant', () => {
    const local = toLocalInput(new Date(2026, 9, 29, 14, 5));
    expect(local).toBe('2026-10-29T14:05');
    expect(toRequest({ ...blank, occurredAt: local }).occurredAt).toBe(new Date(2026, 9, 29, 14, 5).toISOString());
  });
});
