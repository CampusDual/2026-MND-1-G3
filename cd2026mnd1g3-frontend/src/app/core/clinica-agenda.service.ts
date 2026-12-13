import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { AvisoClinicoService } from './aviso-clinico.service';
import { ClinicaCita, ClinicaCitaRequest } from './clinica-agenda.models';

@Injectable({ providedIn: 'root' })
export class ClinicaAgendaService {
  private readonly http = inject(HttpClient);
  private readonly notices = inject(AvisoClinicoService);
  /** La cita puede venir de un aviso y moverlo (con cita, hecho, pendiente): los contadores se refrescan. */
  private readonly syncNotices = <T>() => tap<T>(() => this.notices.changes.next());
  find(from: string, to: string): Observable<ClinicaCita[]> {
    const params = new HttpParams().set('from', from).set('to', to);
    return this.http.get<ClinicaCita[]>('/api/clinica/agenda', { params });
  }
  /** Todas las citas de una mascota, de la más reciente a la más antigua. */
  findByPatient(patientId: number): Observable<ClinicaCita[]> {
    return this.http.get<ClinicaCita[]>(`/api/clinica/agenda/paciente/${patientId}`);
  }
  create(request: ClinicaCitaRequest): Observable<ClinicaCita> {
    return this.http.post<ClinicaCita>('/api/clinica/agenda', request).pipe(this.syncNotices());
  }
  update(id: number, request: ClinicaCitaRequest): Observable<ClinicaCita> {
    return this.http.put<ClinicaCita>(`/api/clinica/agenda/${id}`, request).pipe(this.syncNotices());
  }
  changeStatus(id: number, status: ClinicaCitaRequest['status']): Observable<ClinicaCita> {
    return this.http.patch<ClinicaCita>(`/api/clinica/agenda/${id}/descartar`, { status }).pipe(this.syncNotices());
  }
  delete(id: number): Observable<void> {
    return this.http.delete<void>(`/api/clinica/agenda/${id}`).pipe(this.syncNotices());
  }
}
