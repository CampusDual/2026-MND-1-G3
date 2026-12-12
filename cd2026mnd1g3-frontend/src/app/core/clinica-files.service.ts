import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export interface Attachment {
  id: number;
  name: string;
  mime: string;
  size: number;
  createdAt: string;
}

export interface ImportResult {
  pets: number;
  owners: number;
  errors: string[];
}

/** Adjuntos de la ficha y CSV de pacientes. Los binarios se piden por HttpClient para llevar la autenticación. */
@Injectable({ providedIn: 'root' })
export class ClinicaFilesService {
  private readonly http = inject(HttpClient);

  attachments(patientId: number): Observable<Attachment[]> {
    return this.http.get<Attachment[]>(`/api/clinica/pacientes/${patientId}/adjuntos`);
  }

  upload(patientId: number, file: File, name: string): Observable<Attachment> {
    const body = new FormData();
    body.append('file', file);
    body.append('name', name);
    return this.http.post<Attachment>(`/api/clinica/pacientes/${patientId}/adjuntos`, body);
  }

  content(patientId: number, attachmentId: number): Observable<Blob> {
    return this.http.get(`/api/clinica/pacientes/${patientId}/adjuntos/${attachmentId}`, { responseType: 'blob' });
  }

  remove(patientId: number, attachmentId: number): Observable<void> {
    return this.http.delete<void>(`/api/clinica/pacientes/${patientId}/adjuntos/${attachmentId}`);
  }

  exportPatients(): Observable<Blob> {
    return this.http.get('/api/clinica/datos/pacientes', { responseType: 'blob' });
  }

  importPatients(file: File): Observable<ImportResult> {
    const body = new FormData();
    body.append('file', file);
    return this.http.post<ImportResult>('/api/clinica/datos/pacientes', body);
  }
}
