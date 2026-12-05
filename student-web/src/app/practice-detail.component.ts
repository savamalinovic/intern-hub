import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { ActivatedRoute, Params, Router, RouterLink } from '@angular/router';
import { BehaviorSubject, catchError, combineLatest, filter, finalize, of, switchMap, takeUntil } from 'rxjs';
import { AuthService } from './auth.service';
import { ResultPage } from './internship.models';
import { DiaryEntry, PracticeDetail } from './practice.models';

@Component({
  selector: 'app-practice-detail',
  standalone: true,
  imports: [DatePipe, ReactiveFormsModule, RouterLink],
  templateUrl: './practice-detail.component.html'
})
export class PracticeDetailComponent {
  private readonly http = inject(HttpClient);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly fb = inject(FormBuilder);
  private readonly reloadDetail = new BehaviorSubject(0);
  private readonly reloadEntries = new BehaviorSubject(0);
  private loadedPracticeId = 0;
  readonly detail = signal<PracticeDetail | null>(null);
  readonly entries = signal<ResultPage<DiaryEntry> | null>(null);
  readonly detailLoading = signal(true);
  readonly entriesLoading = signal(true);
  readonly pending = signal(false);
  readonly detailError = signal('');
  readonly entriesError = signal('');
  readonly editorError = signal('');
  readonly success = signal('');
  readonly conflict = signal(false);
  readonly editing = signal(false);
  readonly revision = signal(0);
  readonly searchForm = this.fb.nonNullable.group({ q: ['', Validators.maxLength(100)] });
  readonly form = this.fb.nonNullable.group({
    weekStart: ['', [Validators.required, (control: AbstractControl) => this.validateWeek(control)]],
    activities: ['', [Validators.required, Validators.maxLength(5000), (control: AbstractControl) =>
      typeof control.value === 'string' && !control.value.trim() ? { blank: true } : null]],
    confirmDelete: [false]
  });
  activeQuery: Params = {};
  backQuery: Params = {};

