import { CommonModule } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { LucideCalendarDays } from '@lucide/angular';
import { ClinicaAgendaService } from '../core/clinica-agenda.service';
import { ClinicaCita, ClinicaCitaRequest } from '../core/clinica-agenda.models';
import { httpErrorMessage } from '../core/http-error-message';
import { ToastService } from '../core/toast.service';

/** Agenda operativa de la clínica limitada a las citas del día local actual. */
@Component({
  selector: 'app-clinica-inicio',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, RouterLink, LucideCalendarDays],
  templateUrl: './clinica-inicio.component.html',
  styleUrl: './clinica-inicio.component.scss'
})
export class ClinicaInicioComponent {
  private readonly agenda = inject(ClinicaAgendaService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);

  readonly appointments = signal<ClinicaCita[]>([]);
  readonly loading = signal(false);
  readonly error = signal('');
  readonly busyAppointmentId = signal<number | null>(null);
  readonly today = this.localDate();
  readonly activeAppointments = computed(() => this.appointments().filter(item =>
    ['SCHEDULED', 'EN_SALA', 'EN_CONSULTA'].includes(item.status)));
  readonly completedCount = computed(() =>
    this.appointments().filter(item => item.status === 'COMPLETED').length);
  readonly nextAppointmentId = computed(() => this.activeAppointments()[0]?.id ?? null);

  constructor() {
    this.loadToday();
    this.agenda.changes.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => this.loadToday());
  }

  openCreate(): void {
    void this.router.navigate(['/clinica/agenda'], {
      queryParams: { createFromDay: true, date: this.today }
    });
  }

  retry(): void {
    this.loadToday();
  }

  changeStatus(appointment: ClinicaCita, status: ClinicaCitaRequest['status']): void {
    if (this.busyAppointmentId() !== null) return;
    this.busyAppointmentId.set(appointment.id);
    this.agenda.changeStatus(appointment.id, status)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: updated => {
          this.busyAppointmentId.set(null);
          const synced = updated.avisoId != null;
          if (status === 'COMPLETED') {
            this.toast.success(synced
              ? 'Cita completada y aviso sincronizado.'
              : 'Cita completada.');
          } else if (status === 'NO_SHOW') {
            this.toast.success(synced
              ? 'Cita marcada como No vino; aviso reactivado.'
              : 'Cita marcada como No vino.');
          } else {
            this.toast.success(synced
              ? 'Cita cancelada; aviso reactivado.'
              : 'Cita cancelada.');
          }
        },
        error: error => {
          this.busyAppointmentId.set(null);
          this.toast.error(httpErrorMessage(error, 'No se pudo actualizar la cita.'));
        }
      });
  }

  summary(): string {
    const activeCount = this.activeAppointments().length;
    const completed = this.completedCount();
    const planned = `${activeCount} ${activeCount === 1 ? 'cita programada' : 'citas programadas'} hoy`;
    if (activeCount === 0 && completed === 0) return 'No hay citas programadas hoy.';
    if (activeCount === 0) return `Sin citas pendientes para hoy · ${this.completedLabel(completed)}`;
    return completed > 0 ? `${planned} · ${this.completedLabel(completed)}` : planned;
  }

  time(startsAt: string): string {
    return startsAt.slice(11, 16);
  }

  isNext(appointment: ClinicaCita): boolean {
    return appointment.id === this.nextAppointmentId();
  }

  isInProgress(appointment: ClinicaCita): boolean {
    if (appointment.status === 'EN_SALA' || appointment.status === 'EN_CONSULTA') return true;
    if (appointment.status !== 'SCHEDULED') return false;
    const now = this.localDateTime();
    return appointment.startsAt <= now && Boolean(appointment.endsAt && appointment.endsAt >= now);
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

  private loadToday(): void {
    this.loading.set(true);
    this.error.set('');
    this.agenda.find(this.today, this.today)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: appointments => {
          this.appointments.set(appointments
            .filter(appointment => this.localDatePart(appointment.startsAt) === this.today)
            .sort((left, right) => left.startsAt.localeCompare(right.startsAt)));
          this.loading.set(false);
        },
        error: error => {
          this.loading.set(false);
          this.error.set(httpErrorMessage(error, 'No se pudieron cargar las citas de hoy.'));
          this.toast.error(this.error());
        }
      });
  }

  private completedLabel(count: number): string {
    return `${count} ${count === 1 ? 'completada' : 'completadas'}`;
  }

  private localDatePart(value: string): string {
    return value.slice(0, 10);
  }

  private localDate(date = new Date()): string {
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }

  private localDateTime(date = new Date()): string {
    return `${this.localDate(date)}T${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
  }
}
