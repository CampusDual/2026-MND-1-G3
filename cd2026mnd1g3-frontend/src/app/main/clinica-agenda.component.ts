import { CommonModule } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Dialog } from '@angular/cdk/dialog';
import { ActivatedRoute } from '@angular/router';
import { catchError, of } from 'rxjs';
import { AvisoClinicoService } from '../core/aviso-clinico.service';
import { ClinicaAgendaService } from '../core/clinica-agenda.service';
import { APPOINTMENT_STATUS_LABELS, ClinicaCita, ClinicaCitaRequest } from '../core/clinica-agenda.models';
import { ClinicaPacienteService } from '../core/clinica-paciente.service';
import { PacienteClinica, Veterinarian } from '../core/clinica-paciente.models';
import { httpErrorMessage } from '../core/http-error-message';
import { ToastService } from '../core/toast.service';
import { ConfirmDialogComponent, ConfirmDialogData } from '../shared/confirm-dialog/confirm-dialog.component';

type AppointmentFilter = 'ALL' | ClinicaCita['status'];

/** Agenda clínica con creación, edición, cambio de estado y borrado lógico de citas. */
@Component({
  selector: 'app-clinica-agenda',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, ReactiveFormsModule],
  templateUrl: './clinica-agenda.component.html',
  styleUrl: './clinica-agenda.component.scss'
})
export class ClinicaAgendaComponent {
  private readonly service = inject(ClinicaAgendaService);
  private readonly patientService = inject(ClinicaPacienteService);
  private readonly dialog = inject(Dialog);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly route = inject(ActivatedRoute);
  private readonly notices = inject(AvisoClinicoService);
  private noticeId: number | null = null;

  readonly veterinarians = signal<Veterinarian[]>([]);
  readonly view = signal<'list' | 'day'>('list');

