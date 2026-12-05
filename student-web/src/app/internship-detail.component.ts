import { applicationStatusLabel } from './ui-labels';
import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Params, Router, RouterLink } from '@angular/router';
import { BehaviorSubject, Observable, catchError, combineLatest, filter, finalize, map, of, switchMap, takeUntil } from 'rxjs';
import { AuthService } from './auth.service';
import { StudentApplication, StudentInternship } from './internship.models';

interface Detail { internship: StudentInternship; application: StudentApplication | null; }

@Component({
  selector: 'app-internship-detail',
  standalone: true,
  imports: [DatePipe, RouterLink],
  templateUrl: './internship-detail.component.html'
})
export class InternshipDetailComponent {
  readonly statusLabel = applicationStatusLabel;
  private readonly http = inject(HttpClient);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly reload = new BehaviorSubject(0);
  readonly history = this.route.snapshot.data['history'] === true;
  readonly fromRecommendations = !this.history && this.route.snapshot.queryParamMap.get('from') === 'recommendations';
  readonly loading = signal(true);
  readonly applying = signal(false);
  readonly conflict = signal(false);
  readonly error = signal('');
  readonly detail = signal<Detail | null>(null);
  readonly submitted = this.history && this.route.snapshot.queryParamMap.get('submitted') === '1';
  readonly backQuery: Params = Object.fromEntries(this.route.snapshot.queryParamMap.keys
    .filter(key => ['q', 'page', 'companyId', 'technologyId'].includes(key))
    .map(key => [key, this.route.snapshot.queryParamMap.get(key)]));

  constructor() {
    combineLatest([this.route.paramMap, this.reload]).pipe(
      switchMap(([params]) => {
        this.error.set('');
        this.detail.set(null);
        this.conflict.set(false);
        const rawId = params.get('id') || '';
        const id = Number(rawId);
        if (!/^\d+$/.test(rawId) || !Number.isSafeInteger(id) || id < 1) {
          this.loading.set(false);
          this.error.set(this.history ? 'Prijava nije pronađena.' : 'Praksa nije pronađena.');
          return of(null);
        }
        this.loading.set(true);
        const request: Observable<Detail> = this.history
          ? this.http.get<StudentApplication>('/api/student/applications/' + id).pipe(
              map(application => ({ internship: application.internship, application })))
          : this.http.get<StudentInternship>('/api/student/internships/' + id).pipe(
              map(internship => ({ internship, application: null })));
        return request.pipe(
          catchError((error: HttpErrorResponse) => { this.fail(error); return of(null); }),
          finalize(() => this.loading.set(false))
        );
      }),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(detail => this.detail.set(detail));
  }

  refresh(): void { this.reload.next(this.reload.value + 1); }

  apply(): void {
    const current = this.detail();
    if (!current || this.history || this.applying() || this.loading() || this.conflict()
        || !current.internship.available || current.internship.applicationId) return;
    const id = current.internship.id;
    this.applying.set(true);
    this.error.set('');
    this.auth.withCsrf(headers => this.http.post<StudentApplication>(
      '/api/student/internships/' + id + '/applications', {}, { headers })).pipe(
      takeUntil(this.route.paramMap.pipe(filter(params => Number(params.get('id')) !== id))),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.applying.set(false))
    ).subscribe({
      next: application => {
        this.detail.set({ internship: application.internship, application });
        void this.router.navigate(['/applications', application.id], { queryParams: { submitted: '1' } });
      },
      error: (error: HttpErrorResponse) => {
        if (error.status === 409) {
          this.conflict.set(true);
          this.error.set('Već ste prijavljeni na ovu praksu. Učitajte detalje da vidite prijavu.');
        } else if (error.status === 404) {
          this.detail.update(detail => detail ? { ...detail, internship: { ...detail.internship, available: false } } : null);
          this.error.set('Praksa više nije dostupna za prijavljivanje. Poslate prijave ostaju u odjeljku Moje prijave.');
        } else this.fail(error);
      }
    });
  }

  private fail(error: HttpErrorResponse): void {
    if (error.status === 401) {
      this.auth.clear();
      void this.router.navigate(['/login'], { queryParams: { expired: '1' } });
    } else if (error.status === 404) this.error.set(this.history
      ? 'Prijava nije pronađena. Dostupne su samo vaše prijave.'
      : 'Praksa nije dostupna. Pogledajte dostupne prakse ili ranije prijave u odjeljku Moje prijave.');
    else this.error.set('Podaci trenutno nisu dostupni. Pokušajte ponovo.');
  }
}
