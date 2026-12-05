import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from './auth.service';

@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [RouterLink],
  template: `
    <section class="workspace">
      <div class="workspace-heading">
        <h1>Početna</h1>
        <button class="secondary" type="button" (click)="logout()" [disabled]="pending()">{{ pending() ? 'Odjavljivanje…' : 'Odjava' }}</button>
      </div>
      @if (error()) { <p class="alert" role="alert">{{ error() }}</p> }
      <ul class="dashboard-actions">
        <li><a routerLink="/internships">Prakse</a></li>
        <li><a routerLink="/recommendations">Preporuke</a></li>
        <li><a routerLink="/applications">Moje prijave</a></li>
        <li><a routerLink="/practices">Moje prakse</a></li>
        <li><a routerLink="/cv">Uredi CV</a></li>
        <li><a routerLink="/cv/preview">Pregled CV-a</a></li>
      </ul>
      <section class="workspace-card">
        <h2>Nalog</h2>
        <dl><div><dt>Korisničko ime</dt><dd>{{ auth.user()?.username }}</dd></div><div><dt>Uloga</dt><dd>Student</dd></div></dl>
      </section>
    </section>
  `
})
export class DashboardComponent {
  readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  readonly error = signal('');
  readonly pending = signal(false);


  logout(): void {
    if (this.pending()) return;
    this.error.set('');
    this.pending.set(true);
    this.auth.logout().pipe(finalize(() => this.pending.set(false))).subscribe({
      next: () => void this.router.navigateByUrl('/login'),
      error: (error: HttpErrorResponse) => this.handleError(error)
    });
  }

  private handleError(error: HttpErrorResponse): void {
    if (error.status === 401) {
      this.auth.clear();
      void this.router.navigate(['/login'], { queryParams: { expired: '1' } });
    } else {
      this.error.set('Servis trenutno nije dostupan. Pokušajte ponovo.');
    }
  }
}
