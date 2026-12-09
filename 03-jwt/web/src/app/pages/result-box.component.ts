import { HttpErrorResponse } from '@angular/common/http';
import { Component, WritableSignal, input } from '@angular/core';
import { JsonPipe } from '@angular/common';
import { Observable } from 'rxjs';

export interface ApiResult {
  label: string;
  status: number;
  ok: boolean;
  body: unknown;
}

export function capture(label: string, call$: Observable<unknown>, target: WritableSignal<ApiResult | null>): void {
  call$.subscribe({
    next: body => target.set({ label, status: 200, ok: true, body }),
    error: (err: HttpErrorResponse) =>
      target.set({ label, status: err.status, ok: false, body: err.error ?? err.message })
  });
}

@Component({
  selector: 'app-result-box',
  imports: [JsonPipe],
  template: `
    @if (result(); as r) {
      <div class="result" [class.ok]="r.ok" [class.fail]="!r.ok">
        <div class="result-head">{{ r.label }} &rarr; HTTP {{ r.status === 0 ? 'network/CORS error' : r.status }}</div>
        <pre>{{ r.body | json }}</pre>
      </div>
    }
  `
})
export class ResultBoxComponent {
  readonly result = input<ApiResult | null>(null);
}
