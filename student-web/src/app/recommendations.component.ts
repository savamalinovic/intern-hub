import { applicationStatusLabel } from './ui-labels';
import { DatePipe, PercentPipe } from '@angular/common';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Params, Router, RouterLink } from '@angular/router';
import { BehaviorSubject, catchError, combineLatest, finalize, interval, of, switchMap } from 'rxjs';
import { AuthService } from './auth.service';
import { RecommendationPage } from './recommendation.models';

@Component({
  selector: 'app-recommendations',
  standalone: true,
  imports: [DatePipe, PercentPipe, ReactiveFormsModule, RouterLink],
  templateUrl: './recommendations.component.html'
})
export class RecommendationsComponent {
  readonly statusLabel = applicationStatusLabel;
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly reload = new BehaviorSubject(0);
  private automaticAttempted = false;
  private refreshRequested = false;
  private retryAt = 0;
  readonly form = inject(FormBuilder).nonNullable.group({ q: ['', Validators.maxLength(100)] });
  readonly result = signal<RecommendationPage | null>(null);
  readonly loading = signal(true);
  readonly generating = signal(false);
  readonly loadError = signal('');
  readonly generationError = signal('');
  readonly notice = signal('');
  readonly retrySeconds = signal(0);
  activeQuery: Params = {};

  constructor() {
    interval(1000).pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      if (this.retryAt) this.retrySeconds.set(Math.max(0, Math.ceil((this.retryAt - Date.now()) / 1000)));
    });
    combineLatest([this.route.queryParamMap, this.reload]).pipe(
      switchMap(([query]) => {
        this.loadError.set('');
        this.result.set(null);
        const q = (query.get('q') || '').trim();
        const page = query.get('page') || '0';
        this.form.reset({ q });
        this.activeQuery = { ...(q ? { q } : {}), ...(page !== '0' ? { page } : {}) };
        if (q.length > 100 || !/^\d+$/.test(page) || !Number.isSafeInteger(Number(page)) || Number(page) > 2147483647) {
          this.loading.set(false);
          this.refreshRequested = false;
          this.loadError.set('Adresa pretrage nije ispravna. Poništite pretragu.');
          return of(null);
        }
        this.loading.set(true);
        const params = new HttpParams().set('page', page).set('size', 3).set('q', q);
        return this.http.get<RecommendationPage>('/api/student/recommendations', { params }).pipe(
          catchError((error: HttpErrorResponse) => {
            this.refreshRequested = false;
            if (!this.expired(error)) this.loadError.set(this.failureMessage(error));
            return of(null);
          }),
          finalize(() => this.loading.set(false))
        );
      }),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(page => {
      this.result.set(page);
      if (!page) return;
      const requested = this.refreshRequested;
      this.refreshRequested = false;
      if ((page.status === 'MISSING' || page.status === 'STALE')
          && (!this.automaticAttempted || requested) && !this.generating() && !this.retrySeconds()) {
        this.automaticAttempted = true;
        this.generate();
      } else if (requested && page.status === 'READY') this.notice.set('Preporuke su ažurne.');
    });
  }

  search(): void {
    if (this.generating()) return;
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    const q = this.form.controls.q.value.trim();
    const queryParams: Params = q ? { q } : {};
    if (JSON.stringify(queryParams) === JSON.stringify(this.activeQuery)) this.reload.next(this.reload.value + 1);
    else void this.router.navigate([], { relativeTo: this.route, queryParams });
  }

  reset(): void {
    if (this.generating()) return;
    this.form.reset({ q: '' });
    if (!Object.keys(this.activeQuery).length) this.reload.next(this.reload.value + 1);
    else void this.router.navigate([], { relativeTo: this.route, queryParams: {} });
  }

  pageTo(page: number): void {
    if (this.loading() || this.generating() || page < 0 || page >= (this.result()?.totalPages || 0)) return;
    void this.router.navigate([], { relativeTo: this.route, queryParams: { ...this.activeQuery, page: page || null } });
  }

  refresh(): void {
    if (this.loading() || this.generating() || this.retrySeconds()) return;
    this.loadError.set(''); this.generationError.set(''); this.notice.set('');
    this.refreshRequested = true;
    this.reload.next(this.reload.value + 1);
  }

  detailQuery(): Params { return { ...this.activeQuery, from: 'recommendations' }; }

  private generate(): void {
    this.generating.set(true);
    this.generationError.set(''); this.notice.set('');
    this.auth.withCsrf(headers => this.http.post<RecommendationPage>('/api/student/recommendations', {}, { headers })).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.generating.set(false))
    ).subscribe({
      next: () => this.reload.next(this.reload.value + 1),
      error: (error: HttpErrorResponse) => {
        if (this.expired(error)) return;
        if (error.status === 409 && error.error?.code === 'CV_REQUIRED') {
          this.reload.next(this.reload.value + 1);
        } else this.generationError.set(this.failureMessage(error));
      }
    });
  }

  private failureMessage(error: HttpErrorResponse): string {
    if (error.status === 429) {
      const raw = error.headers.get('Retry-After');
      const seconds = raw && /^\d+$/.test(raw.trim()) ? Number(raw.trim()) : null;
      const date = raw && seconds === null ? Date.parse(raw) : NaN;
      const delay = seconds !== null && Number.isFinite(seconds) ? seconds * 1000
        : Number.isFinite(date) ? Math.max(0, date - Date.now()) : 30000;
      this.retryAt = Date.now() + Math.max(1000, delay);
      this.retrySeconds.set(Math.max(1, Math.ceil(delay / 1000)));
      return 'Dostignuto je ograničenje zahtjeva za preporuke. Pokušajte kasnije.';
    }
    if (error.status === 409 && error.error?.code === 'GENERATION_IN_PROGRESS')
      return 'Preporuke se već pripremaju. Pokušajte uskoro.';
    if (error.status === 409)
      return 'CV ili podaci o praksama su promijenjeni tokom pripreme preporuka. Pokušajte ponovo.';
    if (error.status === 400) return 'Pretraga nije ispravna. Poništite je i pokušajte ponovo.';
    if (error.status === 413) return 'Previše je podataka za jedan zahtjev. Pregled praksi je i dalje dostupan.';
    if (error.status === 502) return 'Servis za preporuke nije vratio ispravan rezultat. Pokušajte kasnije.';
    if (error.status === 504) return 'Priprema preporuka je predugo trajala. Pokušajte kasnije.';
    return 'Preporuke trenutno nisu dostupne. Pregled praksi i prijavljivanje su i dalje dostupni.';
  }

  private expired(error: HttpErrorResponse): boolean {
    if (error.status !== 401) return false;
    this.auth.clear();
    void this.router.navigate(['/login'], { queryParams: { expired: '1' } });
    return true;
  }
}
