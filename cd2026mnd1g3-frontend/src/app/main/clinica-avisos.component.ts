import { ChangeDetectionStrategy, Component, DestroyRef, HostListener, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { FormControl, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Dialog } from '@angular/cdk/dialog';
import { Observable, Subject, catchError, debounceTime, distinctUntilChanged, finalize, of, switchMap } from 'rxjs';
import { AvisoClinicoService } from '../core/aviso-clinico.service';
import { httpErrorMessage } from '../core/http-error-message';
import { ClinicaPacienteService } from '../core/clinica-paciente.service';
import { PacienteClinica } from '../core/clinica-paciente.models';
import { ToastService } from '../core/toast.service';
import { ConfirmDialogComponent, ConfirmDialogData } from '../shared/confirm-dialog/confirm-dialog.component';
import {
  AvisoClinico,
  AvisoResumen,
  CATEGORIA_AVISO_LABEL,
  CategoriaAvisoClinico,
  ESTADO_AVISO_LABEL,
  MOTIVO_DESCARTE_LABEL,
  MotivoDescarteAviso,
  VistaAviso
} from '../core/aviso-clinico.models';

type VistaCola = Exclude<VistaAviso, 'ABIERTOS'>;
type AccionPrincipal = 'llamar' | 'cita' | 'hecho' | 'reactivar';

const VISTAS: { key: VistaCola; label: string }[] = [
  { key: 'VENCIDOS', label: 'Vencidos' },
  { key: 'HOY', label: 'Hoy' },
  { key: 'SEMANA', label: 'Próximos 7 días' },
  { key: 'DESPUES', label: 'Más adelante' },
  { key: 'CON_CITA', label: 'Con cita' },
  { key: 'ARCHIVO', label: 'Archivo' }
];

const CAMPO_RESUMEN: Record<VistaCola, keyof AvisoResumen> = {
  VENCIDOS: 'vencidos', HOY: 'hoy', SEMANA: 'semana', DESPUES: 'despues', CON_CITA: 'conCita', ARCHIVO: 'archivo'
};

const VACIO: Record<VistaCola, string> = {
  VENCIDOS: 'No hay avisos vencidos. Buen trabajo.',
  HOY: 'No hay avisos para hoy.',
  SEMANA: 'No hay avisos para los próximos 7 días.',
  DESPUES: 'No hay avisos más adelante.',
  CON_CITA: 'Ningún aviso espera una cita.',
  ARCHIVO: 'Todavía no hay avisos cerrados.'
};

/** Cola de trabajo de avisos: qué hay que atender ya, por orden de urgencia. */
@Component({
  selector: 'app-clinica-avisos',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, FormsModule, ReactiveFormsModule, RouterLink],
  templateUrl: './clinica-avisos.component.html',
  styleUrl: './clinica-avisos.component.scss'
})
export class ClinicaAvisosComponent {
  private readonly service = inject(AvisoClinicoService);
  private readonly patientService = inject(ClinicaPacienteService);
  private readonly dialog = inject(Dialog);
  private readonly toast = inject(ToastService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  readonly vistas = VISTAS;
  readonly categorias = Object.entries(CATEGORIA_AVISO_LABEL) as [CategoriaAvisoClinico, string][];
  readonly motivos = Object.entries(MOTIVO_DESCARTE_LABEL) as [MotivoDescarteAviso, string][];
  readonly plazos = [
    { label: '3 días', days: 3 }, { label: '1 semana', days: 7 },
    { label: '2 semanas', days: 14 }, { label: '1 mes', days: 30 }
  ];

  readonly view = signal<VistaCola>('HOY');
  readonly resumen = signal<AvisoResumen | null>(null);
  readonly loading = signal(true);
  readonly loadError = signal('');
  readonly actionError = signal('');
  readonly avisos = signal<AvisoClinico[]>([]);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly totalElements = signal(0);
  readonly totalPages = signal(0);
  readonly search = signal('');
  readonly categoria = signal<CategoriaAvisoClinico | ''>('');
  readonly expanded = signal<Set<number>>(new Set<number>());
  readonly menuId = signal<number | null>(null);
  readonly callingId = signal<number | null>(null);
  readonly busyIds = signal<Set<number>>(new Set());

  readonly postponeAviso = signal<AvisoClinico | null>(null);
  readonly postponeDate = signal('');
  readonly discardAviso = signal<AvisoClinico | null>(null);
  readonly discardReason = signal<MotivoDescarteAviso>('YA_REALIZADO');
  readonly discardNote = signal('');

  readonly editingAviso = signal<AvisoClinico | null>(null);
  readonly creating = signal(false);
  readonly editSaving = signal(false);
  readonly editError = signal('');
  readonly patientQuery = signal('');
  readonly patientResults = signal<PacienteClinica[]>([]);
  readonly selectedPatient = signal<{ id: number; label: string } | null>(null);
  readonly editForm = new FormGroup({
    pacienteId: new FormControl<number | null>(null, [Validators.required]),
    categoria: new FormControl<CategoriaAvisoClinico>('REVISION', { nonNullable: true, validators: [Validators.required] }),
    titulo: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(150)] }),
    fechaObjetivo: new FormControl(this.localDate(), { nonNullable: true, validators: [Validators.required] }),
    detalleClinico: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(2000)] })
  });

  private readonly searchInput = new Subject<string>();
  private readonly patientInput = new Subject<string>();

  constructor() {
    this.searchInput.pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed(this.destroyRef))
      .subscribe(value => { this.search.set(value); this.page.set(0); this.loadList(); });
    this.patientInput.pipe(
      debounceTime(250), distinctUntilChanged(),
      switchMap(query => query.trim().length < 2 ? of(null)
        : this.patientService.findPacientes(query, 0, 8).pipe(catchError(() => of(null)))),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(result => this.patientResults.set(result?.content ?? []));
    // Cualquier cambio de un aviso (aquí o desde la ficha) refresca la lista y los contadores.
    this.service.changes.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => this.refresh());

    const requested = this.route.snapshot.queryParamMap.get('vista');
    const explicit = VISTAS.find(item => item.key === requested)?.key;
    this.service.resumen().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: resumen => {
        this.resumen.set(resumen);
        this.view.set(explicit ?? this.mostUrgent(resumen));
        this.loadList();
      },
      error: error => {
        this.loading.set(false);
        this.loadError.set(httpErrorMessage(error, 'No se pudieron cargar los avisos.'));
      }
    });
  }

  count(view: VistaCola): number {
    return this.resumen()?.[CAMPO_RESUMEN[view]] ?? 0;
  }

  emptyText(): string {
    return this.hasFilters() ? 'Ningún aviso coincide con la búsqueda.' : VACIO[this.view()];
  }

  hasFilters(): boolean {
    return !!this.search().trim() || !!this.categoria();
  }

  clearFilters(): void {
    this.search.set('');
    this.categoria.set('');
    this.page.set(0);
    this.loadList();
  }

  setView(view: VistaCola): void {
    if (view === this.view()) return;
    this.view.set(view);
    this.page.set(0);
    this.menuId.set(null);
    this.callingId.set(null);
    this.loadList();
  }

  onSearch(value: string): void {
    this.searchInput.next(value);
  }

  setCategoria(value: CategoriaAvisoClinico | ''): void {
    this.categoria.set(value);
    this.page.set(0);
    this.loadList();
  }

  setPage(page: number): void {
    if (page < 0 || (this.totalPages() > 0 && page >= this.totalPages())) return;
    this.page.set(page);
    this.loadList();
  }

  retry(): void {
    this.refresh(true);
  }

  // ---- presentación -------------------------------------------------------------------

  categoriaLabel(aviso: AvisoClinico): string {
    return CATEGORIA_AVISO_LABEL[aviso.categoria];
  }

  estadoLabel(aviso: AvisoClinico): string {
    return ESTADO_AVISO_LABEL[aviso.estado];
  }

  motivoLabel(aviso: AvisoClinico): string {
    return aviso.motivoDescarte ? MOTIVO_DESCARTE_LABEL[aviso.motivoDescarte] : '';
  }

  isOpen(aviso: AvisoClinico): boolean {
    return aviso.estado !== 'COMPLETADO' && aviso.estado !== 'DESCARTADA';
  }

  dueLabel(aviso: AvisoClinico): string {
    if (!this.isOpen(aviso) || aviso.estado === 'CITA_AGENDADA') {
      return this.shortDate(aviso.fechaObjetivo);
    }
    const days = this.daysFromToday(aviso.fechaObjetivo);
    if (days < -1) return `Vencido hace ${-days} días`;
    if (days === -1) return 'Vencido ayer';
    if (days === 0) return 'Para hoy';
    if (days === 1) return 'Para mañana';
    return days <= 14 ? `En ${days} días` : this.shortDate(aviso.fechaObjetivo);
  }

  isOverdue(aviso: AvisoClinico): boolean {
    return this.isOpen(aviso) && aviso.estado !== 'CITA_AGENDADA' && this.daysFromToday(aviso.fechaObjetivo) < 0;
  }

  attemptsLabel(aviso: AvisoClinico): string {
    if (!aviso.intentos) return 'Sin intentos de contacto';
    const who = aviso.ultimoUsuario ? ` · ${aviso.ultimoUsuario}` : '';
    return `${aviso.intentos} ${aviso.intentos === 1 ? 'intento' : 'intentos'}`
      + (aviso.ultimoIntento ? ` · último ${this.relativeDay(aviso.ultimoIntento)}` : '') + who;
  }

  primary(aviso: AvisoClinico): AccionPrincipal {
    if (!this.isOpen(aviso)) return 'reactivar';
    if (aviso.estado === 'CITA_AGENDADA') return 'hecho';
    return aviso.estado === 'CONTACTADO' ? 'cita' : 'llamar';
  }

  isBusy(id: number): boolean {
    return this.busyIds().has(id);
  }

  toggleDetail(id: number): void {
    this.expanded.update(current => {
      const next = new Set(current);
      if (!next.delete(id)) next.add(id);
      return next;
    });
  }

  toggleMenu(id: number, event: Event): void {
    event.stopPropagation();
    this.menuId.update(current => current === id ? null : id);
  }

  @HostListener('document:click')
  @HostListener('document:keydown.escape')
  closeMenu(): void {
    this.menuId.set(null);
  }

  // ---- acciones sobre un aviso --------------------------------------------------------

  startCall(aviso: AvisoClinico): void {
    this.menuId.set(null);
    this.callingId.set(aviso.id);
  }

  callResult(aviso: AvisoClinico, result: 'sin-respuesta' | 'contactado'): void {
    if (result === 'sin-respuesta') {
      this.run(aviso, this.service.marcarIntentado(aviso.id), 'No se pudo registrar el intento.', 'Intento registrado.');
    } else {
      this.run(aviso, this.service.cambiarEstado(aviso.id, 'CONTACTADO'),
        'No se pudo registrar el contacto.', 'Contacto registrado. Falta dar cita o marcarlo como hecho.');
    }
    this.callingId.set(null);
  }

  cita(aviso: AvisoClinico): void {
    this.menuId.set(null);
    void this.router.navigate(['/clinica/agenda'], {
      queryParams: { paciente: aviso.pacienteId, motivo: aviso.titulo, aviso: aviso.id }
    });
  }

  hecho(aviso: AvisoClinico): void {
    this.run(aviso, this.service.cambiarEstado(aviso.id, 'COMPLETADO'),
      'No se pudo marcar como hecho.', 'Aviso hecho. Lo encuentras en el archivo.');
  }

  reactivate(aviso: AvisoClinico): void {
    this.run(aviso, this.service.cambiarEstado(aviso.id, 'PENDIENTE'),
      'No se pudo reactivar el aviso.', 'Aviso reactivado.');
  }

  openPostpone(aviso: AvisoClinico): void {
    this.menuId.set(null);
    this.postponeDate.set('');
    this.postponeAviso.set(aviso);
  }

  postponeBy(days: number): void {
    const date = new Date();
    date.setDate(date.getDate() + days);
    this.postponeDate.set(this.toLocalIso(date));
    this.confirmPostpone();
  }

  confirmPostpone(): void {
    const aviso = this.postponeAviso();
    const date = this.postponeDate();
    if (!aviso || !date) return;
    this.run(aviso, this.service.posponer(aviso.id, date), 'No se pudo posponer el aviso.',
      `Aviso pospuesto al ${this.shortDate(date)}.`, () => this.postponeAviso.set(null));
  }

  openDiscard(aviso: AvisoClinico): void {
    this.menuId.set(null);
    this.discardReason.set('YA_REALIZADO');
    this.discardNote.set('');
    this.discardAviso.set(aviso);
  }

  confirmDiscard(): void {
    const aviso = this.discardAviso();
    if (!aviso) return;
    const baja = this.discardReason() === 'FALLECIMIENTO_BAJA';
    if (baja && !window.confirm(
      `Confirma de nuevo: ${aviso.nombrePaciente} se marcará como fallecido y se archivarán todos sus avisos.`)) {
      return;
    }
    this.run(aviso, this.service.descartar(aviso.id, this.discardReason(),
      this.discardNote().trim() || undefined, baja),
    'No se pudo descartar el aviso.', 'Aviso descartado.', () => this.discardAviso.set(null));
  }

  delete(aviso: AvisoClinico): void {
    this.menuId.set(null);
    const data: ConfirmDialogData = {
      title: 'Eliminar aviso',
      description: `Se borrará «${aviso.titulo}» de ${aviso.nombrePaciente}. Si solo ya no hace falta, mejor descártalo para que quede constancia.`,
      confirmLabel: 'Eliminar aviso',
      onConfirm: () => this.service.eliminar(aviso.id)
    };
    this.dialog.open<boolean, ConfirmDialogData, ConfirmDialogComponent>(ConfirmDialogComponent, {
      data, role: 'alertdialog', ariaLabelledBy: 'confirm-dialog-title',
      ariaDescribedBy: 'confirm-dialog-description', ariaModal: true,
      disableClose: true, hasBackdrop: true, backdropClass: 'clinic-confirm-backdrop'
    }).closed.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(result => {
      if (result === true) this.toast.success('Aviso eliminado.');
    });
  }

  async copyText(aviso: AvisoClinico): Promise<void> {
    this.menuId.set(null);
    const text = `Hola ${aviso.nombrePropietario}, le recordamos que ${aviso.nombrePaciente} tiene pendiente: `
      + `${aviso.titulo} (${this.shortDate(aviso.fechaObjetivo)}). Llámenos para dar cita.`;
    try {
      await navigator.clipboard.writeText(text);
      this.toast.success('Texto copiado.');
    } catch {
      this.toast.error('No se pudo copiar el texto.');
    }
  }

  mailto(aviso: AvisoClinico): string {
    return `mailto:${aviso.emailPropietario}?subject=${encodeURIComponent(aviso.titulo)}`;
  }

  // ---- crear / editar -----------------------------------------------------------------

  openCreate(): void {
    this.editError.set('');
    this.editForm.reset({ pacienteId: null, categoria: 'REVISION', titulo: '', fechaObjetivo: this.localDate(), detalleClinico: '' });
    this.selectedPatient.set(null);
    this.patientQuery.set('');
    this.patientResults.set([]);
    this.creating.set(true);
  }

  openEdit(aviso: AvisoClinico): void {
    this.menuId.set(null);
    this.editError.set('');
    this.editForm.reset({
      pacienteId: aviso.pacienteId, categoria: aviso.categoria, titulo: aviso.titulo,
      fechaObjetivo: aviso.fechaObjetivo, detalleClinico: aviso.detalleClinico ?? ''
    });
    this.selectedPatient.set({ id: aviso.pacienteId, label: `${aviso.nombrePaciente} · ${aviso.nombrePropietario}` });
    this.editingAviso.set(aviso);
  }

  closeEdit(): void {
    if (this.editSaving()) return;
    this.editingAviso.set(null);
    this.creating.set(false);
  }

  onPatientQuery(value: string): void {
    this.patientQuery.set(value);
    this.patientInput.next(value);
  }

  pickPatient(patient: PacienteClinica): void {
    this.selectedPatient.set({ id: patient.id, label: this.patientLabel(patient) });
    this.editForm.controls.pacienteId.setValue(patient.id);
    this.patientQuery.set('');
    this.patientResults.set([]);
  }

  clearPatient(): void {
    this.selectedPatient.set(null);
    this.editForm.controls.pacienteId.setValue(null);
  }

  patientLabel(patient: PacienteClinica): string {
    const owner = patient.propietario;
    return `${patient.nombre} · ${owner ? `${owner.nombre} ${owner.apellidos}`.trim() : 'sin tutor'}`;
  }

  saveEdit(): void {
    const aviso = this.editingAviso();
    if (!aviso && !this.creating()) return;
    this.editForm.markAllAsTouched();
    if (this.editForm.invalid) {
      this.editError.set(this.editForm.controls.pacienteId.invalid
        ? 'Elige la mascota del aviso.' : 'Indica un título (máximo 150 caracteres) y una fecha.');
      return;
    }
    const form = this.editForm.getRawValue();
    const request = {
      pacienteId: form.pacienteId!, categoria: form.categoria, titulo: form.titulo.trim(),
      fechaObjetivo: form.fechaObjetivo, detalleClinico: form.detalleClinico.trim() || undefined
    };
    this.editSaving.set(true);
    (aviso ? this.service.actualizar(aviso.id, request) : this.service.crear(request))
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: () => {
          this.editSaving.set(false);
          this.editingAviso.set(null);
          this.creating.set(false);
          this.toast.success(aviso ? 'Aviso actualizado.' : 'Aviso creado.');
        },
        error: error => {
          this.editSaving.set(false);
          this.editError.set(httpErrorMessage(error, 'No se pudo guardar el aviso.'));
        }
      });
  }

  // ---- carga ---------------------------------------------------------------------------

  /** Recarga lista y contadores sin vaciar la pantalla, para que no parpadee tras cada acción. */
  private refresh(showSkeleton = false): void {
    this.service.resumen().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: resumen => this.resumen.set(resumen),
      error: () => undefined
    });
    this.loadList(showSkeleton);
  }

  private loadList(showSkeleton = true): void {
    if (showSkeleton) this.loading.set(true);
    this.loadError.set('');
    this.service.find(this.view(), this.page(), this.size(),
      { search: this.search(), categoria: this.categoria() }
    ).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        // Si la última página se quedó vacía tras una acción, vuelve a la anterior.
        if (page.content.length === 0 && this.page() > 0) {
          this.page.set(this.page() - 1);
          this.loadList(false);
          return;
        }
        this.avisos.set(page.content);
        this.totalElements.set(page.totalElements);
        this.totalPages.set(page.totalPages);
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        this.loadError.set(httpErrorMessage(error, 'No se pudieron cargar los avisos.'));
      }
    });
  }

  private run(
    aviso: AvisoClinico, request: Observable<AvisoClinico>, fallback: string,
    success: string, after?: () => void
  ): void {
    if (this.isBusy(aviso.id)) return;
    this.actionError.set('');
    this.busyIds.update(current => new Set(current).add(aviso.id));
    request.pipe(
      finalize(() => this.busyIds.update(current => {
        const next = new Set(current);
        next.delete(aviso.id);
        return next;
      })),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: () => { after?.(); this.toast.success(success); },
      error: error => {
        after?.();
        this.actionError.set(httpErrorMessage(error, fallback));
      }
    });
  }

  private mostUrgent(resumen: AvisoResumen): VistaCola {
    return VISTAS.find(item => item.key !== 'ARCHIVO' && resumen[CAMPO_RESUMEN[item.key]] > 0)?.key ?? 'HOY';
  }

  private daysFromToday(iso: string): number {
    const [year, month, day] = iso.slice(0, 10).split('-').map(Number);
    const today = new Date();
    return Math.round((new Date(year, month - 1, day).getTime()
      - new Date(today.getFullYear(), today.getMonth(), today.getDate()).getTime()) / 86_400_000);
  }

  private relativeDay(iso: string): string {
    const days = this.daysFromToday(iso);
    if (days === 0) return 'hoy';
    if (days === -1) return 'ayer';
    return `hace ${-days} días`;
  }

  private shortDate(iso: string): string {
    const [year, month, day] = iso.slice(0, 10).split('-');
    return `${day}/${month}/${year}`;
  }

  private localDate(): string {
    return this.toLocalIso(new Date());
  }

  private toLocalIso(date: Date): string {
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }
}
