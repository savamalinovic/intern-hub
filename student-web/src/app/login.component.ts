import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from './auth.service';

function passwordBytes(control: AbstractControl<string>): ValidationErrors | null {
  return new TextEncoder().encode(control.value).length > 72 ? { passwordBytes: true } : null;
}

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [ReactiveFormsModule],
  template: `
    <section class="login-layout">
      <div class="panel">
        <h2>Prijava</h2>
        @if (message()) { <p class="alert" role="alert">{{ message() }}</p> }
        <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
          <label for="username">Korisničko ime</label>
          <input id="username" formControlName="username" autocomplete="username" maxlength="100" [attr.aria-invalid]="invalid('username')">
          @if (invalid('username')) { <p class="field-error">Unesite korisničko ime, najviše 100 znakova.</p> }
          <label for="password">Lozinka</label>
          <input id="password" type="password" formControlName="password" autocomplete="current-password" maxlength="128" [attr.aria-invalid]="invalid('password')">
          @if (invalid('password')) { <p class="field-error">Unesite lozinku, najviše 128 znakova i 72 UTF-8 bajta.</p> }
          <button type="submit" [disabled]="pending()">{{ pending() ? 'Prijavljivanje…' : 'Prijava' }}</button>
        </form>
      </div>
    </section>
  `
})
export class LoginComponent {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  readonly pending = signal(false);
  readonly message = signal(this.route.snapshot.queryParamMap.has('expired')
    ? 'Sesija je istekla. Prijavite se ponovo.'
    : this.route.snapshot.queryParamMap.has('unavailable') ? 'Servis trenutno nije dostupan. Pokušajte ponovo.' : '');
  readonly form = this.fb.group({
    username: ['', [Validators.required, Validators.maxLength(100)]],
    password: ['', [Validators.required, Validators.maxLength(128), passwordBytes]]
  });

  invalid(field: 'username' | 'password'): boolean {
    const control = this.form.controls[field];
    return control.invalid && (control.touched || control.dirty);
  }

  submit(): void {
    if (this.pending()) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.message.set('');
    this.pending.set(true);
    const { username, password } = this.form.getRawValue();
    this.auth.login(username, password).pipe(finalize(() => this.pending.set(false))).subscribe({
      next: () => {
        this.form.controls.password.reset();
        void this.router.navigateByUrl('/dashboard');
      },
      error: (error: HttpErrorResponse) => {
        this.auth.clear();
        this.message.set(error.status === 401
          ? 'Prijava nije uspjela. Provjerite korisničko ime i lozinku.'
          : error.status === 400 ? 'Provjerite podatke za prijavu i pokušajte ponovo.'
            : 'Servis trenutno nije dostupan. Pokušajte ponovo.');
      }
    });
  }
}
