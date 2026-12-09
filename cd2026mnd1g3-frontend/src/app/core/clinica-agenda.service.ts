import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ClinicaCita, ClinicaCitaRequest } from './clinica-agenda.models';

@Injectable({ providedIn: 'root' })
export class ClinicaAgendaService {
  private readonly http = inject(HttpClient);
  find(from: string, to: string): Observable<ClinicaCita[]> {
    const params = new HttpParams().set('from', from).set('to', to);
    return this.http.get<ClinicaCita[]>('/api/clinica/agenda', { params });
  }
  create(request: ClinicaCitaRequest): Observable<ClinicaCita> {
    return this.http.post<ClinicaCita>('/api/clinica/agenda', request);
  }
  update(id: number, request: ClinicaCitaRequest): Observable<ClinicaCita> {
    return this.http.put<ClinicaCita>(`/api/clinica/agenda/${id}`, request);
  }
  changeStatus(id: number, status: ClinicaCitaRequest['status']): Observable<ClinicaCita> {
    return this.http.patch<ClinicaCita>(`/api/clinica/agenda/${id}/descartar`, { status });
  }
  delete(id: number): Observable<void> {
    return this.http.delete<void>(`/api/clinica/agenda/${id}`);
  }
}
