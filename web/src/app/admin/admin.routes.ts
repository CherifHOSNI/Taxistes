import { Routes } from '@angular/router';

import { staffIsAdmin, staffIsModerator, staffSignedIn } from './admin-api';

/** Staff area (moderation, and evidence for verified profiles). Not linked from the public navigation. */
export const adminRoutes: Routes = [
  { path: 'login', loadComponent: () => import('./admin-login-page').then((m) => m.AdminLoginPage) },
  { path: 'setup', loadComponent: () => import('./admin-setup-page').then((m) => m.AdminSetupPage) },
  {
    path: '',
    canMatch: [staffSignedIn],
    loadComponent: () => import('./admin-shell').then((m) => m.AdminShell),
    children: [
      {
        path: '',
        pathMatch: 'full',
        canMatch: [staffIsModerator],
        loadComponent: () => import('./admin-queue-page').then((m) => m.AdminQueuePage),
      },
      // a verified profile has no queue: its home is the evidence
      { path: '', pathMatch: 'full', redirectTo: 'evidence' },
      {
        path: 'reports/:id',
        canMatch: [staffIsModerator],
        loadComponent: () => import('./admin-report-page').then((m) => m.AdminReportPage),
      },
      { path: 'evidence', loadComponent: () => import('./admin-evidence-page').then((m) => m.AdminEvidencePage) },
      {
        path: 'evidence/:id',
        loadComponent: () => import('./admin-evidence-report-page').then((m) => m.AdminEvidenceReportPage),
      },
      {
        path: 'staff',
        canMatch: [staffIsAdmin],
        loadComponent: () => import('./admin-staff-page').then((m) => m.AdminStaffPage),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
