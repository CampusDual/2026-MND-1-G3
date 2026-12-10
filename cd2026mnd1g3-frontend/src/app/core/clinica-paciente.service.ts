import { HttpClient, HttpEvent, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AltaPacienteRequest,
  AltaConsultaClinicaRequest,
  AltaPacienteResponse,
  EspecieMascota,
  PacienteClinica,
  PacientePage,
  ConsultaClinica,
  PropietarioClinica,
  AlertaClinica,
  ClinicPatientCounts,
  PropietarioDirectory,
  ConsultaSoap,
  CreateConsultaSoapRequest,
  Veterinarian,
  HistorialAdjunto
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
    if (search.trim()) params = params.set('nombre', search.trim());
    if (filter) params = params.set('filter', filter);
    if (species) params = params.set('especie', species);
    if (withoutMicrochip) params = params.set('sinMicrochip', true);
    if (breed) params = params.set('raza', breed);
    return this.http.get<PacientePage>('/api/clinica/pacientes', { params });
  }

  findPropietarios(page = 0, size = 20): Observable<{
    content: PropietarioDirectory[];
    page: number;
    size: number;
    totalElements: number;
    totalPages: number;
  }> {
    const params = new HttpParams().set('page', page).set('size', size).set('sort', 'nombre,asc');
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

  findConsultas(patientId?: number): Observable<ConsultaClinica[]> {
    let params = new HttpParams();
    if (patientId !== undefined) params = params.set('patientId', patientId);
    return this.http.get<ConsultaClinica[]>('/api/clinica/consultas', { params });
  }

  crearConsulta(request: AltaConsultaClinicaRequest): Observable<ConsultaClinica> {
    return this.http.post<ConsultaClinica>(
      '/api/clinica/consultas',
      request);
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

  findHistoryAttachments(patientId: number): Observable<HistorialAdjunto[]> {
    return this.http.get<HistorialAdjunto[]>(
      `/api/clinica/pacientes/${patientId}/adjuntos`
    );
  }

  uploadHistoryAttachment(
    patientId: number, file: File, name: string
  ): Observable<HttpEvent<HistorialAdjunto>> {
    const body = new FormData();
    body.append('file', file, file.name);
    if (name.trim()) body.append('name', name.trim());
    return this.http.post<HistorialAdjunto>(
      `/api/clinica/pacientes/${patientId}/adjuntos`,
      body,
      { observe: 'events', reportProgress: true }
    );
  }

  downloadHistoryAttachment(attachmentId: number): Observable<Blob> {
    return this.http.get(`/api/clinica/adjuntos/${attachmentId}`, {
      responseType: 'blob'
    });
  }

  deleteHistoryAttachment(patientId: number, attachmentId: number): Observable<void> {
    return this.http.delete<void>(
      `/api/clinica/pacientes/${patientId}/adjuntos/${attachmentId}`
    );
  }

  findVeterinarians(): Observable<Veterinarian[]> {
    return this.http.get<Veterinarian[]>('/api/clinica/veterinarios');
  }

}
