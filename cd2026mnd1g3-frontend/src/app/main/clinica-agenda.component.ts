import { CommonModule } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Dialog } from '@angular/cdk/dialog';
import { ActivatedRoute, Router } from '@angular/router';
import { ClinicaAgendaService } from '../core/clinica-agenda.service';
import { ClinicaCita, ClinicaCitaRequest } from '../core/clinica-agenda.models';
import { ClinicaPacienteService } from '../core/clinica-paciente.service';
import { PacienteClinica } from '../core/clinica-paciente.models';
import { AvisoClinicoService } from '../core/aviso-clinico.service';
import { AvisoClinico } from '../core/aviso-clinico.models';
import { httpErrorMessage } from '../core/http-error-message';
import { ToastService } from '../core/toast.service';
import { ConfirmDialogComponent, ConfirmDialogData } from '../shared/confirm-dialog/confirm-dialog.component';
import { EMPTY, expand, reduce } from 'rxjs';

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
  private readonly noticeService = inject(AvisoClinicoService);
  private readonly dialog = inject(Dialog);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly appointments = signal<ClinicaCita[]>([]);
  readonly patients = signal<PacienteClinica[]>([]);
  readonly notices = signal<AvisoClinico[]>([]);
  readonly selectedPatientId = signal<number | null>(null);
  readonly loading = signal(false);
  readonly patientsLoading = signal(false);
  readonly saving = signal(false);
  readonly busyAppointmentId = signal<number | null>(null);
  readonly error = signal('');
  readonly editingId = signal<number | null>(null);
  readonly filter = signal<AppointmentFilter>('ALL');
  readonly formOpen = signal(false);
  readonly formError = signal('');
  private returnToDay = false;
  readonly form = new FormGroup({
    patientId: new FormControl<number | null>(null, [Validators.required]),
    title: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(150)] }),
    startsAt: new FormControl(this.localDateTime(), { nonNullable: true, validators: [Validators.required] }),
    endsAt: new FormControl('', { nonNullable: true }),
    notes: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(1000)] }),
    status: new FormControl<ClinicaCita['status']>('SCHEDULED', { nonNullable: true }),
    avisoId: new FormControl<number | null>(null)
  });

  constructor() {
    this.load();
    this.loadPatients();
    this.loadNotices();
    this.form.controls.patientId.valueChanges.pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(patientId => {
      this.selectedPatientId.set(patientId);
      this.form.controls.avisoId.setValue(null);
    });
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(params => {
      if (params.get('createFromDay') !== 'true') return;
      this.returnToDay = true;
      this.openCreate(this.dateTimeForDate(params.get('date')));
    });
  }

  visibleAppointments(): ClinicaCita[] {
    return this.filter() === 'ALL'
      ? this.appointments()
      : this.filter() === 'SCHEDULED'
        ? this.appointments().filter(item =>
          item.status === 'SCHEDULED' || item.status === 'EN_SALA' || item.status === 'EN_CONSULTA')
      : this.appointments().filter(item => item.status === this.filter());
  }

  statusLabel(status: ClinicaCita['status']): string {
    const labels: Record<ClinicaCita['status'], string> = {
      SCHEDULED: 'Programada',
      EN_SALA: 'En sala',
      EN_CONSULTA: 'En consulta',
      COMPLETED: 'Completada',
      CANCELLED: 'Cancelada',
      NO_SHOW: 'No vino'
    };
    return labels[status];
  }

  /** Obtiene el nombre del tutor a partir del paciente cargado para la cita. */
  ownerName(appointment: ClinicaCita): string | null {
    const owner = this.patients().find(patient => patient.id === appointment.patientId)?.propietario;
    if (!owner) return null;
    const name = `${owner.nombre} ${owner.apellidos}`.trim();
    return name || null;
  }

  openCreate(startsAt?: string): void {
    this.editingId.set(null);
    this.formError.set('');
    this.form.reset({
      patientId: null, title: '', startsAt: startsAt ?? this.localDateTime(),
      endsAt: '', notes: '', status: 'SCHEDULED', avisoId: null
    });
    this.selectedPatientId.set(null);
    this.formOpen.set(true);
  }

  openEdit(appointment: ClinicaCita): void {
    this.editingId.set(appointment.id);
    this.formError.set('');
    this.form.reset({
      patientId: appointment.patientId,
      title: appointment.title,
      startsAt: appointment.startsAt.slice(0, 16),
      endsAt: appointment.endsAt?.slice(0, 16) ?? '',
      notes: appointment.notes ?? '',
      status: appointment.status,
      avisoId: appointment.avisoId ?? null
    });
    this.form.controls.avisoId.setValue(appointment.avisoId ?? null, { emitEvent: false });
    this.selectedPatientId.set(appointment.patientId);
    this.formOpen.set(true);
  }

  closeForm(): void {
    if (this.saving()) return;
    this.formOpen.set(false);
    this.editingId.set(null);
    if (this.returnToDay) {
      this.returnToDay = false;
      void this.router.navigate(['/clinica']);
    }
  }

  save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.formError.set('Completa el paciente, el motivo y la fecha de la cita.');
      return;
    }
    const form = this.form.getRawValue();
    if (!form.patientId) return;
    if (form.endsAt && form.endsAt < form.startsAt) {
      this.formError.set('La hora de fin debe ser posterior a la hora de inicio.');
      return;
    }
    const request: ClinicaCitaRequest = {
      patientId: form.patientId,
      title: form.title.trim(),
      startsAt: form.startsAt,
      endsAt: form.endsAt || undefined,
      notes: form.notes.trim() || undefined,
      status: form.status,
      avisoId: form.avisoId ?? undefined
    };
    const id = this.editingId();
    this.saving.set(true);
    const request$ = id ? this.service.update(id, request) : this.service.create(request);
    request$.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => {
        this.saving.set(false);
        this.formOpen.set(false);
        this.upsert(updated);
        this.toast.success(id ? 'Cita actualizada.' : 'Cita creada.');
        if (!id && this.returnToDay) {
          this.returnToDay = false;
          void this.router.navigate(['/clinica']);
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
        const synced = updated.avisoId != null;
        if (status === 'COMPLETED') {
          this.toast.success(synced ? 'Cita completada y aviso sincronizado.' : 'Cita completada.');
        } else if (status === 'CANCELLED' || status === 'NO_SHOW') {
          this.toast.success(synced
            ? `Cita ${this.statusLabel(status).toLocaleLowerCase('es-ES')}; aviso reactivado.`
            : `Cita ${this.statusLabel(status).toLocaleLowerCase('es-ES')}.`);
        } else {
          this.toast.success('Estado de la cita actualizado.');
        }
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
        this.toast.success(appointment.avisoId
          ? 'Cita eliminada y aviso reactivado.'
          : 'Cita eliminada.');
      }
    });
  }

  retry(): void {
    this.load();
  }

  private load(): void {
    const from = this.localDate();
    const end = new Date();
    end.setDate(end.getDate() + 60);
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
    this.patientService.findPacientes('', 0, 100).pipe(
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

  private loadNotices(): void {
    this.noticeService.find(0, 100, 'ACTIVE').pipe(
      expand(page => page.page + 1 < page.totalPages
        ? this.noticeService.find(page.page + 1, 100, 'ACTIVE')
        : EMPTY),
      reduce((all, page) => all.concat(page.content), [] as AvisoClinico[]),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: notices => this.notices.set(notices),
      error: error => this.toast.error(httpErrorMessage(error, 'No se pudieron cargar los avisos pendientes.'))
    });
  }

  noticesForSelectedPatient(): AvisoClinico[] {
    const patientId = this.selectedPatientId();
    return patientId === null ? [] : this.notices().filter(notice =>
      notice.pacienteId === patientId
      && notice.estado !== 'COMPLETADO'
      && notice.estado !== 'CITA_AGENDADA');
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

  private dateTimeForDate(date: string | null): string {
    const time = this.localDateTime().slice(11);
    return date ? `${date}T${time}` : this.localDateTime();
  }

  monthLabel(value: string): string {
    return new Intl.DateTimeFormat('es-ES', { month: 'short' }).format(new Date(value));
  }
}
