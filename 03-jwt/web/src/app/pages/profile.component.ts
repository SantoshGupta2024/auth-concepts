import { HttpClient } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { API_BASE } from '../api.config';
import { ApiResult, ResultBoxComponent, capture } from './result-box.component';

@Component({
  selector: 'app-profile',
  imports: [ResultBoxComponent],
  template: `
    <h2>Profile <code>GET /api/me</code></h2>
    <p>The interceptor adds <code>Authorization: Bearer &lt;accessToken&gt;</code>. Watch it in DevTools &rarr; Network &rarr; Headers.</p>
    <button (click)="load()">Call /api/me again</button>
    <app-result-box [result]="result()" />
  `
})
export class ProfileComponent implements OnInit {
  private readonly http = inject(HttpClient);
  readonly result = signal<ApiResult | null>(null);

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    capture('GET /api/me', this.http.get(`${API_BASE}/api/me`), this.result);
  }
}
