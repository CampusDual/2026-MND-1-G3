import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';
import { AuthService } from '../core/auth.service';
import { AvisoClinicoService } from '../core/aviso-clinico.service';
import { ClinicaCita } from '../core/clinica-agenda.models';
import { ClinicaAgendaService } from '../core/clinica-agenda.service';
import { httpErrorMessage } from '../core/http-error-message';
import { MedicationService } from '../core/medication.service';
import { ToastService } from '../core/toast.service';

/** Portada «Mi día»: siguiente paciente, cola de hoy y pendientes. */
@Component({
  selector: 'app-clinica-inicio',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, RouterLink],
  templateUrl: './clinica-inicio.component.html',
  styleUrl: './clinica-inicio.component.scss'
})
export class ClinicaInicioComponent {
  private readonly agenda = inject(ClinicaAgendaService);
  private readonly notices = inject(AvisoClinicoService);
  private readonly inventory = inject(MedicationService);
  private readonly toast = inject(ToastService);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);

  private readonly appointments = signal<ClinicaCita[]>([]);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly noticesToday = signal(0);
  readonly lowStock = signal(0);

  readonly queue = computed(() => this.ofDay(0).filter(item => item.status === 'SCHEDULED'));
  readonly next = computed<ClinicaCita | undefined>(() => this.queue()[0]);
  readonly tomorrow = computed(() => this.ofDay(1).filter(item => item.status === 'SCHEDULED'));
  readonly greeting = `${this.dayPeriod()}, ${this.auth.user()?.username ?? ''}`;

  constructor() {
    this.load();
    this.notices.countPendingToday().pipe(catchError(() => of(null)), takeUntilDestroyed(this.destroyRef))
      .subscribe(result => this.noticesToday.set(result?.pendingToday ?? 0));
    this.inventory.load().pipe(catchError(() => of([])), takeUntilDestroyed(this.destroyRef))
      .subscribe(items => this.lowStock.set(items.filter(item => item.state === 'low' || item.state === 'out').length));
  }

  load(): void {
    this.error.set('');
    this.agenda.find(this.localDate(0), this.localDate(1)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: appointments => {
        this.appointments.set(appointments);
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo cargar la agenda de hoy.'));
      }
    });
  }

  isPast(appointment: ClinicaCita): boolean {
    return new Date(appointment.startsAt).getTime() < Date.now();
  }

  close(appointment: ClinicaCita, status: 'COMPLETED' | 'NO_SHOW'): void {
    this.busy.set(true);
    this.agenda.changeStatus(appointment.id, status).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.busy.set(false);
        this.load();
      },
      error: error => {
        this.busy.set(false);
        this.toast.error(httpErrorMessage(error, 'No se pudo actualizar la cita.'));
      }
    });
  }

  private ofDay(offset: number): ClinicaCita[] {
    const day = this.localDate(offset);
    return this.appointments()
      .filter(item => item.startsAt.startsWith(day))
      .sort((a, b) => a.startsAt.localeCompare(b.startsAt));
  }

  /** Fecha local en formato yyyy-MM-dd (toISOString daría la fecha UTC). */
  private localDate(offset: number): string {
    const date = new Date();
    date.setDate(date.getDate() + offset);
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }

  private dayPeriod(): string {
    const hour = new Date().getHours();
    return hour < 13 ? 'Buenos días' : hour < 21 ? 'Buenas tardes' : 'Buenas noches';
  }
}
