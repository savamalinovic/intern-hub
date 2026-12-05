import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Params, Router, RouterLink } from '@angular/router';
import { BehaviorSubject, catchError, combineLatest, finalize, of, switchMap } from 'rxjs';
import { AuthService } from './auth.service';
import { ResultPage } from './internship.models';
import { Practice } from './practice.models';

@Component({
  selector: 'app-practice-list',
  standalone: true,
  imports: [DatePipe, ReactiveFormsModule, RouterLink],
  templateUrl: './practice-list.component.html'
})
export class PracticeListComponent {
  private readonly http = inject(HttpClient);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly reload = new BehaviorSubject(0);
  readonly form = inject(FormBuilder).nonNullable.group({ q: ['', Validators.maxLength(100)] });
  readonly loading = signal(true);
  readonly error = signal('');
  readonly result = signal<ResultPage<Practice> | null>(null);
  activeQuery: Params = {};

  constructor() {
    combineLatest([this.route.queryParamMap, this.reload]).pipe(
      switchMap(([query]) => {
        const q = (query.get('q') || '').trim();
        const page = query.get('page') || '0';
        this.error.set('');
        this.result.set(null);
        this.form.reset({ q });
        this.activeQuery = { ...(q ? { q } : {}), ...(page !== '0' ? { page } : {}) };
        if (q.length > 100 || !/^\d+$/.test(page) || !Number.isSafeInteger(Number(page)) || Number(page) > 2147483647) {
          this.loading.set(false);
          this.error.set('Adresa pretrage nije ispravna. Poništite pretragu.');
          return of(null);
        }
        this.loading.set(true);
        const params = new HttpParams().set('page', page).set('size', 10).set('q', q);
        return this.http.get<ResultPage<Practice>>('/api/student/practices', { params }).pipe(
          catchError((error: HttpErrorResponse) => { this.fail(error); return of(null); }),
          finalize(() => this.loading.set(false))
        );
      }),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(page => this.result.set(page));
  }

  search(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    const q = this.form.controls.q.value.trim();
    const queryParams: Params = q ? { q } : {};
    if (JSON.stringify(queryParams) === JSON.stringify(this.activeQuery)) this.retry();
    else void this.router.navigate([], { relativeTo: this.route, queryParams });
  }

  reset(): void {
    this.form.reset({ q: '' });
    if (!Object.keys(this.activeQuery).length) this.retry();
    else void this.router.navigate([], { relativeTo: this.route, queryParams: {} });
  }

  pageTo(page: number): void {
    if (this.loading() || page < 0 || page >= (this.result()?.totalPages || 0)) return;
    void this.router.navigate([], { relativeTo: this.route, queryParams: { ...this.activeQuery, page: page || null } });
  }

  diaryQuery(): Params {
    return { ...(this.activeQuery['q'] ? { practiceQ: this.activeQuery['q'] } : {}),
      ...(this.activeQuery['page'] ? { practicePage: this.activeQuery['page'] } : {}) };
  }

  retry(): void { this.reload.next(this.reload.value + 1); }

  private fail(error: HttpErrorResponse): void {
    if (error.status === 401) {
      this.auth.clear();
      void this.router.navigate(['/login'], { queryParams: { expired: '1' } });
    } else if (error.status === 400) this.error.set('Pretraga nije ispravna. Poništite je i pokušajte ponovo.');
    else this.error.set('Moje prakse trenutno nisu dostupne. Pokušajte ponovo.');
  }
}
