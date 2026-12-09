import { HttpClient } from '@angular/common/http';
import { Component, OnDestroy, computed, inject, signal } from '@angular/core';
import { DatePipe, JsonPipe } from '@angular/common';
import { API_BASE } from '../api.config';
import { AuthService, skipBearer } from '../auth/auth.service';
import { decodeJwt } from '../auth/jwt.util';
import { ApiResult, ResultBoxComponent, capture } from './result-box.component';

@Component({
  selector: 'app-inspector',
  imports: [JsonPipe, DatePipe, ResultBoxComponent],
  template: `
    <h2>Token inspector</h2>
    <p>Decoded entirely in the browser with <code>atob()</code>. No key needed: a JWT is <b>signed, not encrypted</b>.</p>

    @if (token(); as t) {
      <div class="card">
        <div class="token">
          <span class="t-header">{{ parts()[0] }}</span>.<span class="t-payload">{{ parts()[1] }}</span>.<span class="t-sig">{{ parts()[2] }}</span>
        </div>
        <div class="cols">
          <div><h4>Header</h4><pre>{{ decoded()?.header | json }}</pre></div>
          <div><h4>Payload (claims)</h4><pre>{{ decoded()?.payload | json }}</pre></div>
        </div>
        <p>Storage mode: <b>{{ auth.storage.mode() }}</b></p>
        <p>Issued: {{ (decoded()?.payload?.iat ?? 0) * 1000 | date: 'mediumTime' }} &nbsp;
           Expires: {{ (decoded()?.payload?.exp ?? 0) * 1000 | date: 'mediumTime' }}</p>
        <p class="countdown" [class.expired]="secondsLeft() <= 0">
          @if (secondsLeft() > 0) { Expires in {{ secondsLeft() }} s } @else { EXPIRED {{ -secondsLeft() }} s ago - next API call gets 401, the interceptor will refresh }
        </p>
        <button (click)="verifyOnServer(t)">Verify on server (/api/public/decode)</button>
        <button (click)="refreshNow()">Refresh now</button>
      </div>
    } @else {
      <p>Not logged in.</p>
    }

    @if (auth.storage.lastDiscardedAccessToken(); as old) {
      <div class="card">
        <h3>Logged-out token (stateless revocation problem)</h3>
        <p>Logout only deleted the token in this browser and revoked the refresh token on the server.
          The access token below is still a valid signed JWT until its <code>exp</code>.</p>
        <textarea readonly rows="3">{{ old }}</textarea>
        <button (click)="reuse(old)">Call /api/me with this discarded token</button>
      </div>
    }

    <app-result-box [result]="result()" />
  `
})
export class InspectorComponent implements OnDestroy {
  readonly auth = inject(AuthService);
  private readonly http = inject(HttpClient);
  private readonly now = signal(Date.now());
  private readonly timer = setInterval(() => this.now.set(Date.now()), 1000);

  readonly result = signal<ApiResult | null>(null);
  readonly token = this.auth.storage.accessToken;
  readonly parts = computed(() => (this.token() ?? '..').split('.'));
  readonly decoded = computed(() => (this.token() ? decodeJwt(this.token()!) : null));
  readonly secondsLeft = computed(() => Math.round((this.decoded()?.payload.exp ?? 0) - this.now() / 1000));

  verifyOnServer(token: string): void {
    capture('GET /api/public/decode', this.http.get(`${API_BASE}/api/public/decode`, { params: { token } }), this.result);
  }

  refreshNow(): void {
    capture('POST /api/auth/refresh', this.auth.refresh(), this.result);
  }

  reuse(token: string): void {
    capture('GET /api/me (discarded token)', this.http.get(`${API_BASE}/api/me`,
      { headers: { Authorization: `Bearer ${token}` }, context: skipBearer() }), this.result);
  }

  ngOnDestroy(): void {
    clearInterval(this.timer);
  }
}
