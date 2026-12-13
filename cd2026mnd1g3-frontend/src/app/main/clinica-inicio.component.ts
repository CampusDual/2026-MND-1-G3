import { DatePipe, DecimalPipe, UpperCasePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { LucideCheck, LucideChevronDown, LucideClockAlert, LucidePackage, LucidePhone } from '@lucide/angular';
import { Subject, catchError, finalize, forkJoin, map, of, startWith, switchMap } from 'rxjs';
import { AuthService } from '../core/auth.service';
import { AvisoClinico } from '../core/aviso-clinico.models';
import { AvisoClinicoService } from '../core/aviso-clinico.service';
import { ClinicaCita, durationLabel } from '../core/clinica-agenda.models';
import { ClinicaAgendaService } from '../core/clinica-agenda.service';
import { httpErrorMessage } from '../core/http-error-message';
import { Medication } from '../core/medication.models';
import { MedicationService } from '../core/medication.service';
import { ToastService } from '../core/toast.service';
import { InicioAvisoFilaComponent } from './inicio-aviso-fila.component';

type Panel = 'at' | 'av' | 'sc' | 'sk';
type Slot = 'done' | 'noshow' | 'late' | 'live' | 'now' | 'next';
type Entry =
  | { kind: 'cita'; item: ClinicaCita; slot: Slot }
  | { kind: 'now' }
  | { kind: 'gap'; label: string };

const GAP_MINUTES = 120;
const DEFAULT_MINUTES = 30;
const NOTICES_PER_VIEW = 20;
const CLOCK_MS = 30_000;
const MINUTE_MS = 60_000;
const PLURAL_UNITS: Record<string, string> = {
  comprimido: 'comprimidos', frasco: 'frascos', ampolla: 'ampollas', sobre: 'sobres'
};

/**
 * Portada «Mi día»: cuatro tarjetas de resumen (atendidos, avisos, citas sin cerrar, stock) que se
 * despliegan con lo que hay que hacer, y la jornada de hoy en línea de tiempo.
 */
@Component({
  selector: 'app-clinica-inicio',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DatePipe, DecimalPipe, UpperCasePipe, RouterLink, InicioAvisoFilaComponent,
    LucideCheck, LucideChevronDown, LucideClockAlert, LucidePackage, LucidePhone
  ],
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
  private readonly refreshNotices = new Subject<void>();

  /** Reloj de la portada: mueve «ahora», «toca ahora» y «por cerrar» sin recargar. */
  readonly now = signal(new Date());
  private readonly appointments = signal<ClinicaCita[]>([]);
  readonly avisos = signal<AvisoClinico[]>([]);
  readonly noticeTotals = signal({ vencidos: 0, hoy: 0 });

  readonly loading = signal(true);
  readonly noticesLoading = signal(true);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly noticesError = signal('');
  readonly open = signal<Panel | null>(null);

  readonly receiving = signal<number | null>(null);
  readonly receiveQty = signal('');
  readonly receiveError = signal('');
  readonly receiveBusy = signal(false);

  readonly greeting = `${this.dayPeriod()}, ${this.auth.user()?.username ?? ''}`;

  // ---- citas de hoy --------------------------------------------------------------------

  readonly todays = computed(() => this.ofDay(0).filter(item => item.status !== 'CANCELLED'));
  readonly entries = computed<Entry[]>(() => this.buildEntries());
  readonly tomorrow = computed(() => this.ofDay(1).filter(item => item.status === 'SCHEDULED'));
  readonly closedToday = computed(() => this.todays()
    .filter(item => item.status === 'COMPLETED' || item.status === 'NO_SHOW'));
  readonly summary = computed(() => {
    const list = this.todays();
    const waiting = list.filter(item => ['now', 'next'].includes(this.slotOf(item)));
    return {
      total: list.length,
      done: list.filter(item => item.status === 'COMPLETED').length,
      noShow: list.filter(item => item.status === 'NO_SHOW').length,
      live: list.filter(item => item.status === 'IN_PROGRESS').length,
      pending: waiting.length,
      next: waiting[0] as ClinicaCita | undefined
    };
  });
  readonly attendedHint = computed(() => {
    const { pending, live, noShow, next } = this.summary();
    return [`${pending} por atender`, live ? `${live} en consulta` : '', noShow ? `${noShow} no vino` : '',
      next ? `${this.slotOf(next) === 'now' ? 'ahora' : 'siguiente'} ${next.startsAt.slice(11, 16)}` : '']
      .filter(Boolean).join(' · ');
  });

  /**
   * Citas que ya terminaron y nadie cerró, de hoy o de días anteriores (igual que «Por cerrar» en la Agenda),
   * y las que se quedaron «En consulta» de un día anterior.
   */
  readonly unclosed = computed(() => {
    const now = this.now().getTime();
    const today = this.localDate(0);
    return this.appointments()
      .filter(item => (item.status === 'SCHEDULED' && this.endOf(item) < now)
        || (item.status === 'IN_PROGRESS' && item.startsAt.slice(0, 10) < today))
      .sort((a, b) => a.startsAt.localeCompare(b.startsAt));
  });
  readonly unclosedHint = computed(() => {
    const today = this.localDate(0);
    const yesterday = this.localDate(-1);
    const list = this.unclosed();
    const hoy = list.filter(item => item.startsAt.startsWith(today)).length;
    const ayer = list.filter(item => item.startsAt.startsWith(yesterday)).length;
    return [hoy ? `${hoy} de hoy` : '', ayer ? `${ayer} de ayer` : '',
      list.length - hoy - ayer ? `${list.length - hoy - ayer} anteriores` : ''].filter(Boolean).join(' · ');
  });

  // ---- avisos y stock ------------------------------------------------------------------

  readonly noticesTotal = computed(() => this.noticeTotals().vencidos + this.noticeTotals().hoy);
  readonly noticesHidden = computed(() => Math.max(0, this.noticesTotal() - this.avisos().length));
  readonly noticesHint = computed(() => {
    const { vencidos, hoy } = this.noticeTotals();
    return [vencidos ? `${vencidos} ${vencidos === 1 ? 'vencido' : 'vencidos'}` : '',
      hoy ? `${hoy} de hoy` : ''].filter(Boolean).join(' · ');
  });
  readonly lowStock = computed(() => this.inventory.medications()
    .filter(item => item.state === 'low' || item.state === 'out')
    .sort((a, b) => Number(b.state === 'out') - Number(a.state === 'out') || a.name.localeCompare(b.name, 'es')));
  readonly soldOut = computed(() => this.lowStock().filter(item => item.state === 'out').length);

  constructor() {
    this.load();
    this.refreshNotices.pipe(
      startWith(undefined),
      switchMap(() => forkJoin({
        summary: this.notices.resumen(),
        overdue: this.notices.find('VENCIDOS', 0, NOTICES_PER_VIEW),
        today: this.notices.find('HOY', 0, NOTICES_PER_VIEW)
      }).pipe(map(data => ({ data })), catchError(error => of({ error })))),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(result => {
      this.noticesLoading.set(false);
      if ('data' in result) {
        this.noticesError.set('');
        this.avisos.set([...result.data.overdue.content, ...result.data.today.content]);
        this.noticeTotals.set({ vencidos: result.data.summary.vencidos, hoy: result.data.summary.hoy });
      } else {
        this.noticesError.set(httpErrorMessage(result.error, 'No se pudieron cargar los avisos.'));
      }
    });
    // Cualquier cambio de un aviso o de una cita (desde aquí o desde otra pantalla) vuelve a pedir los avisos.
    this.notices.changes.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => this.refreshNotices.next());
    this.inventory.load().pipe(catchError(() => of([])), takeUntilDestroyed(this.destroyRef)).subscribe();
    const clock = setInterval(() => this.now.set(new Date()), CLOCK_MS);
    this.destroyRef.onDestroy(() => clearInterval(clock));
  }

  load(): void {
    this.error.set('');
    this.agenda.find(this.localDate(-60), this.localDate(1)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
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

  reloadNotices(): void {
    this.noticesLoading.set(true);
    this.refreshNotices.next();
  }

  toggle(panel: Panel): void {
    this.open.update(current => current === panel ? null : panel);
    this.cancelReceive();
  }

  // ---- citas ----------------------------------------------------------------------------

  close(item: ClinicaCita, status: 'COMPLETED' | 'NO_SHOW'): void {
    this.change(item, status, this.closedMessage(item, status));
  }

  /** «Atender» no cambia de pantalla: la cita pasa a «En consulta» y la consulta se escribe al completarla. */
  attend(item: ClinicaCita): void {
    this.change(item, 'IN_PROGRESS', `${item.patientName} pasa a «En consulta».`);
  }

  private change(item: ClinicaCita, status: ClinicaCita['status'], message: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.agenda.changeStatus(item.id, status).pipe(
      finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: () => {
        this.toast.success(message);
        this.load();
      },
      error: error => this.toast.error(httpErrorMessage(error, 'No se pudo actualizar la cita.'))
    });
  }

  /** Solo las citas que duran más de lo normal llevan su duración a la vista («2 h»). */
  longLabel(item: ClinicaCita): string {
    const minutes = Math.round((this.endOf(item) - Date.parse(item.startsAt)) / MINUTE_MS);
    return item.endsAt && minutes > DEFAULT_MINUTES ? durationLabel(minutes) : '';
  }

  slotOf(item: ClinicaCita): Slot {
    if (item.status === 'COMPLETED') return 'done';
    if (item.status === 'NO_SHOW') return 'noshow';
    if (item.status === 'IN_PROGRESS') return 'live';
    const now = this.now().getTime();
    if (this.endOf(item) < now) return 'late';
    return Date.parse(item.startsAt) <= now ? 'now' : 'next';
  }

  until(item: ClinicaCita): string {
    const minutes = Math.max(1, Math.round((Date.parse(item.startsAt) - this.now().getTime()) / MINUTE_MS));
    if (minutes < 60) return `en ${minutes} min`;
    const rest = minutes % 60;
    return rest ? `en ${Math.floor(minutes / 60)} h ${rest} min` : `en ${Math.floor(minutes / 60)} h`;
  }

  dayLabel(item: ClinicaCita): string {
    const key = item.startsAt.slice(0, 10);
    if (key === this.localDate(0)) return 'Hoy';
    if (key === this.localDate(-1)) return 'Ayer';
    return `${key.slice(8, 10)}/${key.slice(5, 7)}`;
  }

  // ---- stock ----------------------------------------------------------------------------

  /** «1 comprimido», «12,5 comprimidos»: el inventario guarda la unidad en singular. */
  unitLabel(unit: string, qty: number | null): string {
    return qty === 1 ? unit : (PLURAL_UNITS[unit] ?? unit);
  }

  startReceive(item: Medication): void {
    this.receiving.set(item.id);
    this.receiveQty.set('');
    this.receiveError.set('');
  }

  cancelReceive(): void {
    this.receiving.set(null);
    this.receiveError.set('');
  }

  confirmReceive(item: Medication): void {
    const raw = this.receiveQty().trim();
    // Mismo formato que el Inventario: número con hasta dos decimales, con coma o punto.
    const qty = /^\d+(?:[.,]\d{1,2})?$/.test(raw) ? Number(raw.replace(',', '.')) : NaN;
    if (!(qty > 0)) {
      this.receiveError.set('La cantidad debe ser mayor que cero. Escribe un número, p. ej. 12,5.');
      return;
    }
    this.receiveBusy.set(true);
    this.receiveError.set('');
    this.inventory.receive(item.id, qty).pipe(
      finalize(() => this.receiveBusy.set(false)), takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: updated => {
        this.cancelReceive();
        this.toast.success(`Entrada registrada: ${updated.name} pasa a ${(updated.stock ?? 0).toLocaleString('es-ES')} `
          + `${this.unitLabel(updated.unit, updated.stock)}.`
          + (updated.state === 'low' || updated.state === 'out' ? ' Sigue por debajo del mínimo.' : ''));
      },
      error: error => this.receiveError.set(httpErrorMessage(error, 'No se pudo registrar la entrada.'))
    });
  }

  // ---- internos -------------------------------------------------------------------------

  private buildEntries(): Entry[] {
    const items = this.todays();
    const now = this.now().getTime();
    const entries: Entry[] = [];
    let nowPlaced = false;
    let previousEnd: number | null = null;
    for (const item of items) {
      const start = Date.parse(item.startsAt);
      const gap = previousEnd !== null && start - previousEnd >= GAP_MINUTES * MINUTE_MS
        ? this.gapEntry(previousEnd, start, now) : null;
      if (!nowPlaced && start > now) {
        entries.push({ kind: 'now' });
        nowPlaced = true;
      }
      if (gap) entries.push(gap);
      entries.push({ kind: 'cita', item, slot: this.slotOf(item) });
      previousEnd = Math.max(previousEnd ?? 0, this.endOf(item));
    }
    if (items.length && !nowPlaced) entries.push({ kind: 'now' });
    return entries;
  }

  private gapEntry(from: number, to: number, now: number): Entry {
    return {
      kind: 'gap',
      label: now > from && now < to
        ? `Sin citas hasta las ${this.hhmm(to)}` : `Sin citas de ${this.hhmm(from)} a ${this.hhmm(to)}`
    };
  }

  private closedMessage(item: ClinicaCita, status: 'COMPLETED' | 'NO_SHOW'): string {
    const linked = item.avisoId != null;
    if (status === 'COMPLETED') {
      return `Cita de ${item.patientName} completada.${linked ? ' Su aviso queda hecho.' : ''}`;
    }
    return linked ? `${item.patientName} no vino: su aviso vuelve a pendiente.`
      : `Cita de ${item.patientName} marcada como «no vino».`;
  }

  private endOf(item: ClinicaCita): number {
    return item.endsAt ? Date.parse(item.endsAt) : Date.parse(item.startsAt) + DEFAULT_MINUTES * MINUTE_MS;
  }

  private ofDay(offset: number): ClinicaCita[] {
    const day = this.localDate(offset);
    return this.appointments()
      .filter(item => item.startsAt.startsWith(day))
      .sort((a, b) => a.startsAt.localeCompare(b.startsAt));
  }

  /** Fecha local en formato yyyy-MM-dd (toISOString daría la fecha UTC). */
  private localDate(offset: number): string {
    const date = new Date(this.now());
    date.setDate(date.getDate() + offset);
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }

  private hhmm(millis: number): string {
    const date = new Date(millis);
    return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
  }

  private dayPeriod(): string {
    const hour = new Date().getHours();
    return hour < 13 ? 'Buenos días' : hour < 21 ? 'Buenas tardes' : 'Buenas noches';
  }
}
