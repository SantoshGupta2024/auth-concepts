import { HttpClient } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { API_BASE, ATTACKER_URL } from '../api.config';
import { skipBearer } from '../auth/auth.service';
import { ApiResult, ResultBoxComponent, capture } from './result-box.component';

interface CsrfState {
  csrfProtectionForCookieMode: boolean;
}

@Component({
  selector: 'app-cookie-mode',
  imports: [FormsModule, ResultBoxComponent],
  template: `
    <h2>Cookie mode: JWT in an HttpOnly cookie</h2>
    <p>Same JWT, different transport. These calls use <code>withCredentials: true</code> and <b>no</b>
      Authorization header, so the server authenticates from the <code>ACCESS_TOKEN</code> cookie.
      JavaScript cannot read that cookie (HttpOnly = XSS cannot steal it) but the browser now sends it on
      every request to localhost:8083, including ones triggered by other sites. CSRF is back.</p>

    <div class="card">
      <p>Server CSRF protection for cookie-authenticated requests:
        <b [class.on]="csrfOn()" [class.off]="!csrfOn()">{{ csrfOn() ? 'ENABLED' : 'DISABLED' }}</b>
        <button (click)="toggleCsrf()">{{ csrfOn() ? 'Disable' : 'Enable' }}</button>
      </p>
      <label>User
        <select [(ngModel)]="username" name="username">
          <option value="alice">alice</option>
          <option value="bob">bob</option>
        </select>
      </label>
      <button (click)="login()">1. Login (cookie)</button>
      <button (click)="me()">2. GET /api/me via cookie</button>
      <button (click)="fetchCsrf()">3. GET /api/auth/csrf (token: {{ csrfToken() ?? 'none' }})</button>
      <button (click)="transfer(false)">4a. Transfer WITHOUT X-XSRF-TOKEN</button>
      <button (click)="transfer(true)">4b. Transfer WITH X-XSRF-TOKEN</button>
      <button (click)="logout()">Logout (clear cookie)</button>
    </div>

    <div class="card">
      <h3>Attack it</h3>
      <p>After step 1, open the attacker site in a new tab and click its button:
        <a [href]="attackerUrl" target="_blank" rel="noopener">{{ attackerUrl }}</a>
        (run <code>java attacker/AttackerServer.java</code> first). See README scenario T11 and the SameSite note.</p>
    </div>

    <app-result-box [result]="result()" />
  `
})
export class CookieModeComponent implements OnInit {
  private readonly http = inject(HttpClient);
  readonly attackerUrl = ATTACKER_URL;
  readonly result = signal<ApiResult | null>(null);
  readonly csrfOn = signal(false);
  readonly csrfToken = signal<string | null>(null);
  username = 'alice';

  private readonly opts = { withCredentials: true, context: skipBearer() };

  ngOnInit(): void {
    this.http.get<CsrfState>(`${API_BASE}/api/public/demo/csrf`, this.opts)
      .subscribe(s => this.csrfOn.set(s.csrfProtectionForCookieMode));
  }

  toggleCsrf(): void {
    this.http.post<CsrfState>(`${API_BASE}/api/public/demo/csrf`, null,
      { ...this.opts, params: { enabled: String(!this.csrfOn()) } })
      .subscribe(s => this.csrfOn.set(s.csrfProtectionForCookieMode));
  }

  login(): void {
    capture('POST /api/auth/login-cookie', this.http.post(`${API_BASE}/api/auth/login-cookie`,
      { username: this.username, password: 'password' }, this.opts), this.result);
  }

  me(): void {
    capture('GET /api/me (cookie)', this.http.get(`${API_BASE}/api/me`, this.opts), this.result);
  }

  fetchCsrf(): void {
    this.http.get<{ token: string }>(`${API_BASE}/api/auth/csrf`, this.opts).subscribe(res => {
      this.csrfToken.set(res.token);
      this.result.set({ label: 'GET /api/auth/csrf', status: 200, ok: true, body: res });
    });
  }

  transfer(withToken: boolean): void {
    const headers: Record<string, string> = withToken && this.csrfToken() ? { 'X-XSRF-TOKEN': this.csrfToken()! } : {};
    capture(`POST /api/transfer (cookie, ${withToken ? 'with' : 'without'} CSRF header)`,
      this.http.post(`${API_BASE}/api/transfer`, { to: 'bob', amount: 5 }, { ...this.opts, headers }), this.result);
  }

  logout(): void {
    capture('POST /api/auth/logout-cookie', this.http.post(`${API_BASE}/api/auth/logout-cookie`, null, this.opts),
      this.result);
  }
}