  constructor() {
    combineLatest([this.route.paramMap, this.reloadDetail]).pipe(
      switchMap(([params]) => {
        const id = this.validId(params.get('id'));
        this.detailError.set('');
        this.detail.set(null);
        if (!id) {
          this.detailLoading.set(false);
          this.detailError.set('Praksa nije pronađena.');
          return of(null);
        }
        if (id !== this.loadedPracticeId) { this.loadedPracticeId = id; this.resetEditor(); }
        this.detailLoading.set(true);
        return this.http.get<PracticeDetail>('/api/student/practices/' + id).pipe(
          catchError((error: HttpErrorResponse) => {
            if (!this.expired(error)) this.detailError.set(error.status === 404
              ? 'Praksa nije pronađena. Dnevnik je dostupan samo za prihvaćene prijave.'
              : 'Detalji prakse trenutno nisu dostupni. Pokušajte ponovo.');
            return of(null);
          }),
          finalize(() => this.detailLoading.set(false))
        );
      }),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(detail => { this.detail.set(detail); this.form.controls.weekStart.updateValueAndValidity(); });

    combineLatest([this.route.paramMap, this.route.queryParamMap, this.reloadEntries]).pipe(
      switchMap(([params, query]) => {
        const id = this.validId(params.get('id'));
        const q = (query.get('q') || '').trim();
        const page = query.get('page') || '0';
        this.entries.set(null);
        this.entriesError.set('');
        this.searchForm.reset({ q });
        this.backQuery = { ...(query.get('practiceQ') ? { q: query.get('practiceQ') } : {}),
          ...(query.get('practicePage') ? { page: query.get('practicePage') } : {}) };
        this.activeQuery = { ...(q ? { q } : {}), ...(page !== '0' ? { page } : {}),
          ...(query.get('practiceQ') ? { practiceQ: query.get('practiceQ') } : {}),
          ...(query.get('practicePage') ? { practicePage: query.get('practicePage') } : {}) };
        if (!id || q.length > 100 || !/^\d+$/.test(page) || !Number.isSafeInteger(Number(page)) || Number(page) > 2147483647) {
          this.entriesLoading.set(false);
          this.entriesError.set('Adresa pretrage dnevnika nije ispravna. Poništite pretragu.');
          return of(null);
        }
        this.entriesLoading.set(true);
        const options = new HttpParams().set('page', page).set('size', 10).set('q', q);
        return this.http.get<ResultPage<DiaryEntry>>('/api/student/practices/' + id + '/entries', { params: options }).pipe(
          catchError((error: HttpErrorResponse) => {
            if (!this.expired(error)) this.entriesError.set(error.status === 404
              ? 'Dnevnik nije dostupan za ovu prijavu.' : 'Unosi dnevnika trenutno nisu dostupni. Pokušajte ponovo.');
            return of(null);
          }),
          finalize(() => this.entriesLoading.set(false))
        );
      }),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(entries => this.entries.set(entries));
  }

  refreshDetails(): void { this.reloadDetail.next(this.reloadDetail.value + 1); }
  refreshEntries(): void { this.reloadEntries.next(this.reloadEntries.value + 1); }

  search(): void {
    this.searchForm.markAllAsTouched();
    if (this.searchForm.invalid) return;
    const queryParams = { ...this.activeQuery };
    delete queryParams['page'];
    delete queryParams['q'];
    const q = this.searchForm.controls.q.value.trim();
    if (q) queryParams['q'] = q;
    if (JSON.stringify(queryParams) === JSON.stringify(this.activeQuery)) this.refreshEntries();
    else void this.router.navigate([], { relativeTo: this.route, queryParams });
  }

  resetSearch(): void {
    const queryParams = { ...this.activeQuery };
    delete queryParams['q']; delete queryParams['page'];
    this.searchForm.reset({ q: '' });
    if (JSON.stringify(queryParams) === JSON.stringify(this.activeQuery)) this.refreshEntries();
    else void this.router.navigate([], { relativeTo: this.route, queryParams });
  }

  pageTo(page: number): void {
    if (this.entriesLoading() || page < 0 || page >= (this.entries()?.totalPages || 0)) return;
    void this.router.navigate([], { relativeTo: this.route, queryParams: { ...this.activeQuery, page: page || null } });
  }

  newEntry(): void {
    if (this.pending()) return;
    this.resetEditor();
  }

  private resetEditor(): void {
    this.form.reset({ weekStart: '', activities: '', confirmDelete: false });
    this.revision.set(0); this.editing.set(false); this.conflict.set(false);
    this.editorError.set(''); this.success.set('');
  }

  edit(entry: DiaryEntry): void {
    if (this.pending()) return;
    this.applyEntry(entry);
    this.editorError.set(''); this.success.set('');
    document.getElementById('entry-editor')?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.pending() || this.conflict() || !this.detail()) return;
    const id = this.loadedPracticeId;
    const values = this.form.getRawValue();
    const request = { activities: values.activities.trim(), revision: this.revision() };
    this.beginWrite();
    this.auth.withCsrf(headers => this.http.put<DiaryEntry>(
      '/api/student/practices/' + id + '/entries/' + values.weekStart, request, { headers })).pipe(
      takeUntil(this.route.paramMap.pipe(filter(params => Number(params.get('id')) !== id))),
      takeUntilDestroyed(this.destroyRef), finalize(() => this.endWrite())
    ).subscribe({ next: entry => {
      this.applyEntry(entry); this.success.set('Unos je sačuvan.'); this.refreshEntries();
    }, error: (error: HttpErrorResponse) => this.writeFailure(error) });
  }

  deleteEntry(): void {
    if (!this.editing() || this.pending() || this.conflict() || !this.form.controls.confirmDelete.value) return;
    const id = this.loadedPracticeId;
    const week = this.form.controls.weekStart.value;
    this.beginWrite();
    this.auth.withCsrf(headers => this.http.delete<void>(
      '/api/student/practices/' + id + '/entries/' + week, { headers, params: { revision: this.revision() } })).pipe(
      takeUntil(this.route.paramMap.pipe(filter(params => Number(params.get('id')) !== id))),
      takeUntilDestroyed(this.destroyRef), finalize(() => this.endWrite())
    ).subscribe({ next: () => {
      this.form.reset({ weekStart: '', activities: '', confirmDelete: false });
      this.editing.set(false); this.revision.set(0);
      this.success.set('Unos je obrisan.'); this.refreshEntries();
    }, error: (error: HttpErrorResponse) => this.writeFailure(error) });
  }

  reloadCurrentEntry(): void {
    if (this.pending()) return;
    const id = this.loadedPracticeId;
    const week = this.form.controls.weekStart.value;
    if (!week) return;
    this.beginWrite();
    this.http.get<DiaryEntry>('/api/student/practices/' + id + '/entries/' + week).pipe(
      takeUntil(this.route.paramMap.pipe(filter(params => Number(params.get('id')) !== id))),
      takeUntilDestroyed(this.destroyRef), finalize(() => this.endWrite())
    ).subscribe({ next: entry => {
      this.applyEntry(entry); this.success.set('Učitan je posljednji sačuvani unos.'); this.refreshEntries();
    }, error: (error: HttpErrorResponse) => {
      if (error.status === 404) {
        this.revision.set(0); this.editing.set(false); this.conflict.set(false);
        this.success.set('Sačuvani unos je obrisan. Nacrt je zadržan i možete ga sačuvati kao novi unos.');
        this.refreshEntries();
      } else this.writeFailure(error);
    } });
  }

  private beginWrite(): void {
    this.pending.set(true); this.form.disable(); this.editorError.set(''); this.success.set('');
  }
  private endWrite(): void { this.form.enable(); this.pending.set(false); }
  private applyEntry(entry: DiaryEntry): void {
    this.form.reset({ weekStart: entry.weekStart, activities: entry.activities, confirmDelete: false });
    this.editing.set(true); this.revision.set(entry.revision); this.conflict.set(false);
  }
  private writeFailure(error: HttpErrorResponse): void {
    if (this.expired(error)) return;
    if (error.status === 409) {
      this.conflict.set(true);
      this.editorError.set('Unos je promijenjen u drugom prozoru. Nacrt je zadržan. Učitajte posljednji unos.');
    } else if (error.status === 400) this.editorError.set('Provjerite ponedjeljak, period prakse i aktivnosti pa pokušajte ponovo.');
    else if (error.status === 404) this.editorError.set('Praksa ili unos više nisu dostupni. Nacrt je zadržan.');
    else this.editorError.set('Unos nije sačuvan. Nacrt je zadržan; pokušajte ponovo.');
  }
  private expired(error: HttpErrorResponse): boolean {
    if (error.status !== 401) return false;
    this.auth.clear();
    void this.router.navigate(['/login'], { queryParams: { expired: '1' } });
    return true;
  }
  private validId(raw: string | null): number | null {
    return raw && /^\d+$/.test(raw) && Number.isSafeInteger(Number(raw)) && Number(raw) > 0 ? Number(raw) : null;
  }
  private validateWeek(control: AbstractControl): ValidationErrors | null {
    const value: string = control.value;
    if (!value) return null;
    const date = new Date(value + 'T00:00:00Z');
    if (!/^\d{4}-\d{2}-\d{2}$/.test(value) || Number.isNaN(date.getTime()) || date.toISOString().slice(0, 10) !== value || date.getUTCDay() !== 1)
      return { monday: true };
    const practice = this.detail()?.practice;
    const end = new Date(date.getTime() + 6 * 86400000).toISOString().slice(0, 10);
    return practice && (value > practice.endDate || end < practice.startDate) ? { period: true } : null;
  }
}
