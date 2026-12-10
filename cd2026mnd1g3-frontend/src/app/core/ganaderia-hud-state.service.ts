import { Injectable, signal } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class GanaderiaHudStateService {
  readonly activeFarmId = signal<number | null>(null);
  readonly selectedIds = signal<number[]>([]);
  readonly totalHeads = signal(0);
  readonly activeAlerts = signal(0);
  readonly pendingActions = signal(0);
  readonly visibleFarms = signal(0);
}
