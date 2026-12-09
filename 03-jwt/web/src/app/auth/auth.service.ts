import { HttpClient, HttpContext, HttpContextToken } from '@angular/common/http';
import { Injectable, computed, inject } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, finalize, map, shareReplay, tap } from 'rxjs';
import { API_BASE } from '../api.config';
import { decodeJwt } from './jwt.util';
import { StorageMode, TokenStorageService } from './token-storage.service';

export const SKIP_BEARER = new HttpContextToken<boolean>(() => false);

export interface TokenResponse {
  tokenType: string;
  accessToken: string;
  expiresIn: number;
  refreshToken: string;
}

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  readonly storage = inject(TokenStorageService);

  readonly claims = computed(() => {
    const token = this.storage.accessToken();
    return token ? decodeJwt(token)?.payload ?? null : null;
  });

  private refreshInFlight$: Observable<string> | null = null;

  login(username: string, password: string, mode: StorageMode): Observable<TokenResponse> {
    return this.http
      .post<TokenResponse>(`${API_BASE}/api/auth/login`, { username, password }, { context: skipBearer() })
      .pipe(tap(res => this.storage.save(res.accessToken, res.refreshToken, mode)));
  }

  refresh(): Observable<string> {
    if (!this.refreshInFlight$) {
      this.refreshInFlight$ = this.http
        .post<TokenResponse>(`${API_BASE}/api/auth/refresh`,
          { refreshToken: this.storage.refreshToken() }, { context: skipBearer() })
        .pipe(
          tap(res => this.storage.save(res.accessToken, res.refreshToken)),
          map(res => res.accessToken),
          finalize(() => (this.refreshInFlight$ = null)),
          shareReplay(1)
        );
    }
    return this.refreshInFlight$;
  }

  logout(): void {
    const refreshToken = this.storage.refreshToken();
    this.storage.clear();
    if (refreshToken) {
      this.http.post(`${API_BASE}/api/auth/logout`, { refreshToken }, { context: skipBearer() }).subscribe({
        error: () => undefined
      });
    }
    this.router.navigate(['/login']);
  }

  sessionExpired(): void {
    this.storage.clear();
    this.router.navigate(['/login'], { queryParams: { expired: true } });
  }
}

export function skipBearer(): HttpContext {
  return new HttpContext().set(SKIP_BEARER, true);
}
