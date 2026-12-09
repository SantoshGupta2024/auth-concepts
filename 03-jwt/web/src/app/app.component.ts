import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './auth/auth.service';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  template: `
    <header>
      <strong>03 - JWT demo</strong>
      <nav>
        @if (auth.storage.isLoggedIn()) {
          <a routerLink="/profile" routerLinkActive="active">Profile</a>
          <a routerLink="/admin" routerLinkActive="active">Admin report</a>
          <a routerLink="/transfer" routerLinkActive="active">Transfer</a>
        } @else {
          <a routerLink="/login" routerLinkActive="active">Login</a>
        }
        <a routerLink="/inspector" routerLinkActive="active">Token inspector</a>
        <a routerLink="/cookie-mode" routerLinkActive="active">Cookie mode (CSRF)</a>
      </nav>
      <span class="who">
        @if (auth.claims(); as c) {
          {{ c.sub }} {{ c.roles?.join(', ') }} ({{ auth.storage.mode() }})
          <button (click)="auth.logout()">Logout</button>
        }
      </span>
    </header>
    <main><router-outlet /></main>
  `
})
export class AppComponent {
  readonly auth = inject(AuthService);
}
