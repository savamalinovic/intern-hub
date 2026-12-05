import { applicationStatusLabel } from './ui-labels';
import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Params, Router, RouterLink } from '@angular/router';
import { BehaviorSubject, Observable, catchError, combineLatest, finalize, map, of, switchMap } from 'rxjs';
import { AuthService } from './auth.service';
import { InternshipFilters, ResultPage, StudentApplication, StudentInternship } from './internship.models';

interface ListingRow {
  internship: StudentInternship;
  application?: StudentApplication;
}
interface ListingPage extends Omit<ResultPage<ListingRow>, 'items'> {
  items: ListingRow[];
}

@Component({
  selector: 'app-internship-list',
  standalone: true,
  imports: [DatePipe, ReactiveFormsModule, RouterLink],
  templateUrl: './internship-list.component.html'
})
export class InternshipListComponent {
  readonly statusLabel = applicationStatusLabel;
  private readonly http = inject(HttpClient);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly fb = inject(FormBuilder);
  private readonly reload = new BehaviorSubject(0);
  readonly history = this.route.snapshot.data['history'] === true;
  readonly form = this.fb.nonNullable.group({
    q: ['', Validators.maxLength(100)], companyId: [''], technologyId: ['']
  });
  readonly loading = signal(true);
  readonly error = signal('');
  readonly filterError = signal('');
  readonly filters = signal<InternshipFilters>({ companies: [], technologies: [] });
  readonly result = signal<ListingPage | null>(null);
  activeQuery: Params = {};

  constructor() {
    if (!this.history) this.loadFilters();
    combineLatest([this.route.queryParamMap, this.reload]).pipe(
      switchMap(([query]) => {
        this.error.set('');
        this.result.set(null);
        const q = (query.get('q') || '').trim();
        const companyId = this.history ? '' : query.get('companyId') || '';
        const technologyId = this.history ? '' : query.get('technologyId') || '';
        const page = query.get('page') || '0';
        this.form.reset({ q, companyId, technologyId });
        this.activeQuery = { ...(q ? { q } : {}), ...(companyId ? { companyId } : {}),
          ...(technologyId ? { technologyId } : {}), ...(page !== '0' ? { page } : {}) };
        if (q.length > 100 || !this.validNumber(page, true) || Number(page) > 2147483647
            || (companyId && !this.validNumber(companyId)) || (technologyId && !this.validNumber(technologyId))) {
          this.loading.set(false);
          this.error.set('Adresa pretrage nije ispravna. Poništite pretragu.');
          return of(null);
        }
        let params = new HttpParams().set('page', page).set('size', '10');
        if (q) params = params.set('q', q);
        if (companyId) params = params.set('companyId', companyId);
        if (technologyId) params = params.set('technologyId', technologyId);
        this.loading.set(true);
        const request: Observable<ListingPage> = this.history
          ? this.http.get<ResultPage<StudentApplication>>('/api/student/applications', { params }).pipe(
              map(page => ({ ...page, items: page.items.map(application => ({ internship: application.internship, application })) })))
          : this.http.get<ResultPage<StudentInternship>>('/api/student/internships', { params }).pipe(
              map(page => ({ ...page, items: page.items.map(internship => ({ internship })) })));
        return request.pipe(
          catchError((error: HttpErrorResponse) => { this.fail(error); return of(null); }),
          finalize(() => this.loading.set(false))
        );
      }),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(result => this.result.set(result));
  }

  search(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    const value = this.form.getRawValue();
    const queryParams: Params = {};
    if (value.q.trim()) queryParams['q'] = value.q.trim();
    if (!this.history && value.companyId) queryParams['companyId'] = value.companyId;
    if (!this.history && value.technologyId) queryParams['technologyId'] = value.technologyId;
    if (JSON.stringify(queryParams) === JSON.stringify(this.activeQuery)) this.retry();
    else void this.router.navigate([], { relativeTo: this.route, queryParams });
  }

  reset(): void {
    this.form.reset({ q: '', companyId: '', technologyId: '' });
    if (!Object.keys(this.activeQuery).length) this.retry();
    else void this.router.navigate([], { relativeTo: this.route, queryParams: {} });
  }

  pageTo(page: number): void {
    if (this.loading() || page < 0 || page >= (this.result()?.totalPages || 0)) return;
    void this.router.navigate([], { relativeTo: this.route, queryParams: { ...this.activeQuery, page: page || null } });
  }

  companyFilterPresent(): boolean {
    return this.filters().companies.some(company => String(company.id) === this.form.controls.companyId.value);
  }

  technologyFilterPresent(): boolean {
    return this.filters().technologies.some(technology => String(technology.id) === this.form.controls.technologyId.value);
  }

  retry(): void {
    if (!this.history && this.filterError()) this.loadFilters();
    this.reload.next(this.reload.value + 1);
  }

  private loadFilters(): void {
    this.filterError.set('');
    this.http.get<InternshipFilters>('/api/student/internships/filters').pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: filters => this.filters.set(filters),
      error: (error: HttpErrorResponse) => {
        if (error.status === 401) this.fail(error);
        else this.filterError.set('Filteri kompanija i tehnologija trenutno nisu dostupni. Pretraga po nazivu je dostupna.');
      }
    });
  }

  private validNumber(value: string, zero = false): boolean {
    return /^\d+$/.test(value) && Number.isSafeInteger(Number(value)) && Number(value) >= (zero ? 0 : 1);
  }

  private fail(error: HttpErrorResponse): void {
    if (error.status === 401) {
      this.auth.clear();
      void this.router.navigate(['/login'], { queryParams: { expired: '1' } });
    } else if (error.status === 400) this.error.set('Pretraga nije ispravna. Poništite je i pokušajte ponovo.');
    else this.error.set('Spisak trenutno nije dostupan. Pokušajte ponovo.');
  }
}
