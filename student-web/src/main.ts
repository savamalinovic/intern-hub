import { registerLocaleData } from '@angular/common';
import localeSrLatn from '@angular/common/locales/sr-Latn';
import { LOCALE_ID } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { bootstrapApplication } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { AppComponent } from './app/app.component';
import { authGuard } from './app/auth.guard';
import { DashboardComponent } from './app/dashboard.component';
import { CvComponent } from './app/cv.component';
import { LoginComponent } from './app/login.component';
import { InternshipListComponent } from './app/internship-list.component';
import { InternshipDetailComponent } from './app/internship-detail.component';
import { PracticeListComponent } from './app/practice-list.component';
import { PracticeDetailComponent } from './app/practice-detail.component';
import { RecommendationsComponent } from './app/recommendations.component';

registerLocaleData(localeSrLatn);

bootstrapApplication(AppComponent, { providers: [{ provide: LOCALE_ID, useValue: 'sr-Latn' }, provideHttpClient(), provideRouter([
  { path: 'login', component: LoginComponent },
  { path: 'cv', component: CvComponent, canActivate: [authGuard] },
  { path: 'cv/preview', component: CvComponent, canActivate: [authGuard] },
  { path: 'internships', component: InternshipListComponent, canActivate: [authGuard] },
  { path: 'internships/:id', component: InternshipDetailComponent, canActivate: [authGuard] },
  { path: 'applications', component: InternshipListComponent, data: { history: true }, canActivate: [authGuard] },
  { path: 'applications/:id', component: InternshipDetailComponent, data: { history: true }, canActivate: [authGuard] },
  { path: 'practices', component: PracticeListComponent, canActivate: [authGuard] },
  { path: 'practices/:id', component: PracticeDetailComponent, canActivate: [authGuard] },
  { path: 'recommendations', component: RecommendationsComponent, canActivate: [authGuard] },
  { path: 'dashboard', component: DashboardComponent, canActivate: [authGuard] },
  { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
  { path: '**', redirectTo: 'dashboard' }
])] }).catch((error: unknown) => console.error(error));
