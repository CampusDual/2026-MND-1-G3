import { HttpClient } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { Observable, of, tap } from 'rxjs';
import {
  Medication, MedicationCreateResponse, MedicationUsageResponse, StockMovement
} from './medication.models';
import { httpErrorMessage } from './http-error-message';

@Injectable({ providedIn: 'root' })
export class MedicationService {
  private readonly http = inject(HttpClient);
  readonly medications = signal<Medication[]>([]);
  readonly loading = signal(false);
  readonly error = signal('');
  private loaded = false;

  load(force = false): Observable<Medication[]> {
    if (this.loaded && !force) return of(this.medications());
    this.loading.set(true);
    this.error.set('');
    return this.refresh();
  }

  create(name: string): Observable<MedicationCreateResponse> {
    return this.http.post<MedicationCreateResponse>(
      '/api/clinica/medications', { name }).pipe(tap(response => {
      this.upsert(response.medication);
    }));
  }

  update(id: number, patch: {
    name?: string; unit?: string; stock?: number | null;
    minStock?: number | null; price?: number | null;
  }): Observable<Medication> {
    return this.http.patch<Medication>(`/api/clinica/medications/${id}`, patch)
      .pipe(tap(medication => this.upsert(medication)));
  }

  receive(id: number, qty: number): Observable<Medication> {
    return this.http.post<Medication>(
      `/api/clinica/medications/${id}/receipts`, { qty })
      .pipe(tap(medication => this.upsert(medication)));
  }

  use(patientId: number | null, items: Array<{ medicationId: number; qty: number }>)
    : Observable<MedicationUsageResponse> {
    return this.http.post<MedicationUsageResponse>(
      '/api/clinica/medications/usage', { patientId, items })
      .pipe(tap(() => this.applyUsage(items)));
  }

  movements(id: number): Observable<StockMovement[]> {
    return this.http.get<StockMovement[]>(
      `/api/clinica/medications/${id}/movements?limit=8`);
  }

  undoMovement(movement: StockMovement): Observable<void> {
    return this.http.delete<void>(`/api/clinica/stock-movements/${movement.id}`)
      .pipe(tap(() => this.applyStockDelta(movement.medicationId, -movement.delta)));
  }

  merge(sourceId: number, intoId: number): Observable<Medication> {
    return this.http.post<Medication>(
      `/api/clinica/medications/${sourceId}/merge`, { intoId })
      .pipe(tap(medication => {
        this.upsert(medication);
        this.medications.update(items => items.filter(item => item.id !== sourceId));
      }));
  }

  private refresh(): Observable<Medication[]> {
    this.loading.set(true);
    this.error.set('');
    return this.http.get<Medication[]>('/api/clinica/medications').pipe(
      tap({
        next: items => {
          this.medications.set(items);
          this.loaded = true;
          this.loading.set(false);
        },
        error: error => {
          this.error.set(httpErrorMessage(error, 'No se pudo cargar el inventario.'));
          this.loading.set(false);
        }
      })
    );
  }

  private upsert(medication: Medication): void {
    this.medications.update(current => {
      const next = current.filter(item => item.id !== medication.id);
      next.push(medication);
      return next.sort((a, b) => a.name.localeCompare(b.name, 'es'));
    });
  }

  private applyUsage(items: Array<{ medicationId: number; qty: number }>): void {
    const quantities = new Map<number, number>();
    for (const item of items) {
      quantities.set(item.medicationId, (quantities.get(item.medicationId) ?? 0) + item.qty);
    }
    for (const [medicationId, qty] of quantities) {
      this.applyStockDelta(medicationId, -qty);
    }
  }

  private applyStockDelta(medicationId: number, delta: number): void {
    this.medications.update(items => items.map(item => {
      if (item.id !== medicationId || item.stock === null) return item;
      const stock = Math.round((item.stock + delta + Number.EPSILON) * 100) / 100;
      const state = stock <= 0 ? 'out'
        : item.minStock !== null && stock <= item.minStock ? 'low' : 'ok';
      return { ...item, stock, state };
    }));
  }
}
