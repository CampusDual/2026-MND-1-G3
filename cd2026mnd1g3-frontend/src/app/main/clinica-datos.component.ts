import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ClinicaFilesService, ImportResult } from '../core/clinica-files.service';
import { httpErrorMessage } from '../core/http-error-message';

/** Importar y exportar tutores y mascotas en CSV (solo administrador). */
@Component({
  selector: 'app-clinica-datos',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './clinica-datos.component.html',
  styleUrl: './clinica-datos.component.scss'
})
export class ClinicaDatosComponent {
  private readonly service = inject(ClinicaFilesService);
  private readonly destroyRef = inject(DestroyRef);

  readonly columns = 'tutor_nombre;tutor_apellidos;telefono;email;mascota;especie;raza;sexo;nacimiento;edad_anos;microchip';
  readonly busy = signal(false);
  readonly error = signal('');
  readonly result = signal<ImportResult | null>(null);

  importFile(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;
    this.busy.set(true);
    this.error.set('');
    this.result.set(null);
    this.service.importPatients(file).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => {
        this.busy.set(false);
        this.result.set(result);
        input.value = '';
      },
      error: error => {
        this.busy.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo importar el archivo.'));
        input.value = '';
      }
    });
  }

  export(): void {
    this.error.set('');
    this.service.exportPatients().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = url;
        link.download = 'pacientes.csv';
        link.click();
        URL.revokeObjectURL(url);
      },
      error: error => this.error.set(httpErrorMessage(error, 'No se pudo exportar.'))
    });
  }
}
