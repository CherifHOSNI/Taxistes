import { ReportDraft, toLocalInput, toRequest } from './report-page';

const blank: ReportDraft = {
  incidentType: 'REFUSED_TO_STOP',
  plate: '',
  taxiNumber: '',
  occurredAt: '',
  point: null,
  precision: 'approximate',
  governorateCode: '',
  description: '',
};

describe('toRequest', () => {
  it('sends only the incident type when nothing else is filled in', () => {
    expect(toRequest(blank)).toEqual({ incidentType: 'REFUSED_TO_STOP' });
  });

  it('trims text and drops blank fields', () => {
    const request = toRequest({ ...blank, plate: '  123 TU 4567 ', taxiNumber: '   ', description: ' late ' });
    expect(request).toEqual({ incidentType: 'REFUSED_TO_STOP', plate: '123 TU 4567', description: 'late' });
  });

  it('sends a pin as approximate unless the reporter chose exact', () => {
    const point = { lat: 36.8065, lon: 10.1815 };
    expect(toRequest({ ...blank, point })).toMatchObject({ location: point, shareExactLocation: false });
    expect(toRequest({ ...blank, point, precision: 'exact' })).toMatchObject({ shareExactLocation: true });
  });

  it('sends the governorate only when there is no pin', () => {
    expect(toRequest({ ...blank, governorateCode: 'TN-11' }).governorateCode).toBe('TN-11');
    const withPin = toRequest({ ...blank, governorateCode: 'TN-11', point: { lat: 36.8, lon: 10.1 } });
    expect(withPin.governorateCode).toBeUndefined();
  });

  it('turns the local date-time input into an ISO instant', () => {
    const local = toLocalInput(new Date(2026, 9, 29, 14, 5));
    expect(local).toBe('2026-10-29T14:05');
    expect(toRequest({ ...blank, occurredAt: local }).occurredAt).toBe(new Date(2026, 9, 29, 14, 5).toISOString());
  });
});
