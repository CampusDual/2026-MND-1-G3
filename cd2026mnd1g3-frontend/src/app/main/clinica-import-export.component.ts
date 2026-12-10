import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { ClinicaImportExportService, ImportacionPacientesResultado } from '../core/clinica-import-export.service';
import { httpErrorMessage } from '../core/http-error-message';

/** Importa y exporta los datos de pacientes de la clínica en formato CSV. */
@Component({
  selector: 'app-clinica-import-export',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule],
  templateUrl: './clinica-import-export.component.html',
  styleUrl: './clinica-import-export.component.scss'
})
export class ClinicaImportExportComponent {
  private readonly service = inject(ClinicaImportExportService);
  private readonly destroyRef = inject(DestroyRef);

  readonly selectedFile = signal<File | null>(null);
  readonly importing = signal(false);
  readonly error = signal('');
  readonly result = signal<ImportacionPacientesResultado | null>(null);

  selectFile(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0] ?? null;
    input.value = '';
    this.error.set('');
    this.result.set(null);
    if (!file) {
      this.selectedFile.set(null);
      return;
    }
    if (!file.name.toLocaleLowerCase('es-ES').endsWith('.csv')) {
      this.selectedFile.set(null);
      this.error.set('Selecciona un archivo con extensión .csv.');
      return;
    }
    if (file.size > 2 * 1024 * 1024) {
      this.selectedFile.set(null);
      this.error.set('El archivo CSV no puede superar 2 MB.');
      return;
    }
    this.selectedFile.set(file);
  }

  importar(): void {
    const file = this.selectedFile();
    if (!file || this.importing()) return;
    this.importing.set(true);
    this.error.set('');
    this.result.set(null);
    this.service.importarPacientes(file).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: result => {
        this.result.set(result);
        this.importing.set(false);
      },
      error: error => {
        this.importing.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo importar el archivo CSV.'));
      }
    });
  }

  descargarPlantilla(): void {
    const csv = '\uFEFFtutor_nombre;tutor_apellidos;telefono;email;mascota;especie;raza;sexo;nacimiento;microchip\r\n'
      + 'Ana;López Gil;600111222;ana@ejemplo.es;Kira;Perro;Labrador;H;12/03/2020;941000000000001\r\n';
    this.download(new Blob([csv], { type: 'text/csv;charset=utf-8' }), 'plantilla-pacientes.csv');
  }

  exportarPacientes(): void {
    this.error.set('');
    this.service.exportarPacientes().pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: blob => {
        const now = new Date();
        const datedName = `patients-${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}.csv`;
        this.download(blob, datedName);
      },
      error: error => this.error.set(httpErrorMessage(error, 'No se pudieron exportar los pacientes.'))
    });
  }

  successMessage(result: ImportacionPacientesResultado): string {
    const petsLabel = result.pets === 1 ? 'mascota' : 'mascotas';
    const ownersLabel = result.owners === 1 ? 'tutor' : 'tutores';
    return `${result.pets} ${petsLabel} y ${result.owners} ${ownersLabel} importados`;
  }

  private download(blob: Blob, fileName: string): void {
    const objectUrl = URL.createObjectURL(blob);
    const anchor = document.createElement('a');
    anchor.href = objectUrl;
    anchor.download = fileName;
    anchor.click();
    window.setTimeout(() => URL.revokeObjectURL(objectUrl), 0);
  }
}
