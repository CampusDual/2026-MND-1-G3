import { CommonModule } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, HostListener, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { Dialog } from '@angular/cdk/dialog';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, catchError, debounceTime, distinctUntilChanged, of, switchMap } from 'rxjs';
import { ClinicaAgendaService } from '../core/clinica-agenda.service';
import { APPOINTMENT_STATUS_LABELS, ClinicaCita, ClinicaCitaRequest, appointmentStatusMessage, durationLabel, isLive } from '../core/clinica-agenda.models';
import { ClinicaPacienteService } from '../core/clinica-paciente.service';
import { PacienteClinica, Veterinarian } from '../core/clinica-paciente.models';
import { httpErrorMessage } from '../core/http-error-message';
import { ToastService } from '../core/toast.service';
import { ConfirmDialogComponent, ConfirmDialogData } from '../shared/confirm-dialog/confirm-dialog.component';

type View = 'list' | 'day';
type Scope = 'upcoming' | 'history';
type HistoryFilter = 'ALL' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';
type Status = ClinicaCita['status'];

interface AgendaGroup { key: string; label: string; items: ClinicaCita[]; }
interface DayBlock { item: ClinicaCita; top: number; height: number; column: number; columns: number; }

const PX_PER_HOUR = 52;
const DEFAULT_MINUTES = 30;
const DURATIONS = [15, 30, 45, 60, 90, 120, 180]; // las más largas, para cirugías; el servidor admite hasta 24 h

const HISTORY_FILTERS: { key: HistoryFilter; label: string }[] = [
  { key: 'ALL', label: 'Todas' }, { key: 'COMPLETED', label: 'Completadas' },
  { key: 'CANCELLED', label: 'Canceladas' }, { key: 'NO_SHOW', label: 'No vino' }
];

