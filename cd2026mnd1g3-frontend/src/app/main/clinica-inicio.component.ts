import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { EMPTY, expand, reduce } from 'rxjs';
import { ClinicaPacienteService } from '../core/clinica-paciente.service';
import { httpErrorMessage } from '../core/http-error-message';
import { PacienteClinica } from '../core/clinica-paciente.models';
import { Medication, MedicationState } from '../core/medication.models';
import { MedicationService } from '../core/medication.service';

/** Resumen de las mascotas registradas y del inventario de medicamentos. */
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
  private readonly medicationService = inject(MedicationService);
  private readonly destroyRef = inject(DestroyRef);

  readonly patients = signal<PacienteClinica[]>([]);
  readonly medications = signal<Medication[]>([]);
  readonly patientsLoading = signal(false);
  readonly medicationsLoading = signal(false);
  readonly patientsError = signal('');
  readonly medicationsError = signal('');

  constructor() {
    this.loadPatients();
    this.loadMedications();
  }

  retryPatients(): void {
    this.loadPatients();
  }

  retryMedications(): void {
    this.loadMedications();
  }

  speciesLabel(species: PacienteClinica['especie']): string {
    const labels: Record<PacienteClinica['especie'], string> = {
      PERRO: 'Perro',
      GATO: 'Gato',
      PAJARO: 'Pájaro',
      OTRO: 'Exótico'
    };
    return labels[species];
  }

  medicationStateLabel(state: MedicationState): string {
    const labels: Record<MedicationState, string> = {
      untracked: 'Sin control de stock',
      out: 'Sin stock',
      low: 'Bajo mínimo',
      ok: 'Disponible'
    };
    return labels[state];
  }

  private loadPatients(): void {
    this.patientsLoading.set(true);
    this.patientsError.set('');
    this.patientsService.findPacientes('', 0, 100).pipe(
      expand(page => page.page + 1 < page.totalPages
        ? this.patientsService.findPacientes('', page.page + 1, 100)
        : EMPTY),
      reduce((all, page) => all.concat(page.content), [] as PacienteClinica[]),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: patients => {
        this.patients.set(patients);
        this.patientsLoading.set(false);
      },
      error: error => {
        this.patientsLoading.set(false);
        this.patientsError.set(httpErrorMessage(error, 'No se pudieron cargar las mascotas.'));
      }
    });
  }

  private loadMedications(): void {
    this.medicationsLoading.set(true);
    this.medicationsError.set('');
    this.medicationService.load(true).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: medications => {
        this.medications.set(medications);
        this.medicationsLoading.set(false);
      },
      error: error => {
        this.medicationsLoading.set(false);
        this.medicationsError.set(httpErrorMessage(error, 'No se pudieron cargar los medicamentos.'));
      }
    });
  }
}
