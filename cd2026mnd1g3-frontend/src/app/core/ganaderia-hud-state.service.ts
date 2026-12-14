import { Injectable, signal } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class GanaderiaHudStateService {
  readonly activeFarmId = signal<number | null>(null);
  /** Nombre de la explotación abierta, para las migas de la barra superior. */
  readonly activeFarmName = signal('');
  /** Nombre de la sección abierta cuando no es una explotación (p. ej. «Inventario»). */
  readonly sectionLabel = signal('');
  readonly selectedIds = signal<number[]>([]);
}
