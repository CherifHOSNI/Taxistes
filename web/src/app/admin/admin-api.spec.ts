import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';

import { LanguageService } from '../core/language';
import { AdminApi, staffInterceptor } from './admin-api';
import { StaffSession } from './staff-session';

describe('staffInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let token: string | null;
  let cleared: boolean;
  const navigate = vi.fn();

  beforeEach(() => {
    token = 'staff-1';
    cleared = false;
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([staffInterceptor])),
        provideHttpClientTesting(),
        { provide: LanguageService, useValue: { current: () => 'fr' } },
        { provide: Router, useValue: { navigate } },
        { provide: StaffSession, useValue: { token: () => token, clear: () => (cleared = true) } },
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('adds the staff token to admin calls only, never to sign-in', () => {
    http.get('/api/v1/admin/reports').subscribe();
    http.post('/api/v1/admin/auth/login', {}).subscribe();
    http.get('/api/v1/me').subscribe();

    expect(backend.expectOne('/api/v1/admin/reports').request.headers.get('Authorization')).toBe('Bearer staff-1');
    expect(backend.expectOne('/api/v1/admin/auth/login').request.headers.has('Authorization')).toBe(false);
    expect(backend.expectOne('/api/v1/me').request.headers.has('Authorization')).toBe(false);
  });

  it('drops a rejected token and goes back to sign-in', () => {
    http.get('/api/v1/admin/stats').subscribe({ error: () => undefined });
    backend.expectOne('/api/v1/admin/stats').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(cleared).toBe(true);
    expect(navigate).toHaveBeenCalledWith(['/admin/login']);
  });
});

describe('AdminApi evidence', () => {
  let backend: HttpTestingController;
  let api: AdminApi;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    backend = TestBed.inject(HttpTestingController);
    api = TestBed.inject(AdminApi);
  });

  afterEach(() => backend.verify());

  it('fetches a file as a blob, only when asked', () => {
    let blob: Blob | undefined;
    api.evidenceContent('e-1').subscribe((b) => (blob = b));
    const req = backend.expectOne('/api/v1/admin/evidence/e-1/content');
    expect(req.request.responseType).toBe('blob');
    req.flush(new Blob(['x']));
    expect(blob).toBeInstanceOf(Blob);
  });

  it('sends the organisation only for a verified profile', () => {
    api.createStaff('a@b.tn', 'VERIFIED', ' Cabinet ').subscribe();
    expect(backend.expectOne('/api/v1/admin/staff').request.body).toEqual({
      email: 'a@b.tn',
      role: 'VERIFIED',
      organisation: 'Cabinet',
    });
    api.createStaff('c@d.tn', 'MODERATOR', 'ignored').subscribe();
    expect(backend.expectOne('/api/v1/admin/staff').request.body).toEqual({ email: 'c@d.tn', role: 'MODERATOR' });
  });
});
