import { Injectable, signal } from '@angular/core';

export interface ToastMessage {
  id: number;
  message: string;
  kind: 'success' | 'error';
}

@Injectable({ providedIn: 'root' })
export class ToastService {
  readonly current = signal<ToastMessage | null>(null);
  private timeout: ReturnType<typeof setTimeout> | null = null;
  private nextId = 0;

  success(message: string): void {
    this.show(message, 'success');
  }

  error(message: string): void {
    this.show(message, 'error');
  }

  dismiss(): void {
    if (this.timeout !== null) {
      clearTimeout(this.timeout);
      this.timeout = null;
    }
    this.current.set(null);
  }

  private show(message: string, kind: ToastMessage['kind']): void {
    this.dismiss();
    this.current.set({ id: ++this.nextId, message, kind });
    this.timeout = setTimeout(() => {
      this.timeout = null;
      this.current.set(null);
    }, 4500);
  }
}
