import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

export interface ImportacionPacientesError {
  line: number;
  message: string;
}

export interface ImportacionPacientesResultado {
  pets: number;
  owners: number;
  errors: ImportacionPacientesError[];
}

@Injectable({ providedIn: 'root' })
export class ClinicaImportExportService {
  private readonly http = inject(HttpClient);

  importarPacientes(file: File): Observable<ImportacionPacientesResultado> {
    const body = new FormData();
    body.append('file', file, file.name);
    return this.http.post<ImportacionPacientesResultado>('/api/import/patients', body);
  }

  exportarPacientes(): Observable<Blob> {
    return this.http.get('/api/export/patients', { responseType: 'blob' });
  }
}
