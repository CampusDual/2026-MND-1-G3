import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { PropietarioClinica } from './clinica-paciente.models';

export interface Prescription {
  id: number;
  medication: string;
  instructions: string;
  vetName: string;
  issuedOn: string;
  annulled: boolean;
}

export type PrescriptionRequest = Pick<Prescription, 'medication' | 'instructions' | 'vetName'>;
export type OwnerRequest = Pick<PropietarioClinica, 'nombre' | 'apellidos' | 'telefono' | 'dniNif' | 'email'>;

/** Datos del tutor y recetas del paciente. */
@Injectable({ providedIn: 'root' })
export class ClinicaRecordsService {
  private readonly http = inject(HttpClient);

  updateOwner(ownerId: number, request: OwnerRequest): Observable<PropietarioClinica> {
    return this.http.put<PropietarioClinica>(`/api/clinica/pacientes/propietarios/${ownerId}`, request);
  }

  prescriptions(patientId: number): Observable<Prescription[]> {
    return this.http.get<Prescription[]>(`/api/clinica/pacientes/${patientId}/recetas`);
  }

  annul(patientId: number, prescriptionId: number): Observable<Prescription> {
    return this.http.patch<Prescription>(`/api/clinica/pacientes/${patientId}/recetas/${prescriptionId}/anular`, {});
  }

  prescribe(patientId: number, request: PrescriptionRequest): Observable<Prescription> {
    return this.http.post<Prescription>(`/api/clinica/pacientes/${patientId}/recetas`, request);
  }
}
