import { Routes } from '@angular/router';

import { staffIsAdmin, staffSignedIn } from './admin-api';

/** Staff area (moderation). Not linked from the public navigation. */
export const adminRoutes: Routes = [
  { path: 'login', loadComponent: () => import('./admin-login-page').then((m) => m.AdminLoginPage) },
  { path: 'setup', loadComponent: () => import('./admin-setup-page').then((m) => m.AdminSetupPage) },
  {
    path: '',
    canMatch: [staffSignedIn],
    loadComponent: () => import('./admin-shell').then((m) => m.AdminShell),
    children: [
      { path: '', loadComponent: () => import('./admin-queue-page').then((m) => m.AdminQueuePage) },
      { path: 'reports/:id', loadComponent: () => import('./admin-report-page').then((m) => m.AdminReportPage) },
      {
        path: 'staff',
        canMatch: [staffIsAdmin],
        loadComponent: () => import('./admin-staff-page').then((m) => m.AdminStaffPage),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