/** Agenda de la clínica: lista por días con lo que falta por cerrar, vista de día y alta de citas. */
@Component({
  selector: 'app-clinica-agenda',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, FormsModule, ReactiveFormsModule, RouterLink],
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
  private readonly router = inject(Router);
  private readonly patientInput = new Subject<string>();
  private noticeId: number | null = null;
  private editingStatus: Status = 'SCHEDULED';
  private pendingEditId: number | null = null;

  readonly statusLabels = APPOINTMENT_STATUS_LABELS;
  readonly isLive = isLive;
  readonly historyFilters = HISTORY_FILTERS;
  readonly pxPerHour = PX_PER_HOUR;

  readonly now = signal(Date.now());
  readonly today = computed(() => this.localDate(new Date(this.now())));
  readonly appointments = signal<ClinicaCita[]>([]);
  readonly loading = signal(false);
  readonly error = signal('');
  readonly busyAppointmentId = signal<number | null>(null);

  readonly view = signal<View>('list');
  readonly scope = signal<Scope>('upcoming');
  readonly historyFilter = signal<HistoryFilter>('ALL');
  readonly search = signal('');
  readonly day = signal(this.localDate());
  readonly selectedId = signal<number | null>(null);
  readonly menuId = signal<number | null>(null);

  readonly veterinarians = signal<Veterinarian[]>([]);
  readonly formOpen = signal(false);
  readonly saving = signal(false);
  readonly formError = signal('');
  readonly editingId = signal<number | null>(null);
  readonly duration = signal(DEFAULT_MINUTES);
  readonly durationLabel = durationLabel;
  readonly patientQuery = signal('');
  readonly patientResults = signal<PacienteClinica[]>([]);
  readonly selectedPatient = signal<{ id: number; label: string } | null>(null);
  readonly form = new FormGroup({
    title: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(150)] }),
    date: new FormControl(this.localDate(), { nonNullable: true, validators: [Validators.required] }),
    time: new FormControl('09:00', { nonNullable: true, validators: [Validators.required] }),
    vetId: new FormControl<number | null>(null),
    notes: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(2000)] })
  });

  private readonly matching = computed(() => {
    const query = this.normalize(this.search().trim());
    return query
      ? this.appointments().filter(item => this.normalize(
          `${item.patientName} ${item.ownerName ?? ''} ${item.title}`).includes(query))
      : this.appointments();
  });

  /** Citas programadas cuya hora ya pasó y siguen sin marcarse como atendidas o ausentes. */
  readonly pending = computed(() => this.matching()
    .filter(item => this.isLate(item))
    .sort((a, b) => a.startsAt.localeCompare(b.startsAt)));

  readonly upcomingGroups = computed(() => this.group(this.matching()
    .filter(item => isLive(item.status) && !this.isLate(item))
    .sort((a, b) => a.startsAt.localeCompare(b.startsAt))));

  /** La acción que toca ahora: la consulta en curso o, si no hay, atender al siguiente paciente de hoy. */
  readonly spotlightId = computed(() => {
    const items = this.upcomingGroups().flatMap(group => group.items);
    return (items.find(item => this.primary(item) === 'complete') ?? items.find(item => this.primary(item) === 'attend'))?.id ?? null;
  });

  readonly historyGroups = computed(() => this.group(this.matching()
    .filter(item => !isLive(item.status)
      && (this.historyFilter() === 'ALL' || item.status === this.historyFilter()))
    .sort((a, b) => b.startsAt.localeCompare(a.startsAt))));

  readonly summary = computed(() => {
    const scheduled = this.appointments().filter(item => isLive(item.status));
    const late = scheduled.filter(item => this.isLate(item)).length;
    const today = scheduled.filter(item => !this.isLate(item) && item.startsAt.startsWith(this.today())).length;
    return { late, today, later: scheduled.length - late - today };
  });

  readonly dayLabel = computed(() => this.dayHeading(this.day()));
  readonly selectedItem = computed(() => this.appointments().find(item => item.id === this.selectedId()) ?? null);

  /** Horas visibles del día: de 08:00 a 20:00, ampliadas si hay citas fuera del horario habitual. */
  readonly dayRange = computed(() => {
    const items = this.appointments().filter(item => item.startsAt.startsWith(this.day()));
    const starts = items.map(item => Math.floor(this.minutes(item.startsAt) / 60));
    const ends = items.map(item => Math.ceil((this.minutes(item.startsAt) + this.durationOf(item)) / 60));
    return { from: Math.min(8, ...starts), to: Math.min(24, Math.max(20, ...ends)) };
  });
  readonly hours = computed(() => {
    const { from, to } = this.dayRange();
    return Array.from({ length: to - from }, (_, index) => from + index);
  });
  readonly slots = computed(() => this.hours().flatMap(hour => [hour * 60, hour * 60 + 30]));
  readonly gridHeight = computed(() => this.hours().length * PX_PER_HOUR);

  readonly blocks = computed<DayBlock[]>(() => {
    const from = this.dayRange().from * 60;
    const items = this.appointments()
      .filter(item => item.startsAt.startsWith(this.day()))
      .sort((a, b) => a.startsAt.localeCompare(b.startsAt));
    const result: DayBlock[] = [];
    let cluster: { item: ClinicaCita; start: number; end: number; column: number }[] = [];
    let clusterEnd = 0;
    const flush = (): void => {
      const columns = Math.max(...cluster.map(entry => entry.column)) + 1;
      for (const entry of cluster) {
        result.push({
          item: entry.item, column: entry.column, columns,
          top: (entry.start - from) * PX_PER_HOUR / 60,
          height: Math.max((entry.end - entry.start) * PX_PER_HOUR / 60 - 2, 22)
        });
      }
      cluster = [];
      clusterEnd = 0;
    };
    for (const item of items) {
      const start = this.minutes(item.startsAt);
      const end = start + this.durationOf(item);
      if (cluster.length && start >= clusterEnd) flush();
      const taken = new Set(cluster.filter(entry => entry.end > start).map(entry => entry.column));
      let column = 0;
      while (taken.has(column)) column++;
      cluster.push({ item, start, end, column });
      clusterEnd = Math.max(clusterEnd, end);
    }
    if (cluster.length) flush();
    return result;
  });

  readonly nowTop = computed(() => {
    if (this.day() !== this.today()) return null;
    const current = new Date(this.now());
    const minutes = current.getHours() * 60 + current.getMinutes();
    const { from, to } = this.dayRange();
    return minutes < from * 60 || minutes > to * 60 ? null : (minutes - from * 60) * PX_PER_HOUR / 60;
  });

  readonly durationOptions = computed(() =>
    [...new Set([...DURATIONS, this.duration()])].sort((a, b) => a - b));

  constructor() {
    this.load();
    this.patientService.findVeterinarians().pipe(catchError(() => of([])), takeUntilDestroyed(this.destroyRef))
      .subscribe(vets => this.veterinarians.set(vets));
    this.patientInput.pipe(
      debounceTime(250), distinctUntilChanged(),
      switchMap(query => query.trim().length < 2 ? of(null)
        : this.patientService.findPacientes(query, 0, 8).pipe(catchError(() => of(null)))),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(result => this.patientResults.set(result?.content ?? []));
    const timer = setInterval(() => this.now.set(Date.now()), 60_000);
    this.destroyRef.onDestroy(() => clearInterval(timer));
    this.openFromLink();
  }

  @HostListener('document:click')
  closeMenu(): void {
    if (this.menuId() !== null) this.menuId.set(null);
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    if (this.menuId() !== null) this.menuId.set(null);
    else if (this.formOpen()) this.closeForm();
  }

  // ---- navegación ---------------------------------------------------------------------

  setView(view: View): void {
    this.view.set(view);
    this.menuId.set(null);
  }

  setScope(scope: Scope): void {
    this.scope.set(scope);
    this.menuId.set(null);
  }

  shiftDay(delta: number): void {
    const next = new Date(`${this.day()}T00:00:00`);
    next.setDate(next.getDate() + delta);
    this.day.set(this.localDate(next));
    this.selectedId.set(null);
  }

  goToday(): void {
    this.day.set(this.today());
    this.selectedId.set(null);
  }

  onDayInput(value: string): void {
    if (!value) return;
    this.day.set(value);
    this.selectedId.set(null);
  }

  select(item: ClinicaCita): void {
    this.selectedId.set(item.id);
    this.menuId.set(null);
  }

  toggleMenu(id: number, event: Event): void {
    event.stopPropagation();
    this.menuId.set(this.menuId() === id ? null : id);
  }

  retry(): void {
    this.load();
  }

  // ---- estado de cada cita ------------------------------------------------------------

  /**
   * Sin cerrar: una programada que ya terminó (no solo empezó) y nadie marcó, o una en consulta de un día
   * anterior (si hoy se alarga, sigue en consulta).
   */
  isLate(item: ClinicaCita): boolean {
    if (item.status === 'IN_PROGRESS') return item.startsAt.slice(0, 10) < this.today();
    return item.status === 'SCHEDULED' && Date.parse(item.startsAt) + this.durationOf(item) * 60_000 < this.now();
  }

  isToday(item: ClinicaCita): boolean {
    return item.startsAt.startsWith(this.today());
  }

  /**
   * Una sin cerrar se completa o se marca ausente; una de hoy se atiende (pasa a «En consulta», sin salir de la
   * agenda); una en consulta se completa con su consulta; las demás solo esperan.
   */
  primary(item: ClinicaCita): 'close' | 'attend' | 'complete' | null {
    if (item.status === 'IN_PROGRESS') return 'complete';
    if (item.status !== 'SCHEDULED') return null;
    if (this.isLate(item)) return 'close';
    return this.isToday(item) ? 'attend' : null;
  }

  blockState(item: ClinicaCita): string {
    return item.status === 'SCHEDULED' && this.isLate(item) ? 'LATE' : item.status;
  }

  durationOf(item: ClinicaCita): number {
    if (!item.endsAt) return DEFAULT_MINUTES;
    const diff = Math.round((Date.parse(item.endsAt) - Date.parse(item.startsAt)) / 60_000);
    return diff > 0 ? diff : DEFAULT_MINUTES;
  }

  statusLabel(item: ClinicaCita): string {
    return this.statusLabels[item.status];
  }

  hourLabel(hour: number): string {
    return `${String(hour).padStart(2, '0')}:00`;
  }

  slotLabel(minutes: number): string {
    return `${String(Math.floor(minutes / 60)).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`;
  }

  slotTop(minutes: number): number {
    return (minutes - this.dayRange().from * 60) * PX_PER_HOUR / 60;
  }

  changeStatus(item: ClinicaCita, status: Status): void {
    if (this.busyAppointmentId() !== null) return;
    this.menuId.set(null);
    this.busyAppointmentId.set(item.id);
    this.service.changeStatus(item.id, status).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => {
        this.busyAppointmentId.set(null);
        this.upsert(updated);
        this.toast.success(appointmentStatusMessage(item, status));
      },
      error: error => {
        this.busyAppointmentId.set(null);
        this.toast.error(httpErrorMessage(error, 'No se pudo actualizar la cita.'));
      }
    });
  }

  delete(item: ClinicaCita): void {
    this.menuId.set(null);
    const data: ConfirmDialogData = {
      title: 'Eliminar cita',
      description: `La cita de ${item.patientName} se retirará de la agenda.`,
      confirmLabel: 'Eliminar cita',
      onConfirm: () => this.service.delete(item.id)
    };
    this.dialog.open<boolean, ConfirmDialogData, ConfirmDialogComponent>(ConfirmDialogComponent, {
      data, role: 'alertdialog', ariaLabelledBy: 'confirm-dialog-title',
      ariaDescribedBy: 'confirm-dialog-description', ariaModal: true,
      disableClose: true, hasBackdrop: true, backdropClass: 'clinic-confirm-backdrop'
    }).closed.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(result => {
      if (result === true) {
        this.appointments.update(items => items.filter(entry => entry.id !== item.id));
        if (this.selectedId() === item.id) this.selectedId.set(null);
        this.toast.success('Cita eliminada.');
      }
    });
  }

  // ---- formulario ---------------------------------------------------------------------

  openCreate(): void {
    this.noticeId = null;
    this.openForm(null);
    const start = this.nextQuarter();
    this.form.patchValue({ date: start.date, time: this.slotLabel(start.minutes) });
  }

  createAt(minutes: number): void {
    this.noticeId = null;
    this.openForm(null);
    this.form.patchValue({ date: this.day(), time: this.slotLabel(minutes) });
  }

  openEdit(item: ClinicaCita): void {
    this.menuId.set(null);
    this.openForm(item.id);
    this.editingStatus = item.status;
    this.duration.set(this.durationOf(item));
    this.selectedPatient.set({ id: item.patientId, label: `${item.patientName} · ${item.ownerName ?? 'sin tutor'}` });
    this.form.reset({
      title: item.title, date: item.startsAt.slice(0, 10), time: item.startsAt.slice(11, 16),
      vetId: item.vetId ?? null, notes: item.notes ?? ''
    });
  }

  closeForm(): void {
    if (this.saving()) return;
    this.formOpen.set(false);
    this.editingId.set(null);
    this.noticeId = null;
  }

  setDuration(minutes: number): void {
    this.duration.set(minutes);
  }

  onPatientQuery(value: string): void {
    this.patientQuery.set(value);
    this.patientInput.next(value);
  }

  pickPatient(patient: PacienteClinica): void {
    this.selectedPatient.set({ id: patient.id, label: this.patientLabel(patient) });
    this.patientQuery.set('');
    this.patientResults.set([]);
    this.formError.set('');
  }

  clearPatient(): void {
    this.selectedPatient.set(null);
  }

  patientLabel(patient: PacienteClinica): string {
    const owner = patient.propietario;
    return `${patient.nombre} · ${owner ? `${owner.nombre} ${owner.apellidos}`.trim() : 'sin tutor'}`;
  }

  /** Aviso no bloqueante: otra cita programada del mismo veterinario que se pisa con esta. */
  overlap(): ClinicaCita | undefined {
    const { date, time, vetId } = this.form.getRawValue();
    if (!date || !time || !isLive(this.editingStatus)) return undefined;
    const start = new Date(`${date}T${time}`).getTime();
    const end = start + this.duration() * 60_000;
    return this.appointments().find(item => {
      if (item.id === this.editingId() || !isLive(item.status) || (item.vetId ?? null) !== vetId) return false;
      const otherStart = Date.parse(item.startsAt);
      return start < otherStart + this.durationOf(item) * 60_000 && otherStart < end;
    });
  }

  save(): void {
    this.form.markAllAsTouched();
    const patient = this.selectedPatient();
    if (!patient) {
      this.formError.set('Elige una mascota de la lista.');
      return;
    }
    if (this.form.invalid) {
      this.formError.set('Escribe el motivo y la fecha y hora de la cita.');
      return;
    }
    const value = this.form.getRawValue();
    const id = this.editingId();
    if (id === null && value.date < this.today()) {
      this.formError.set('No se puede programar una cita en un día pasado.');
      return;
    }
    const startsAt = `${value.date}T${value.time}`;
    const request: ClinicaCitaRequest = {
      patientId: patient.id,
      vetId: value.vetId ?? undefined,
      title: value.title.trim(),
      startsAt,
      endsAt: this.addMinutes(startsAt, this.duration()),
      notes: value.notes.trim() || undefined,
      status: id === null ? 'SCHEDULED' : this.editingStatus,
      avisoId: id === null ? this.noticeId ?? undefined : undefined
    };
    this.saving.set(true);
    const request$ = id !== null ? this.service.update(id, request) : this.service.create(request);
    request$.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: saved => {
        this.saving.set(false);
        this.formOpen.set(false);
        this.upsert(saved);
        this.toast.success(id !== null ? 'Cita actualizada.'
          : request.avisoId !== undefined ? 'Cita creada. El aviso pasa a «Con cita».' : 'Cita creada.');
        this.noticeId = null;
        this.editingId.set(null);
        if (this.view() === 'day') this.day.set(value.date);
      },
      error: error => {
        this.saving.set(false);
        this.formError.set(httpErrorMessage(error, 'No se pudo guardar la cita.'));
      }
    });
  }

  // ---- internos -----------------------------------------------------------------------

  /** Llegada desde «Editar» de la ficha (?cita=id): abre esa cita en el formulario en cuanto la agenda está cargada. */
  private openPendingEdit(): void {
    const id = this.pendingEditId;
    if (id === null) return;
    this.pendingEditId = null;
    const item = this.appointments().find(entry => entry.id === id);
    if (item) this.openEdit(item);
    else this.toast.error('No se encontró esa cita en la agenda.');
  }

  /** Abre el formulario ya relleno cuando se llega desde la ficha o desde un aviso. */
  private openFromLink(): void {
    const params = this.route.snapshot.queryParamMap;
    if (params.has('cita')) {
      const id = Number(params.get('cita'));
      if (Number.isInteger(id)) this.pendingEditId = id;
      void this.router.navigate([], { queryParams: {}, replaceUrl: true });
      return;
    }
    const patientId = Number(params.get('paciente'));
    if (!params.has('paciente') || !Number.isInteger(patientId)) return;
    const noticeId = params.has('aviso') ? Number(params.get('aviso')) : null;
    this.openForm(null);
    this.noticeId = noticeId !== null && Number.isInteger(noticeId) ? noticeId : null;
    const start = this.nextQuarter();
    this.form.patchValue({
      title: (params.get('motivo') ?? '').slice(0, 150), date: start.date, time: this.slotLabel(start.minutes)
    });
    this.patientService.findPaciente(patientId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: patient => this.selectedPatient.set({ id: patient.id, label: this.patientLabel(patient) }),
      error: error => this.formError.set(httpErrorMessage(error, 'No se pudo cargar la mascota.'))
    });
    void this.router.navigate([], { queryParams: {}, replaceUrl: true });
  }

  private openForm(editing: number | null): void {
    this.editingId.set(editing);
    this.editingStatus = 'SCHEDULED';
    this.formError.set('');
    this.duration.set(DEFAULT_MINUTES);
    this.patientQuery.set('');
    this.patientResults.set([]);
    this.selectedPatient.set(null);
    this.form.reset({ title: '', date: this.today(), time: '09:00', vetId: null, notes: '' });
    this.formOpen.set(true);
  }

  private nextQuarter(): { date: string; minutes: number } {
    const current = new Date(this.now());
    const minutes = Math.ceil((current.getHours() * 60 + current.getMinutes() + 1) / 15) * 15;
    if (minutes >= 24 * 60) {
      const tomorrow = new Date(current);
      tomorrow.setDate(tomorrow.getDate() + 1);
      return { date: this.localDate(tomorrow), minutes: 8 * 60 };
    }
    return { date: this.localDate(current), minutes };
  }

  private load(): void {
    // shortcut: un año hacia atrás y otro hacia delante; paginar o cargar por vista si la agenda crece mucho.
    const start = new Date();
    start.setFullYear(start.getFullYear() - 1);
    const end = new Date();
    end.setFullYear(end.getFullYear() + 1);
    this.loading.set(true);
    this.error.set('');
    this.service.find(this.localDate(start), this.localDate(end)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: appointments => {
        this.appointments.set(appointments);
        this.loading.set(false);
        this.openPendingEdit();
      },
      error: error => {
        this.loading.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo cargar la agenda.'));
      }
    });
  }

  private upsert(item: ClinicaCita): void {
    this.appointments.update(items => items.some(entry => entry.id === item.id)
      ? items.map(entry => entry.id === item.id ? item : entry)
      : [...items, item].sort((a, b) => a.startsAt.localeCompare(b.startsAt)));
  }

  private group(items: ClinicaCita[]): AgendaGroup[] {
    const groups: AgendaGroup[] = [];
    for (const item of items) {
      const key = item.startsAt.slice(0, 10);
      const last = groups[groups.length - 1];
      if (last?.key === key) last.items.push(item);
      else groups.push({ key, label: this.dayHeading(key), items: [item] });
    }
    return groups;
  }

  private dayHeading(key: string): string {
    const text = new Intl.DateTimeFormat('es-ES', { weekday: 'long', day: 'numeric', month: 'short' })
      .format(new Date(`${key}T00:00:00`));
    const label = text.charAt(0).toUpperCase() + text.slice(1);
    const tomorrow = new Date(`${this.today()}T00:00:00`);
    tomorrow.setDate(tomorrow.getDate() + 1);
    if (key === this.today()) return `Hoy · ${label}`;
    return key === this.localDate(tomorrow) ? `Mañana · ${label}` : label;
  }

  private minutes(value: string): number {
    return Number(value.slice(11, 13)) * 60 + Number(value.slice(14, 16));
  }

  private addMinutes(start: string, minutes: number): string {
    const end = new Date(start);
    end.setMinutes(end.getMinutes() + minutes);
    return `${this.localDate(end)}T${String(end.getHours()).padStart(2, '0')}:${String(end.getMinutes()).padStart(2, '0')}`;
  }

  private normalize(value: string): string {
    return value.toLowerCase().normalize('NFD').replace(/\p{M}/gu, '');
  }

  private localDate(date = new Date()): string {
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }
}
