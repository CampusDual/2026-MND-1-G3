import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';
import { AvisoClinicoService } from '../core/aviso-clinico.service';
import { ClinicaPacienteService } from '../core/clinica-paciente.service';
import { MedicationService } from '../core/medication.service';
import { httpErrorMessage } from '../core/http-error-message';

/** Portada de clínica con accesos rápidos y contadores disponibles. */
@Component({
  selector: 'app-clinica-inicio',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, RouterLink],
  templateUrl: './clinica-inicio.component.html',
  styleUrl: './clinica-inicio.component.scss'
})
export class ClinicaInicioComponent {
  private readonly patientsService = inject(ClinicaPacienteService);
  private readonly noticesService = inject(AvisoClinicoService);
  private readonly inventoryService = inject(MedicationService);
  private readonly destroyRef = inject(DestroyRef);

  readonly patientCount = signal<number | null>(null);
  readonly noticeCount = signal<number | null>(null);
  readonly lowStockCount = signal<number | null>(null);
  readonly inventoryError = signal('');

  constructor() {
    this.patientsService.findPacientes('', 0, 1).pipe(
      catchError(() => of(null)),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(result => this.patientCount.set(result?.totalElements ?? null));

    this.noticesService.find(0, 1).pipe(
      catchError(() => of(null)),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(result => this.noticeCount.set(result?.totalElements ?? null));

    this.loadLowStockCount();
  }

  private loadLowStockCount(): void {
    this.inventoryService.load().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: medications => {
        this.lowStockCount.set(medications.filter(item => item.state === 'low' || item.state === 'out').length);
        this.inventoryError.set('');
      },
      error: error => this.inventoryError.set(httpErrorMessage(error, 'No se pudo cargar el resumen de medicamentos.'))
    });
  }
}
