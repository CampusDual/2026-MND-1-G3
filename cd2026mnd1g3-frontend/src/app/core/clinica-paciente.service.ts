import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AltaPacienteRequest,
  AltaPacienteResponse,
  EspecieMascota,
  PacienteClinica,
  PacientePage,
  PropietarioClinica,
  AlertaClinica,
  ClinicPatientCounts,
  PropietarioDirectory,
  ConsultaSoap,
  CreateConsultaSoapRequest,
  Veterinarian
} from './clinica-paciente.models';
import { UpdatePatientRequest } from './clinica-paciente.models';

@Injectable({ providedIn: 'root' })
export class ClinicaPacienteService {
  private readonly http = inject(HttpClient);

  buscarPropietarios(termino: string): Observable<PropietarioClinica[]> {
    const params = new HttpParams().set('termino', termino);
    return this.http.get<PropietarioClinica[]>('/api/clinica/pacientes/propietarios/buscar', { params });
  }

  buscarDuplicado(telefono: string, dniNif: string): Observable<PropietarioClinica | null> {
    let params = new HttpParams();
    if (telefono) params = params.set('telefono', telefono);
    if (dniNif) params = params.set('dniNif', dniNif);
    return this.http.get<PropietarioClinica | null>('/api/clinica/pacientes/propietarios/duplicado', { params });
  }

  mascotasPropietario(propietarioId: number): Observable<PacienteClinica[]> {
    return this.http.get<PacienteClinica[]>(`/api/clinica/pacientes/propietarios/${propietarioId}/mascotas`);
  }

  razas(especie: EspecieMascota): Observable<string[]> {
    const params = new HttpParams().set('especie', especie);
    return this.http.get<string[]>('/api/clinica/pacientes/razas', { params });
  }

  alta(request: AltaPacienteRequest): Observable<AltaPacienteResponse> {
    return this.http.post<AltaPacienteResponse>('/api/clinica/pacientes/alta', request);
  }

  findPacientes(
    search = '',
    page = 0,
    size = 20,
    filter = '',
    species: EspecieMascota | '' = '',
    withoutMicrochip = false,
    breed = ''
  ): Observable<PacientePage> {
    let params = new HttpParams()
      .set('page', page)
      .set('size', size)
      .set('sort', 'nombre,asc');
    if (search.trim()) params = params.set('search', search.trim());
    if (filter) params = params.set('filter', filter);
    if (species) params = params.set('especie', species);
    if (withoutMicrochip) params = params.set('sinMicrochip', true);
    if (breed) params = params.set('raza', breed);
    return this.http.get<PacientePage>('/api/clinica/pacientes', { params });
  }

  findPropietarios(page = 0, size = 20, search = ''): Observable<{
    content: PropietarioDirectory[];
    page: number;
    size: number;
    totalElements: number;
    totalPages: number;
  }> {
    let params = new HttpParams().set('page', page).set('size', size).set('sort', 'nombre,asc');
    if (search.trim()) params = params.set('search', search.trim());
    return this.http.get<{
      content: PropietarioDirectory[];
      page: number;
      size: number;
      totalElements: number;
      totalPages: number;
    }>('/api/clinica/pacientes/owners', { params });
  }

  patientCounts(): Observable<ClinicPatientCounts> {
    return this.http.get<ClinicPatientCounts>('/api/clinica/pacientes/summary');
  }

  alertLabels(): Observable<string[]> {
    return this.http.get<string[]>('/api/clinica/pacientes/alerts/labels');
  }

  addAlert(patientId: number, alertKey: string, label: string): Observable<AlertaClinica> {
    return this.http.post<AlertaClinica>(`/api/clinica/pacientes/${patientId}/alerts`, {
      alertKey,
      label
    });
  }

  removeAlert(patientId: number, alertId: number): Observable<void> {
    return this.http.delete<void>(`/api/clinica/pacientes/${patientId}/alerts/${alertId}`);
  }

  deletePatient(patientId: number): Observable<void> {
    return this.http.delete<void>(`/api/clinica/pacientes/${patientId}`);
  }

  reactivate(patientId: number): Observable<PacienteClinica> {
    return this.http.post<PacienteClinica>(`/api/clinica/pacientes/${patientId}/reactivate`, {});
  }

  markDeceased(patientId: number): Observable<PacienteClinica> {
    return this.http.post<PacienteClinica>(
      `/api/clinica/pacientes/${patientId}/deceased`,
      { confirmed: true }
    );
  }

  updatePatient(patientId: number, request: UpdatePatientRequest): Observable<PacienteClinica> {
    return this.http.patch<PacienteClinica>(`/api/clinica/pacientes/${patientId}`, request);
  }

  findPaciente(id: number): Observable<PacienteClinica> {
    return this.http.get<PacienteClinica>(`/api/clinica/pacientes/${id}`);
  }

  findSoapConsultations(patientId: number): Observable<ConsultaSoap[]> {
    return this.http.get<ConsultaSoap[]>(
      `/api/clinica/pacientes/${patientId}/consultas`
    );
  }

  createSoapConsultation(
    patientId: number,
    request: CreateConsultaSoapRequest
  ): Observable<ConsultaSoap> {
    return this.http.post<ConsultaSoap>(
      `/api/clinica/pacientes/${patientId}/consultas`,
      request
    );
  }

  deleteSoapConsultation(patientId: number, consultationId: number): Observable<void> {
    return this.http.delete<void>(
      `/api/clinica/pacientes/${patientId}/consultas/${consultationId}`
    );
  }

  findVeterinarians(): Observable<Veterinarian[]> {
    return this.http.get<Veterinarian[]>('/api/clinica/veterinarios');
  }

}