  readonly statusLabels = APPOINTMENT_STATUS_LABELS;
  readonly appointments = signal<ClinicaCita[]>([]);
  readonly patients = signal<PacienteClinica[]>([]);
  readonly loading = signal(false);
  readonly patientsLoading = signal(false);
  readonly saving = signal(false);
  readonly busyAppointmentId = signal<number | null>(null);
  readonly error = signal('');
  readonly editingId = signal<number | null>(null);
  readonly filter = signal<AppointmentFilter>('ALL');
  readonly formOpen = signal(false);
  readonly formError = signal('');
  readonly form = new FormGroup({
    patientId: new FormControl<number | null>(null, [Validators.required]),
    vetId: new FormControl<number | null>(null),
    title: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(150)] }),
    startsAt: new FormControl(this.localDateTime(), { nonNullable: true, validators: [Validators.required] }),
    endsAt: new FormControl('', { nonNullable: true }),
    notes: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(1000)] }),
    status: new FormControl<ClinicaCita['status']>('SCHEDULED', { nonNullable: true })
  });

  constructor() {
    this.day.set(this.localDate());
    this.load();
    this.loadPatients();
    this.patientService.findVeterinarians().pipe(catchError(() => of([])), takeUntilDestroyed(this.destroyRef))
      .subscribe(vets => this.veterinarians.set(vets));
    this.openFromLink();
  }

  readonly day = signal('');

  /** Franjas horarias del día elegido, ampliadas si hay citas fuera del horario habitual. */
  hours(): { label: string; appointments: ClinicaCita[] }[] {
    const ofDay = this.visibleAppointments().filter(item => item.startsAt.startsWith(this.day()));
    const used = ofDay.map(item => Number(item.startsAt.slice(11, 13)));
    const first = Math.min(8, ...used);
    const last = Math.max(20, ...used);
    return Array.from({ length: last - first + 1 }, (_, index) => {
      const hour = String(first + index).padStart(2, '0');
      return { label: `${hour}:00`, appointments: ofDay.filter(item => item.startsAt.slice(11, 13) === hour) };
    });
  }

  /** Aviso no bloqueante: otra cita programada del mismo veterinario en ese tramo (30 min si no hay fin). */
  overlap(): ClinicaCita | undefined {
    const { startsAt, endsAt, vetId, status } = this.form.getRawValue();
    if (!startsAt || status !== 'SCHEDULED') return undefined;
    const range = (from: string, to?: string): [number, number] => {
      const start = new Date(from).getTime();
      return [start, to ? new Date(to).getTime() : start + 30 * 60_000];
    };
    const [start, end] = range(startsAt, endsAt);
    return this.appointments().find(item => {
      if (item.id === this.editingId() || item.status !== 'SCHEDULED' || (item.vetId ?? null) !== vetId) return false;
      const [otherStart, otherEnd] = range(item.startsAt, item.endsAt);
      return start < otherEnd && otherStart < end;
    });
  }

  /** Abre el formulario ya relleno cuando se llega desde la ficha o desde un aviso. */
  private openFromLink(): void {
    const params = this.route.snapshot.queryParamMap;
    const patientId = Number(params.get('paciente'));
    if (!params.has('paciente') || !Number.isInteger(patientId)) return;
    this.noticeId = params.has('aviso') ? Number(params.get('aviso')) : null;
    this.openCreate(true);
    this.form.patchValue({ patientId, title: (params.get('motivo') ?? '').slice(0, 150) });
    this.patientService.findPaciente(patientId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: patient => this.linkedPatient.set(patient),
      error: error => this.formError.set(httpErrorMessage(error, 'No se pudo cargar el paciente.'))
    });
  }

  private readonly linkedPatient = signal<PacienteClinica | null>(null);

  /** Añade el paciente que llega por enlace si la lista aún no se ha cargado. */
  patientOptions(): PacienteClinica[] {
    const linked = this.linkedPatient();
    const patients = this.patients();
    return linked && !patients.some(item => item.id === linked.id) ? [linked, ...patients] : patients;
  }

  readonly scope = signal<'upcoming' | 'history'>('upcoming');

  /** En la lista, «Próximas» incluye las atrasadas sin cerrar para que no se pierdan. */
  visibleAppointments(): ClinicaCita[] {
    const matching = this.filter() === 'ALL'
      ? this.appointments()
      : this.appointments().filter(item => item.status === this.filter());
    if (this.view() === 'day') return matching;
    const today = this.localDate();
    const upcoming = (item: ClinicaCita) => item.startsAt.slice(0, 10) >= today || item.status === 'SCHEDULED';
    return this.scope() === 'upcoming'
      ? matching.filter(upcoming)
      : matching.filter(item => !upcoming(item)).reverse();
  }

  openCreate(fromLink = false): void {
    if (!fromLink) this.noticeId = null;
    this.editingId.set(null);
    this.formError.set('');
    this.form.reset({
      patientId: null, vetId: null, title: '', startsAt: this.localDateTime(),
      endsAt: '', notes: '', status: 'SCHEDULED'
    });
    this.formOpen.set(true);
  }

  openEdit(appointment: ClinicaCita): void {
    this.editingId.set(appointment.id);
    this.formError.set('');
    this.form.reset({
      patientId: appointment.patientId,
      vetId: appointment.vetId ?? null,
      title: appointment.title,
      startsAt: appointment.startsAt.slice(0, 16),
      endsAt: appointment.endsAt?.slice(0, 16) ?? '',
      notes: appointment.notes ?? '',
      status: appointment.status
    });
    this.formOpen.set(true);
  }

  closeForm(): void {
    if (this.saving()) return;
    this.formOpen.set(false);
    this.editingId.set(null);
  }

  save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.formError.set('Completa el paciente, el motivo y la fecha de la cita.');
      return;
    }
    const form = this.form.getRawValue();
    if (form.patientId === null) return;
    if (form.endsAt && form.endsAt < form.startsAt) {
      this.formError.set('La hora de fin debe ser posterior a la hora de inicio.');
      return;
    }
    const request: ClinicaCitaRequest = {
      patientId: form.patientId,
      vetId: form.vetId ?? undefined,
      title: form.title.trim(),
      startsAt: form.startsAt,
      endsAt: form.endsAt || undefined,
      notes: form.notes.trim() || undefined,
      status: form.status
    };
    const id = this.editingId();
    this.saving.set(true);
    const request$ = id !== null ? this.service.update(id, request) : this.service.create(request);
    request$.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => {
        this.saving.set(false);
        this.formOpen.set(false);
        this.upsert(updated);
        this.toast.success(id !== null ? 'Cita actualizada.' : 'Cita creada.');
        if (id === null && this.noticeId !== null) {
          this.notices.cambiarEstado(this.noticeId, 'CITA_AGENDADA').pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
            error: error => this.toast.error(httpErrorMessage(error, 'La cita se creó, pero el aviso no se actualizó.'))
          });
          this.noticeId = null;
        }
      },
      error: error => {
        this.saving.set(false);
        this.formError.set(httpErrorMessage(error, 'No se pudo guardar la cita.'));
      }
    });
  }

  changeStatus(appointment: ClinicaCita, status: ClinicaCita['status']): void {
    if (this.busyAppointmentId() !== null) return;
    this.busyAppointmentId.set(appointment.id);
    this.service.changeStatus(appointment.id, status).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => {
        this.busyAppointmentId.set(null);
        this.upsert(updated);
        this.toast.success(status === 'CANCELLED' ? 'Cita cancelada.' : 'Estado de la cita actualizado.');
      },
      error: error => {
        this.busyAppointmentId.set(null);
        this.toast.error(httpErrorMessage(error, 'No se pudo actualizar la cita.'));
      }
    });
  }

  delete(appointment: ClinicaCita): void {
    const data: ConfirmDialogData = {
      title: 'Eliminar cita',
      description: `La cita de ${appointment.patientName} se retirará de la agenda.`,
      confirmLabel: 'Eliminar cita',
      onConfirm: () => this.service.delete(appointment.id)
    };
    this.dialog.open<boolean, ConfirmDialogData, ConfirmDialogComponent>(ConfirmDialogComponent, {
      data, role: 'alertdialog', ariaLabelledBy: 'confirm-dialog-title',
      ariaDescribedBy: 'confirm-dialog-description', ariaModal: true,
      disableClose: true, hasBackdrop: true, backdropClass: 'clinic-confirm-backdrop'
    }).closed.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(result => {
      if (result === true) {
        this.appointments.update(items => items.filter(item => item.id !== appointment.id));
        this.toast.success('Cita eliminada.');
      }
    });
  }

  isPast(appointment: ClinicaCita): boolean {
    return new Date(appointment.startsAt).getTime() < Date.now();
  }

  retry(): void {
    this.load();
  }

  private load(): void {
    // shortcut: un año hacia atrás y otro hacia delante; paginar si la agenda crece mucho.
    const start = new Date();
    start.setFullYear(start.getFullYear() - 1);
    const from = this.localDate(start);
    const end = new Date();
    end.setFullYear(end.getFullYear() + 1);
    const to = this.localDate(end);
    this.loading.set(true);
    this.error.set('');
    this.service.find(from, to).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: appointments => {
        this.appointments.set(appointments);
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo cargar la agenda.'));
      }
    });
  }

  private loadPatients(): void {
    this.patientsLoading.set(true);
    this.patientService.findPacientes('', 0, 2000).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: page => {
        this.patients.set(page.content);
        this.patientsLoading.set(false);
      },
      error: error => {
        this.patientsLoading.set(false);
        this.toast.error(httpErrorMessage(error, 'No se pudo cargar el selector de pacientes.'));
      }
    });
  }

  private upsert(appointment: ClinicaCita): void {
    this.appointments.update(items => items.some(item => item.id === appointment.id)
      ? items.map(item => item.id === appointment.id ? appointment : item)
      : [...items, appointment].sort((a, b) => a.startsAt.localeCompare(b.startsAt)));
  }

  private localDate(date = new Date()): string {
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }

  private localDateTime(): string {
    const date = new Date();
    date.setMinutes(date.getMinutes() - date.getTimezoneOffset());
    return date.toISOString().slice(0, 16);
  }

  monthLabel(value: string): string {
    return new Intl.DateTimeFormat('es-ES', { month: 'short' }).format(new Date(value));
  }
}
