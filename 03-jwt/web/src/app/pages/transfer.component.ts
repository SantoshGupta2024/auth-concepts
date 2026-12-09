import { HttpClient } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { API_BASE } from '../api.config';
import { ApiResult, ResultBoxComponent, capture } from './result-box.component';

@Component({
  selector: 'app-transfer',
  imports: [FormsModule, ResultBoxComponent],
  template: `
    <h2>Transfer <code>POST /api/transfer</code></h2>
    <p>A state-changing call. No CSRF token is needed here: the JWT travels in the <code>Authorization</code> header,
      which only this app's JavaScript can add. A malicious site cannot make the browser attach it.</p>
    <form (ngSubmit)="send()" class="card">
      <label>To <input name="to" [(ngModel)]="to"></label>
      <label>Amount <input name="amount" type="number" [(ngModel)]="amount"></label>
      <button type="submit">Transfer</button>
    </form>
    <app-result-box [result]="result()" />
  `
})
export class TransferComponent {
  private readonly http = inject(HttpClient);
  readonly result = signal<ApiResult | null>(null);
  to = 'bob';
  amount = 25;

  send(): void {
    capture('POST /api/transfer', this.http.post(`${API_BASE}/api/transfer`, { to: this.to, amount: this.amount }),
      this.result);
  }
}
