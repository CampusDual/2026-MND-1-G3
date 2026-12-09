import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable, Subject, tap } from 'rxjs';
import {
  AvisoClinico,
  AvisoClinicoRequest,
  AvisoPage,
  ClinicDailyTaskCount,
  EstadoAvisoClinico,
  MotivoDescarteAviso
} from './aviso-clinico.models';

@Injectable({ providedIn: 'root' })
export class AvisoClinicoService {
  private readonly http = inject(HttpClient);
  readonly changes = new Subject<void>();

  crear(request: AvisoClinicoRequest): Observable<AvisoClinico> {
    return this.http.post<AvisoClinico>('/api/clinica/avisos', request)
      .pipe(tap(() => this.changes.next()));
  }

  find(page: number, size: number, status?: 'ACTIVE' | 'DISCARDED' | 'COMPLETED'): Observable<AvisoPage> {
    let params = new HttpParams()
      .set('page', page)
      .set('size', size)
      .set('sort', 'fechaObjetivo,asc');
    if (status) params = params.set('status', status);
    return this.http.get<AvisoPage>('/api/clinica/avisos', { params });
  }

  actualizar(id: number, request: AvisoClinicoRequest): Observable<AvisoClinico> {
    return this.http.put<AvisoClinico>(`/api/clinica/avisos/${id}`, request)
      .pipe(tap(() => this.changes.next()));
  }

  eliminar(id: number): Observable<void> {
    return this.http.delete<void>(`/api/clinica/avisos/${id}`)
      .pipe(tap(() => this.changes.next()));
  }

  descartar(
    id: number, motivoDescarte: MotivoDescarteAviso, motivoTexto?: string, confirmarFallecimiento = false
  ): Observable<AvisoClinico> {
    return this.http.patch<AvisoClinico>(`/api/clinica/avisos/${id}/descartar`, {
      estado: 'DESCARTADA', motivoDescarte, motivoTexto, confirmarFallecimiento
    }).pipe(tap(() => this.changes.next()));
  }

  countPendingToday(): Observable<ClinicDailyTaskCount> {
    return this.http.get<ClinicDailyTaskCount>('/api/clinica/avisos/summary');
  }

  marcarIntentado(id: number): Observable<AvisoClinico> {
    return this.http.post<AvisoClinico>(`/api/clinica/avisos/${id}/intentado`, {})
      .pipe(tap(() => this.changes.next()));
  }

  posponer(id: number, nuevaFecha: string): Observable<AvisoClinico> {
    const params = new HttpParams().set('nuevaFecha', nuevaFecha);
    return this.http.post<AvisoClinico>(`/api/clinica/avisos/${id}/posponer`, {}, { params })
      .pipe(tap(() => this.changes.next()));
  }

  cambiarEstado(
    id: number,
    estado: EstadoAvisoClinico,
    motivoDescarte?: MotivoDescarteAviso,
    motivoTexto?: string,
    confirmarFallecimiento?: boolean,
    nuevaFecha?: string
  ): Observable<AvisoClinico> {
    return this.http.post<AvisoClinico>(`/api/clinica/avisos/${id}/estado`,
      { estado, motivoDescarte, motivoTexto, confirmarFallecimiento, nuevaFecha })
      .pipe(tap(() => this.changes.next()));
  }
}
