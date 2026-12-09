import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ClinicaVacuna, ClinicaVacunaRequest, ClinicAlertStatus } from './clinica-vacuna.models';

@Injectable({ providedIn: 'root' })
export class ClinicaVacunaService {
  private readonly http = inject(HttpClient);

  find(patientId: number, status?: ClinicAlertStatus): Observable<ClinicaVacuna[]> {
    let params = new HttpParams();
    if (status) params = params.set('status', status);
    return this.http.get<ClinicaVacuna[]>(
      `/api/clinica/pacientes/${patientId}/vacunas`, { params });
  }

  create(patientId: number, request: ClinicaVacunaRequest): Observable<ClinicaVacuna> {
    return this.http.post<ClinicaVacuna>(
      `/api/clinica/pacientes/${patientId}/vacunas`, request);
  }

  update(patientId: number, vaccineId: number, request: ClinicaVacunaRequest): Observable<ClinicaVacuna> {
    return this.http.put<ClinicaVacuna>(
      `/api/clinica/pacientes/${patientId}/vacunas/${vaccineId}`, request);
  }

  changeStatus(
    patientId: number, vaccineId: number, alertStatus: ClinicAlertStatus,
    discardReason?: string
  ): Observable<ClinicaVacuna> {
    return this.http.patch<ClinicaVacuna>(
      `/api/clinica/pacientes/${patientId}/vacunas/${vaccineId}/descartar`,
      { alertStatus, discardReason });
  }

  delete(patientId: number, vaccineId: number): Observable<void> {
    return this.http.delete<void>(
      `/api/clinica/pacientes/${patientId}/vacunas/${vaccineId}`);
  }
}
