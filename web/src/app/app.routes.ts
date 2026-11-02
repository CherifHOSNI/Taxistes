import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', loadComponent: () => import('./home/home-page').then((m) => m.HomePage) },
  { path: 'map', loadComponent: () => import('./map/map-page').then((m) => m.MapPage) },
  { path: 'report', loadComponent: () => import('./report/report-page').then((m) => m.ReportPage) },
  { path: 'reports/:id', loadComponent: () => import('./report/report-card-page').then((m) => m.ReportCardPage) },
  { path: 'taxi', loadComponent: () => import('./taxi/taxi-page').then((m) => m.TaxiPage) },
  { path: 'taxi/qr', loadComponent: () => import('./taxi/taxi-qr-page').then((m) => m.TaxiQrPage) },
  { path: 'taxi/:id/reports', loadComponent: () => import('./taxi/taxi-reports-page').then((m) => m.TaxiReportsPage) },
  { path: 'account', loadComponent: () => import('./account/account-page').then((m) => m.AccountPage) },
  { path: 'stats', loadComponent: () => import('./stats/stats-page').then((m) => m.StatsPage) },
  { path: 'emergency', loadComponent: () => import('./help/emergency-page').then((m) => m.EmergencyPage) },
  { path: 'rights', loadComponent: () => import('./help/rights-page').then((m) => m.RightsPage) },
  { path: 'about', loadComponent: () => import('./about/about-page').then((m) => m.AboutPage) },
  { path: 'admin', loadChildren: () => import('./admin/admin.routes').then((m) => m.adminRoutes) },
  { path: '**', redirectTo: '' },
];
