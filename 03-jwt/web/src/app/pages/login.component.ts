import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { AuthService } from '../auth/auth.service';
import { StorageMode } from '../auth/token-storage.service';

@Component({
  selector: 'app-login',
  imports: [FormsModule],
  template: `
    <h2>Login (JWT in Authorization header)</h2>
    @if (expired) {
      <p class="warn">Your session ended: the access token expired and the refresh token was rejected.</p>
    }
    <form (ngSubmit)="submit()" class="card">
      <label>Username <input name="username" [(ngModel)]="username" autocomplete="username"></label>
      <label>Password <input name="password" type="password" [(ngModel)]="password" autocomplete="current-password"></label>
      <div class="quick">
        Quick fill:
        <button type="button" (click)="fill('alice')">alice (ROLE_USER)</button>
        <button type="button" (click)="fill('bob')">bob (ROLE_ADMIN)</button>
      </div>
      <fieldset>
        <legend>Where should the browser keep the tokens?</legend>
        <label><input type="radio" name="mode" value="memory" [(ngModel)]="mode"> Memory (JS variable) - lost on page reload, harder to steal</label>
        <label><input type="radio" name="mode" value="localStorage" [(ngModel)]="mode"> localStorage - survives reload, readable by any script (XSS)</label>
      </fieldset>
      <button type="submit">Login</button>
    </form>
    @if (error()) {
      <p class="error">{{ error() }}</p>
    }
  `
})
export class LoginComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  readonly expired = inject(ActivatedRoute).snapshot.queryParamMap.has('expired');

  username = 'alice';
  password = 'password';
  mode: StorageMode = this.auth.storage.mode();
  readonly error = signal<string | null>(null);

  fill(user: string): void {
    this.username = user;
    this.password = 'password';
  }

  submit(): void {
    this.error.set(null);
    this.auth.login(this.username, this.password, this.mode).subscribe({
      next: () => this.router.navigate(['/profile']),
      error: (err: HttpErrorResponse) =>
        this.error.set(err.status === 0 ? 'API not reachable on http://localhost:8083' : JSON.stringify(err.error))
    });
  }
}
