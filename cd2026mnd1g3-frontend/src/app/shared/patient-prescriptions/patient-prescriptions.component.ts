import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, of } from 'rxjs';
import { PacienteClinica, Veterinarian } from '../../core/clinica-paciente.models';
import { ClinicaPacienteService } from '../../core/clinica-paciente.service';
import { ClinicaRecordsService, Prescription } from '../../core/clinica-records.service';
import { httpErrorMessage } from '../../core/http-error-message';
import { ToastService } from '../../core/toast.service';

/** Recetas del paciente: emisión e impresión. */
@Component({
  selector: 'app-patient-prescriptions',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe],
  templateUrl: './patient-prescriptions.component.html',
  styleUrl: './patient-prescriptions.component.scss'
})
export class PatientPrescriptionsComponent implements OnInit {
  readonly patient = input.required<PacienteClinica>();

  private readonly service = inject(ClinicaRecordsService);
  private readonly patients = inject(ClinicaPacienteService);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);

  readonly prescriptions = signal<Prescription[]>([]);
  readonly veterinarians = signal<Veterinarian[]>([]);
  readonly saving = signal(false);
  readonly error = signal('');

  ngOnInit(): void {
    this.service.prescriptions(this.patient().id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: items => this.prescriptions.set(items),
      error: error => this.error.set(httpErrorMessage(error, 'No se pudieron cargar las recetas.'))
    });
    this.patients.findVeterinarians().pipe(catchError(() => of([])), takeUntilDestroyed(this.destroyRef))
      .subscribe(vets => this.veterinarians.set(vets));
  }

  create(event: Event, medication: HTMLInputElement, instructions: HTMLTextAreaElement, vet: HTMLInputElement): void {
    event.preventDefault();
    if (!medication.value.trim() || !instructions.value.trim() || !vet.value.trim()) {
      this.error.set('Indica el medicamento, la pauta y el veterinario.');
      return;
    }
    this.error.set('');
    this.saving.set(true);
    this.service.prescribe(this.patient().id, {
      medication: medication.value, instructions: instructions.value, vetName: vet.value
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: added => {
        this.saving.set(false);
        this.prescriptions.update(items => [added, ...items]);
        medication.value = '';
        instructions.value = '';
        this.toast.success('Receta guardada.');
      },
      error: error => {
        this.saving.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo guardar la receta.'));
      }
    });
  }

  annul(item: Prescription): void {
    if (!window.confirm(`¿Anular la receta de ${item.medication}?`)) return;
    this.service.annul(this.patient().id, item.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => this.prescriptions.update(items => items.map(other => other.id === updated.id ? updated : other)),
      error: error => this.error.set(httpErrorMessage(error, 'No se pudo anular la receta.'))
    });
  }

  /** Abre una hoja imprimible. El texto se inserta con textContent para no interpretar HTML. */
  print(item: Prescription): void {
    const sheet = window.open('', '_blank', 'width=700,height=800');
    if (!sheet) {
      this.error.set('El navegador ha bloqueado la ventana de impresión.');
      return;
    }
    const patient = this.patient();
    const owner = patient.propietario;
    const lines: [string, string][] = [
      ['h1', 'Receta'],
      ['p', `Fecha: ${new Date(`${item.issuedOn}T00:00`).toLocaleDateString('es-ES')}`],
      ['p', `Paciente: ${patient.nombre}`],
      ['p', `Tutor: ${owner.nombre} ${owner.apellidos}`],
      ['h2', item.medication],
      ['pre', item.instructions],
      ['p', `Veterinario/a: ${item.vetName}`],
      ['p', 'Firma:']
    ];
    for (const [tag, text] of lines) {
      const element = sheet.document.createElement(tag);
      element.textContent = text;
      element.style.fontFamily = 'sans-serif';
      element.style.whiteSpace = 'pre-wrap';
      sheet.document.body.appendChild(element);
    }
    sheet.document.title = `Receta ${patient.nombre}`;
    sheet.focus();
    sheet.print();
  }
}
