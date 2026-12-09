import { Injectable, computed, signal } from '@angular/core';

export type StorageMode = 'memory' | 'localStorage';

const KEY_MODE = 'jwt-demo.mode';
const KEY_ACCESS = 'jwt-demo.accessToken';
const KEY_REFRESH = 'jwt-demo.refreshToken';

@Injectable({ providedIn: 'root' })
export class TokenStorageService {
  readonly mode = signal<StorageMode>((localStorage.getItem(KEY_MODE) as StorageMode) || 'memory');
  readonly accessToken = signal<string | null>(null);
  readonly refreshToken = signal<string | null>(null);
  readonly lastDiscardedAccessToken = signal<string | null>(null);
  readonly isLoggedIn = computed(() => this.accessToken() !== null);

  constructor() {
    if (this.mode() === 'localStorage') {
      this.accessToken.set(localStorage.getItem(KEY_ACCESS));
      this.refreshToken.set(localStorage.getItem(KEY_REFRESH));
    }
  }

  save(accessToken: string, refreshToken: string | null, mode: StorageMode = this.mode()): void {
    this.mode.set(mode);
    localStorage.setItem(KEY_MODE, mode);
    this.accessToken.set(accessToken);
    this.refreshToken.set(refreshToken);
    if (mode === 'localStorage') {
      localStorage.setItem(KEY_ACCESS, accessToken);
      if (refreshToken) {
        localStorage.setItem(KEY_REFRESH, refreshToken);
      }
    } else {
      localStorage.removeItem(KEY_ACCESS);
      localStorage.removeItem(KEY_REFRESH);
    }
  }

  clear(): void {
    if (this.accessToken()) {
      this.lastDiscardedAccessToken.set(this.accessToken());
    }
    this.accessToken.set(null);
    this.refreshToken.set(null);
    localStorage.removeItem(KEY_ACCESS);
    localStorage.removeItem(KEY_REFRESH);
  }
}
