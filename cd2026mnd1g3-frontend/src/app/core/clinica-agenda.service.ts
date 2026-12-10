import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable, Subject, tap } from 'rxjs';
import { ClinicaCita, ClinicaCitaRequest } from './clinica-agenda.models';

@Injectable({ providedIn: 'root' })
export class ClinicaAgendaService {
  private readonly http = inject(HttpClient);
  readonly changes = new Subject<void>();

  find(from: string, to: string): Observable<ClinicaCita[]> {
    const params = new HttpParams().set('from', from).set('to', to);
    return this.http.get<ClinicaCita[]>('/api/clinica/agenda', { params });
  }
  create(request: ClinicaCitaRequest): Observable<ClinicaCita> {
    return this.http.post<ClinicaCita>('/api/clinica/agenda', request)
      .pipe(tap(() => this.changes.next()));
  }
  update(id: number, request: ClinicaCitaRequest): Observable<ClinicaCita> {
    return this.http.put<ClinicaCita>(`/api/clinica/agenda/${id}`, request)
      .pipe(tap(() => this.changes.next()));
  }
  changeStatus(id: number, status: ClinicaCitaRequest['status']): Observable<ClinicaCita> {
    return this.http.patch<ClinicaCita>(`/api/clinica/agenda/${id}/descartar`, { status })
      .pipe(tap(() => this.changes.next()));
  }
  delete(id: number): Observable<void> {
    return this.http.delete<void>(`/api/clinica/agenda/${id}`)
      .pipe(tap(() => this.changes.next()));
  }
}
