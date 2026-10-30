import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';

import { Session } from '../account/session';
import { apiInterceptor } from './api-interceptor';
import { LanguageService } from './language';

describe('apiInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let token: string | null;

  beforeEach(() => {
    token = 'access-1';
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([apiInterceptor])),
        provideHttpClientTesting(),
        { provide: LanguageService, useValue: { current: () => 'ar-TN' } },
        { provide: Session, useValue: { token: () => Promise.resolve(token), signedIn: () => token !== null } },
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('adds language, install id and platform to API calls only', () => {
    http.get('/api/v1/incident-types').subscribe();
    http.get('i18n/fr.json').subscribe();

    const api = backend.expectOne('/api/v1/incident-types').request;
    expect(api.headers.get('Accept-Language')).toBe('ar-TN');
    expect(api.headers.get('X-Client-Platform')).toBe('WEB');
    expect(api.headers.get('X-Install-Id')).toMatch(/^[0-9a-f-]{36}$/);
    expect(api.headers.has('Authorization')).toBe(false);

    expect(backend.expectOne('i18n/fr.json').request.headers.has('Accept-Language')).toBe(false);
  });

  it('never sends a bearer token to /auth', () => {
    http.post('/api/v1/auth/refresh', {}).subscribe();
    expect(backend.expectOne('/api/v1/auth/refresh').request.headers.has('Authorization')).toBe(false);
  });

  it('sends the token on account routes and on report submission', async () => {
    const me = firstValueFrom(http.get('/api/v1/me'));
    await Promise.resolve();
    const req = backend.expectOne('/api/v1/me');
    expect(req.request.headers.get('Authorization')).toBe('Bearer access-1');
    req.flush({});
    await me;

    const report = firstValueFrom(http.post('/api/v1/reports', {}));
    await Promise.resolve();
    backend.expectOne('/api/v1/reports').flush({});
    await report;
  });

  it('submits a report without a token when signed out', async () => {
    token = null;
    const report = firstValueFrom(http.post('/api/v1/reports', {}));
    await Promise.resolve();
    const req = backend.expectOne('/api/v1/reports');
    expect(req.request.headers.has('Authorization')).toBe(false);
    req.flush({});
    await report;
  });

  it('sends the token on flags, and never the citizen token to /admin', async () => {
    const flag = firstValueFrom(http.post('/api/v1/reports/abc/flag', {}));
    await Promise.resolve();
    const req = backend.expectOne('/api/v1/reports/abc/flag');
    expect(req.request.headers.get('Authorization')).toBe('Bearer access-1');
    req.flush(null);
    await flag;

    http.get('/api/v1/admin/reports').subscribe();
    const admin = backend.expectOne('/api/v1/admin/reports').request;
    expect(admin.headers.has('Authorization')).toBe(false);
    expect(admin.headers.has('X-Install-Id')).toBe(false);
  });
});
