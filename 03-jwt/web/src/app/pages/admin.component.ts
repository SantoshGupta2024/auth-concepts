import { HttpClient } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { API_BASE } from '../api.config';
import { ApiResult, ResultBoxComponent, capture } from './result-box.component';

@Component({
  selector: 'app-admin',
  imports: [ResultBoxComponent],
  template: `
    <h2>Admin report <code>GET /api/admin/report</code></h2>
    <p>Requires <code>ROLE_ADMIN</code> in the token's <code>roles</code> claim. alice gets <b>403</b> (authenticated, not authorized); bob gets 200.</p>
    <button (click)="load()">Call again</button>
    <app-result-box [result]="result()" />
  `
})
export class AdminComponent implements OnInit {
  private readonly http = inject(HttpClient);
  readonly result = signal<ApiResult | null>(null);

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    capture('GET /api/admin/report', this.http.get(`${API_BASE}/api/admin/report`), this.result);
  }
}
