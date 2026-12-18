import { A11yModule } from '@angular/cdk/a11y';
import { ChangeDetectionStrategy, Component, DestroyRef, HostListener, Injector, afterNextRender, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { LucideDownload, LucidePlus, LucideX } from '@lucide/angular';
import { FormsModule, NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { Subject, combineLatest, debounceTime, distinctUntilChanged, map, tap } from 'rxjs';
import { GanaderiaHierarchyService } from '../core/ganaderia-hierarchy.service';
import {
  GanaderiaAnimal,
  GanaderiaAnimalPage,
  GanaderiaGroup,
  GanaderiaGroupType,
  GanaderiaEstadoSanitario,
  GanaderiaRetirada,
  MotivoBaja,
  speciesLabel
} from '../core/ganaderia-hierarchy.models';
import { OpcionesClasificacion } from '../core/ganaderia-hierarchy.models';
import { GanaderiaHudStateService } from '../core/ganaderia-hud-state.service';
import {
  AnimalHealthStatus,
  AlertaSistema,
  LivestockService,
  LoteStock,
  Medicamento,
  ProtocolEvent,
  ProtocolEventType
} from '../core/livestock.service';
import { AlertService } from '../core/alert.service';
import { ToastService } from '../core/toast.service';
import { httpErrorMessage } from '../core/http-error-message';

type FarmTab = 'animales' | 'protocolos' | 'retiradas' | 'alertas';

const HEALTH_STATUSES: AnimalHealthStatus[] = [
  'SANO', 'EN_TRATAMIENTO', 'EN_RETIRADA_MEDICAMENTO', 'ENFERMO', 'CUARENTENA'
];

const ESTADO_LABELS: Record<string, string> = {
  SANO: 'Sano',
  EN_TRATAMIENTO: 'En tratamiento',
  EN_RETIRADA_MEDICAMENTO: 'En retirada de medicamento',
  ENFERMO: 'Enfermo',
  CUARENTENA: 'En cuarentena'
};

const ALERT_TYPE_LABELS: Record<string, string> = {
  RECORDATORIO_CICLICO: 'Recordatorio',
  FIN_RETIRADA_MEDICAMENTO: 'Fin de retirada',
  URGENCIA_ANIMAL_ENFERMO: 'Urgencia',
  STOCK_BAJO: 'Stock bajo',
  LOTE_POR_CADUCAR: 'Lote por caducar',
  LOTE_CADUCADO: 'Lote caducado',
  PARTE_GANADERO: 'Aviso del ganadero',
  MENSAJE_VETERINARIO: 'Mensaje enviado'
};

const EVENT_TYPE_LABELS: Record<string, string> = {
  VACUNACION: 'Vacunación',
  TRATAMIENTO_MEDICO: 'Tratamiento médico',
  PARTO: 'Parto',
  REVISION_PERIODICA: 'Revisión periódica',
  // Tipos antiguos que todavía llegan de datos previos.
  REVISION: 'Revisión',
  TRATAMIENTO: 'Tratamiento',
  SANEAMIENTO: 'Saneamiento'
};

/** Clase visual del estado sanitario: del color depende la lectura rápida de la tabla. */
const ESTADO_CLASSES: Record<string, string> = {
  SANO: 'ok',
  EN_TRATAMIENTO: 'treatment',
  EN_RETIRADA_MEDICAMENTO: 'withdrawal',
  ENFERMO: 'sick',
  CUARENTENA: 'quarantine'
};

const ROLE_LABELS: Record<string, string> = {
  VETERINARIAN: 'veterinario',
  FARM_MANAGER: 'responsable de granja',
  CLINIC_ADMIN: 'administración'
};

const PROTOCOL_STATUS_LABELS: Record<string, string> = {
  PROGRAMADO: 'Programado',
  APLICADO: 'Aplicado',
  PENDIENTE_REVISION: 'Pendiente de revisión',
  VENCIDO: 'Vencido'
};

/** Fecha de hoy en la zona del usuario (toISOString da la de UTC y falla de madrugada). */
function todayLocal(): string {
  const now = new Date();
  return new Date(now.getTime() - now.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
}

function foldText(value: string): string {
  return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase('es');
}

/** Une listas sin repetir valores que solo difieren en mayúsculas o tildes. */
function mergeChoices(...lists: string[][]): string[] {
  const seen = new Set<string>();
  return lists.flat().filter(value => {
    const key = foldText(value);
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });
}

function normalizeMedicationName(value: string): string {
  return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase('es');
}

/** Espacio aislado de explotacion y listado paginado del grupo seleccionado. */
import { EntradasPendientesComponent } from './entradas-pendientes.component';

import { Dialog } from '@angular/cdk/dialog';
import { ConfirmDialogComponent } from '../shared/confirm-dialog/confirm-dialog.component';

@Component({
  selector: 'app-ganaderia-explotacion',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, FormsModule, ReactiveFormsModule, A11yModule, LucideDownload, LucidePlus, LucideX, EntradasPendientesComponent],
  templateUrl: './ganaderia-explotacion.component.html',
  styleUrl: './ganaderia-explotacion.component.scss'
})
export class GanaderiaExplotacionComponent {
  private readonly route = inject(ActivatedRoute);
  private readonly service = inject(GanaderiaHierarchyService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);
  private readonly router = inject(Router);
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly hud = inject(GanaderiaHudStateService);
  private readonly livestock = inject(LivestockService);
  private readonly alertService = inject(AlertService);
  private readonly toast = inject(ToastService);
  private readonly dialog = inject(Dialog);
  private readonly searchChanges = new Subject<string>();

  readonly farmId = signal(0);
  readonly farmName = signal('');
  readonly farmHeads = signal<number | null>(null);
  readonly farmMeta = signal('');
  readonly speciesLabel = speciesLabel;
  readonly tab = signal<FarmTab>('animales');
  readonly groupType = signal<GanaderiaGroupType>('SUBTIPO');
  readonly groups = signal<GanaderiaGroup[]>([]);
  readonly selectedGroup = signal<GanaderiaGroup | null>(null);
  readonly animals = signal<GanaderiaAnimal[]>([]);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly totalElements = signal(0);
  readonly totalPages = signal(0);
  readonly search = signal('');
  readonly selectedIds = this.hud.selectedIds;
  readonly selectedAnimal = signal<GanaderiaAnimal | null>(null);
  readonly loading = signal(false);
  readonly error = signal('');
  readonly addDrawerOpen = signal(false);
  readonly opciones = signal<OpcionesClasificacion>({
    subtipos: ['Sin clasificar'],
    ubicaciones: ['Sin ubicación'],
    subtiposRecomendados: ['Ordeño', 'Recría', 'Terneros', 'Secas', 'Cebo', 'Madres', 'Transición'],
    ubicacionesRecomendadas: ['Nave 1', 'Nave 2', 'Corral A', 'Parcela norte', 'Enfermería']
  });
  readonly subtypeChoices = computed(() =>
    mergeChoices(this.opciones().subtiposRecomendados, this.opciones().subtipos));
  readonly locationChoices = computed(() =>
    mergeChoices(this.opciones().ubicacionesRecomendadas, this.opciones().ubicaciones));
  /** En el alta no hace falta «Sin clasificar»: es lo que queda al no elegir nada. */
  readonly addSubtypeChoices = computed(() => this.subtypeChoices().filter(value => value !== 'Sin clasificar'));
  readonly addLocationChoices = computed(() => this.locationChoices().filter(value => value !== 'Sin ubicación'));
  readonly farmActiveAlerts = signal(0);
  readonly farmPendingActions = signal(0);
  readonly bulkFinRetirada = signal('');
  readonly subtypeAction = signal('');
  readonly locationAction = signal('');
  readonly bulkHealthStatus = signal<GanaderiaEstadoSanitario>('SANO');
  readonly bulkProtocolType = signal<'VACUNACION' | 'REVISION_PERIODICA'>('VACUNACION');
  readonly bulkProtocolTitle = signal('');
  /** El formulario de protocolo se aplica a los animales seleccionados en vez de a uno o a toda la explotación. */
  readonly aplicarASeleccion = signal(false);
  readonly modoSeleccion = computed(() => this.aplicarASeleccion() && this.selectedIds().length > 0);
  readonly totalBloque = computed(() => (this.protocolQuantity() ?? 0) * this.selectedIds().length);
  readonly protocolTitle = signal('');
  readonly protocolType = signal<ProtocolEventType>('VACUNACION');
  readonly protocolDate = signal(todayLocal());
  readonly protocolMedicationId = signal<number | null>(null);
  readonly protocolMedicationMode = signal<'none' | 'catalog' | 'manual'>('none');
  readonly protocolMedicationName = signal('');
  readonly protocolMedicationSuggested = signal(false);
  readonly protocolLotId = signal<number | null>(null);
  readonly protocolQuantity = signal<number | null>(null);
  readonly protocolWithdrawalDays = signal<number | null>(null);
  readonly protocolNextCycleDays = signal<number | null>(0);
  readonly protocolAnimalId = signal<number | null>(null);
  readonly protocolAnimalSearch = signal('');
  readonly protocolAnimalMatch = signal<GanaderiaAnimal | null>(null);
  readonly protocols = signal<ProtocolEvent[]>([]);
  /** Pendiente = programado o vencido: lo que cuenta el indicador «Actuaciones pendientes» de la cabecera. El filtro vive en la URL (?filtro=pendientes). */
  readonly protocolFilter = signal<'todos' | 'pendientes'>('todos');
  readonly pendingProtocols = computed(() => this.protocols().filter(protocol => protocol.status === 'PROGRAMADO' || protocol.status === 'VENCIDO'));
  readonly visibleProtocols = computed(() => this.protocolFilter() === 'pendientes' ? this.pendingProtocols() : this.protocols());
  readonly medications = signal<Medicamento[]>([]);
  readonly lots = signal<LoteStock[]>([]);
  readonly retiradas = signal<GanaderiaRetirada[]>([]);
  private farmReady = false;
  readonly alerts = signal<AlertaSistema[]>([]);
  readonly selectedHealthStatus = signal<AnimalHealthStatus>('SANO');
  readonly statusNotes = signal('');
  readonly farmAlerts = computed(() => this.alerts().filter(alert => alert.explotacionId === this.farmId()));
  // «Activas» son las sin leer cuya fecha ya llegó (las que cuenta el indicador de la cabecera); las futuras son «programadas».
  readonly activeFarmAlerts = computed(() => this.farmAlerts().filter(alert => !alert.leida && this.isDue(alert)
    && alert.tipoAlerta !== 'MENSAJE_VETERINARIO' && !alert.anulada));
  readonly scheduledFarmAlerts = computed(() => this.farmAlerts().filter(alert => !alert.leida && !alert.anulada && !this.isDue(alert)));
  readonly alertFilter = signal<'activas' | 'programadas' | 'todas'>('activas');
  readonly visibleAlerts = computed(() => {
    switch (this.alertFilter()) {
      case 'activas': return this.activeFarmAlerts();
      case 'programadas': return this.scheduledFarmAlerts();
      default: return this.farmAlerts();
    }
  });
  readonly healthStatuses = HEALTH_STATUSES;
  private medicationCatalogLoaded = false;
  private medicationSuggestionPending = true;

  readonly addForm = this.fb.group({
    crotal: ['', [Validators.required, Validators.maxLength(40)]],
    nombre: ['', Validators.maxLength(100)],
    subtipo: this.fb.control(''),
    ubicacion: this.fb.control(''),
    subtipoPersonalizado: this.fb.control(''),
    ubicacionPersonalizada: this.fb.control(''),
    estadoSanitario: this.fb.control<GanaderiaEstadoSanitario>('SANO'),
    cabezas: this.fb.control(1, [Validators.required, Validators.min(1)])
  });
  readonly editSubtipo = signal('');
  readonly editUbicacion = signal('');

  constructor() {
    this.hud.activeFarmId.set(this.farmId());
    this.hud.selectedIds.set([]);
    this.applyProtocolMedicationSuggestion();
    this.alertService.alerts.pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(alerts => this.alerts.set(alerts));
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(params => {
      const tab = params.get('tab');
      if (tab === 'animales' || tab === 'protocolos' || tab === 'retiradas' || tab === 'alertas') {
        this.tab.set(tab);
      } else {
        this.tab.set('animales');
      }
      this.protocolFilter.set(params.get('filtro') === 'pendientes' ? 'pendientes' : 'todos');
      // En móvil el historial queda bajo el formulario: se acerca a la vista para que el rastro no quede fuera de pantalla.
      // shortcut: si la explotación aún está cargando al llegar por URL directa, el desplazamiento se queda corto; no se reintenta.
      if (this.tab() === 'protocolos' && this.protocolFilter() === 'pendientes') {
        afterNextRender(() => document.getElementById('historial-protocolos')?.scrollIntoView({ block: 'nearest' }), { injector: this.injector });
      }
      if (this.tab() === 'retiradas' && this.farmReady) this.loadRetiradas();
    });
    const type = this.route.snapshot.queryParamMap.get('type');
    if (type === 'UBICACION' || type === 'ESTADO_SANITARIO' || type === 'SUBTIPO') {
      this.groupType.set(type);
    }
    const initialPage = Number(this.route.snapshot.queryParamMap.get('page') ?? '0');
    this.page.set(Number.isFinite(initialPage) && initialPage >= 0 ? initialPage : 0);
    this.search.set(this.route.snapshot.queryParamMap.get('search') ?? '');
    const groupId = this.route.snapshot.queryParamMap.get('group');
    if (groupId) {
      this.selectedGroup.set({
        groupId,
        label: groupId,
        heads: 0,
        percentage: 0,
        activeAlerts: 0,
        pendingActions: 0
      });
    }
    this.searchChanges.pipe(
      debounceTime(300),
      distinctUntilChanged(),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(search => {
      this.page.set(0);
      void this.router.navigate([], {
        relativeTo: this.route,
        queryParams: { search: search || null, page: 0 },
        queryParamsHandling: 'merge'
      });
      this.loadAnimals();
    });
    const routeFarmParam$ = this.route.parent
      ? combineLatest([this.route.paramMap, this.route.parent.paramMap]).pipe(
        map(([params, parentParams]) =>
          params.get('farmId')
          ?? params.get('explotacionId')
          ?? parentParams.get('farmId')
          ?? parentParams.get('explotacionId'))
      )
      : this.route.paramMap.pipe(
        map(params => params.get('farmId') ?? params.get('explotacionId'))
      );
    routeFarmParam$.pipe(
      distinctUntilChanged(),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(rawFarmId => {
      if (rawFarmId === null || rawFarmId.trim() === '') return;
      if (!/^\d+$/.test(rawFarmId)) {
        this.error.set('La explotación indicada no es válida.');
        this.loading.set(false);
        return;
      }
      const farmId = Number(rawFarmId);
      if (!Number.isSafeInteger(farmId) || farmId < 0) {
        this.error.set('La explotación indicada no es válida.');
        this.loading.set(false);
        return;
      }

      this.error.set('');
      this.loading.set(true);
      if (farmId !== this.farmId()) {
        this.farmId.set(farmId);
        this.farmName.set('');
        this.farmMeta.set('');
        this.hud.activeFarmName.set('');
        this.farmHeads.set(null);
        this.hud.activeFarmId.set(farmId);
        this.hud.selectedIds.set([]);
        this.selectedGroup.set(null);
      }
      this.loadGroups(this.route.snapshot.queryParamMap.get('group'));
      this.loadOptions();
      this.loadFarmName();
      this.loadProtocols();
      this.loadInventory();
      this.farmReady = true;
      if (this.tab() === 'retiradas') this.loadRetiradas();
    });
  }

  private loadFarmName(): void {
    this.livestock.farmById(this.farmId()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: farm => {
        this.farmName.set(farm.name);
        this.hud.activeFarmName.set(farm.name);
        this.farmMeta.set([farm.regaCode, speciesLabel(farm.mainSpecies), farm.managerName ? `Responsable: ${farm.managerName}` : '']
          .filter(Boolean).join(' · '));
      },
      error: () => this.error.set('No se pudo cargar la explotación.')
    });
  }

  setTab(tab: FarmTab): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { tab, filtro: null },
      queryParamsHandling: 'merge'
    });
  }

  /** De la cifra «Actuaciones pendientes» a las filas que la componen. */
  verPendientes(): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { tab: 'protocolos', filtro: 'pendientes' },
      queryParamsHandling: 'merge'
    });
  }

  setProtocolFilter(filter: 'todos' | 'pendientes'): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { filtro: filter === 'pendientes' ? filter : null },
      queryParamsHandling: 'merge'
    });
  }

  onAnimalSearch(search: string): void {
    this.search.set(search);
    this.searchChanges.next(search);
  }

  searchProtocolAnimal(): void {
    const crotal = this.protocolAnimalSearch().trim();
    if (!crotal) return;
    this.service.findByCrotal(this.farmId(), crotal).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: animal => {
        this.protocolAnimalMatch.set(animal);
        this.protocolAnimalId.set(animal.id);
        this.error.set('');
      },
      error: () => {
        this.protocolAnimalMatch.set(null);
        this.protocolAnimalId.set(null);
        this.error.set('No se encontró ese crotal en esta explotación.');
      }
    });
  }

  stockOfLot(lotId: number): number {
    return this.lots().find(lot => lot.id === lotId)?.stockActual ?? 0;
  }

  /** El servidor los manda ordenados por caducidad; aquí solo se quitan los vacíos y los caducados. */
  availableLots(): LoteStock[] {
    const today = todayLocal();
    return this.lots().filter(lot =>
      (this.protocolMedicationId() === null || lot.medicamentoId === this.protocolMedicationId())
      && lot.stockActual > 0 && lot.fechaCaducidad >= today);
  }

  clearProtocolAnimal(): void {
    this.protocolAnimalId.set(null);
    this.protocolAnimalMatch.set(null);
    this.protocolAnimalSearch.set('');
  }

  /** Libro de tratamientos: las retiradas en curso, listas para abrir en una hoja de cálculo. */
  exportRetiradasCsv(): void {
    const header = ['Crotal', 'Nombre', 'Subtipo', 'Ubicación', 'Medicamento', 'Lote', 'Protocolo',
      'Inicio', 'Fin de retirada', 'Días restantes'];
    // Una celda que empieza por = + - @ se ejecutaría como fórmula al abrirla: se neutraliza con una comilla.
    const cell = (value: string | number | undefined): string => {
      const text = String(value ?? '');
      return `"${(/^[=+\-@\t\r]/.test(text) ? `'${text}` : text).replace(/"/g, '""')}"`;
    };
    const rows = this.retiradas().map(item => [item.crotal, item.nombre, item.subtipo, item.ubicacion,
      item.medicamento ?? 'Sin protocolo (cambio manual)', item.lote, item.protocolo, item.fechaInicio,
      item.fechaFin ?? 'Sin fecha de fin', item.diasRestantes]);
    const csv = '\ufeff' + [header, ...rows].map(row => row.map(cell).join(';')).join('\r\n');
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = `retiradas-${this.farmName().replace(/[^\p{L}\p{N}]+/gu, '-')}-${todayLocal()}.csv`;
    link.click();
    URL.revokeObjectURL(url);
  }

  setProtocolType(eventType: ProtocolEventType): void {
    this.protocolType.set(eventType);
    this.protocolMedicationSuggested.set(false);
    this.medicationSuggestionPending = true;
    this.applyProtocolMedicationSuggestion();
  }

  /** Propone la retirada habitual del medicamento, sin pisar lo que la persona ya haya escrito. */
  private proponerRetirada(medication: Medicamento | undefined): void {
    if (medication && medication.diasRetiradaDefecto > 0 && !this.protocolWithdrawalDays()) {
      this.protocolWithdrawalDays.set(medication.diasRetiradaDefecto);
    }
  }

  /** El servidor ordena los lotes por caducidad: se propone el que caduca antes, que es el que toca gastar primero. */
  private proponerLote(): void {
    this.protocolLotId.set(this.availableLots()[0]?.id ?? null);
  }

  onMedicationChange(medicationId: number | null | 'manual'): void {
    const previousMode = this.protocolMedicationMode();
    this.medicationSuggestionPending = false;
    this.protocolMedicationSuggested.set(false);
    this.protocolLotId.set(null);
    this.protocolQuantity.set(null);
    if (medicationId === 'manual') {
      this.protocolMedicationId.set(null);
      this.protocolMedicationMode.set('manual');
      if (previousMode !== 'manual' || !this.protocolMedicationName().trim()) {
        this.protocolMedicationName.set(this.protocolMedicationSuggestionName() ?? '');
      }
      return;
    }
    this.protocolMedicationId.set(medicationId);
    if (medicationId === null) {
      this.protocolMedicationMode.set('none');
      this.protocolMedicationName.set('');
      return;
    }
    this.protocolMedicationMode.set('catalog');
    this.proponerRetirada(this.medications().find(item => item.id === medicationId));
    this.proponerLote();
    const medication = this.medications().find(item => item.id === medicationId);
    this.protocolMedicationName.set(medication?.nombreComercial ?? '');
  }

  onManualMedicationInput(name: string): void {
    this.protocolMedicationName.set(name);
    this.medicationSuggestionPending = false;
    this.protocolMedicationSuggested.set(false);
  }

  private protocolMedicationSuggestionName(): string | null {
    switch (this.protocolType()) {
      case 'PARTO':
        return 'Oxitocina';
      case 'VACUNACION':
        return 'Vacuna polivalente clostridial';
      case 'TRATAMIENTO_MEDICO':
        return 'Amoxicilina';
      case 'REVISION_PERIODICA':
        return null;
    }
  }

  protocolTypeLabel(): string {
    switch (this.protocolType()) {
      case 'PARTO':
        return 'Parto';
      case 'VACUNACION':
        return 'Vacunación';
      case 'TRATAMIENTO_MEDICO':
        return 'Tratamiento médico';
      case 'REVISION_PERIODICA':
        return 'Revisión periódica';
    }
  }

  private applyProtocolMedicationSuggestion(): void {
    const suggestedName = this.protocolMedicationSuggestionName();
    this.protocolLotId.set(null);
    this.protocolQuantity.set(null);
    this.protocolMedicationId.set(null);
    this.protocolMedicationSuggested.set(suggestedName !== null);
    if (suggestedName === null) {
      this.protocolMedicationMode.set('none');
      this.protocolMedicationName.set('');
      this.medicationSuggestionPending = false;
      return;
    }

    const medications = this.medications();
    let medication: Medicamento | undefined;
    if (this.protocolType() === 'VACUNACION') {
      medication = medications.find(item => {
        const catalogName = normalizeMedicationName(`${item.nombreComercial} ${item.principioActivo}`);
        return ['vacun', 'clostrid', 'polivalente'].some(term => catalogName.includes(term));
      });
    } else {
      const terms = this.protocolType() === 'PARTO'
        ? ['oxitocina', 'gluconato calcico']
        : ['amoxicilina', 'oxitetraciclina'];
      medication = terms.map(term => medications.find(item =>
        normalizeMedicationName(`${item.nombreComercial} ${item.principioActivo}`).includes(term)))
        .find((match): match is Medicamento => match !== undefined);
    }

    if (medication) {
      this.protocolMedicationId.set(medication.id);
      this.protocolMedicationMode.set('catalog');
      this.protocolMedicationName.set(medication.nombreComercial);
      this.proponerRetirada(medication);
      this.proponerLote();
    } else {
      this.protocolMedicationMode.set('manual');
      this.protocolMedicationName.set(suggestedName);
    }
    this.medicationSuggestionPending = !this.medicationCatalogLoaded;
  }

  createProtocol(): void {
    const title = this.protocolTitle().trim();
    const medicationId = this.protocolMedicationId();
    const lotId = this.protocolLotId();
    const quantity = this.protocolQuantity();
    const withdrawalDays = this.protocolWithdrawalDays();
    if (!title) {
      this.error.set('El título del protocolo es obligatorio.');
      return;
    }
    if ((withdrawalDays !== null && withdrawalDays < 0)
      || (this.protocolNextCycleDays() !== null && (this.protocolNextCycleDays() ?? 0) < 0)) {
      this.error.set('Los días de retirada y del próximo ciclo no pueden ser negativos.');
      return;
    }
    if (medicationId !== null
      && (lotId === null || quantity === null || quantity <= 0 || withdrawalDays === null || withdrawalDays < 0)) {
      this.error.set('Con medicamento, selecciona lote, cantidad válida y días de retirada.');
      return;
    }
    const enBloque = this.modoSeleccion();
    if (medicationId !== null && lotId !== null && quantity !== null
      && (enBloque ? this.totalBloque() : quantity) > this.stockOfLot(lotId)) {
      this.error.set(enBloque
        ? `El bloque necesita ${this.totalBloque()} u. (${this.selectedIds().length} × ${quantity}) y el lote tiene ${this.stockOfLot(lotId)}.`
        : 'La cantidad supera el stock disponible del lote.');
      return;
    }
    const medication = medicationId === null
      ? this.protocolMedicationMode() === 'manual' ? this.protocolMedicationName().trim() : ''
      : this.medications().find(item => item.id === medicationId)?.nombreComercial ?? '';
    this.error.set('');
    if (enBloque) {
      this.service.aplicarProtocoloMasivo(this.farmId(), {
        animalIds: this.selectedIds(),
        eventType: this.protocolType(),
        title,
        applicationDate: this.protocolDate(),
        withdrawalDays: withdrawalDays ?? 0,
        nextCycleDays: this.protocolNextCycleDays() ?? 0,
        medication: medication || undefined,
        loteStockId: medicationId === null ? undefined : lotId ?? undefined,
        cantidadPorAnimal: medicationId === null ? undefined : quantity ?? undefined
      }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: count => this.protocoloRegistrado(`Protocolo registrado en ${count} animales.`),
        error: (error: unknown) => this.error.set(
          httpErrorMessage(error, 'No se pudo registrar el protocolo del bloque ni descontar el stock.'))
      });
      return;
    }
    const protocol: ProtocolEvent = {
      eventType: this.protocolType(),
      title,
      medication: medication || undefined,
      applicationDate: this.protocolDate(),
      withdrawalDays: withdrawalDays ?? 0,
      nextCycleDays: this.protocolNextCycleDays() ?? 0,
      status: 'PROGRAMADO',
      farmId: this.farmId(),
      animalId: this.protocolAnimalId() ?? undefined,
      loteStockId: medicationId === null ? undefined : lotId ?? undefined,
      cantidadUsada: medicationId === null ? undefined : quantity ?? undefined
    };
    this.livestock.createProtocol(protocol).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.protocoloRegistrado('Protocolo registrado correctamente.'),
      error: (error: unknown) => this.error.set(
        httpErrorMessage(error, 'No se pudo registrar el protocolo ni descontar el stock.'))
    });
  }

  private protocoloRegistrado(mensaje: string): void {
    this.protocolTitle.set('');
    this.protocolMedicationId.set(null);
    this.protocolMedicationMode.set('none');
    this.protocolMedicationName.set('');
    this.protocolMedicationSuggested.set(false);
    this.protocolLotId.set(null);
    this.protocolQuantity.set(null);
    this.protocolWithdrawalDays.set(null);
    this.protocolNextCycleDays.set(0);
    this.protocolAnimalId.set(null);
    this.protocolAnimalSearch.set('');
    this.protocolAnimalMatch.set(null);
    this.aplicarASeleccion.set(false);
    this.medicationSuggestionPending = true;
    this.applyProtocolMedicationSuggestion();
    this.toast.success(mensaje);
    this.refreshAfterMutation();
  }

  /** Desde la barra de selección: lleva a los animales marcados al formulario completo (medicamento, lote, retirada). */
  usarSeleccionEnProtocolo(): void {
    this.aplicarASeleccion.set(true);
    this.setTab('protocolos');
  }

  applyQuickProtocol(): void {
    const ids = this.selectedIds();
    const title = this.bulkProtocolTitle().trim();
    if (ids.length === 0 || !title) {
      this.error.set('Selecciona animales y escribe el título del protocolo.');
      return;
    }
    this.service.aplicarProtocoloMasivo(this.farmId(), {
      animalIds: ids,
      eventType: this.bulkProtocolType(),
      title,
      applicationDate: todayLocal(),
      withdrawalDays: 0
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: count => {
        this.toast.success(`Actuación aplicada a ${count} animales.`);
        this.bulkProtocolTitle.set('');
        this.refreshAfterMutation();
      },
      error: (error: unknown) => this.error.set(
        httpErrorMessage(error, 'No se pudo aplicar la vacunación o revisión.'))
    });
  }

  openAddDrawer(): void {
    this.addDrawerOpen.set(true);
  }

  @HostListener('document:keydown.escape')
  closeOverlays(): void {
    if (this.addDrawerOpen()) this.closeAddDrawer();
    else if (this.selectedAnimal()) this.closeDetail();
  }

  closeAddDrawer(): void {
    this.addDrawerOpen.set(false);
  }

  saveAnimal(addAnother = false): void {
    if (this.addForm.invalid) {
      this.addForm.markAllAsTouched();
      this.error.set('Completa el crotal y un número válido de cabezas.');
      return;
    }
    const value = this.addForm.getRawValue();
    this.service.altaAnimal(this.farmId(), {
      crotal: value.crotal.trim().toUpperCase(),
      nombre: value.nombre.trim() || undefined,
      subtipo: value.subtipoPersonalizado.trim()
        || value.subtipo || undefined,
      ubicacion: value.ubicacionPersonalizada.trim()
        || value.ubicacion || undefined,
      estadoSanitario: value.estadoSanitario,
      cabezas: value.cabezas
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.toast.success('Animal o lote registrado correctamente.');
        this.refreshAfterMutation();
        if (addAnother) {
          this.addForm.reset({
            crotal: '',
            nombre: '',
            subtipo: value.subtipo,
            ubicacion: value.ubicacion,
            estadoSanitario: value.estadoSanitario,
            cabezas: value.cabezas
          });
        } else {
          this.closeAddDrawer();
        }
      },
      error: (error: unknown) => this.error.set(
        httpErrorMessage(error, 'No se pudo registrar el animal o lote.'))
    });
  }

  aplicarSubtipoMasivo(): void {
    const ids = this.selectedIds();
    if (!ids.length || !this.subtypeAction()) return;
    this.service.clasificarAnimales(this.farmId(), {
      animalIds: ids,
      subtipo: this.subtypeAction()
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.toast.success(`Subtipo aplicado a ${ids.length} animales.`);
        this.refreshAfterMutation();
      },
      error: () => this.error.set('No se pudo aplicar el subtipo.')
    });
  }

  aplicarUbicacionMasiva(): void {
    const ids = this.selectedIds();
    if (!ids.length || !this.locationAction()) return;
    this.service.clasificarAnimales(this.farmId(), {
      animalIds: ids,
      ubicacion: this.locationAction()
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.toast.success(`Ubicación aplicada a ${ids.length} animales.`);
        this.refreshAfterMutation();
      },
      error: () => this.error.set('No se pudo aplicar la ubicación.')
    });
  }

  deseleccionar(): void {
    this.hud.selectedIds.set([]);
  }

  aplicarEstadoMasivo(): void {
    const ids = this.selectedIds();
    if (!ids.length) return;
    const finRetirada = this.bulkHealthStatus() === 'EN_RETIRADA_MEDICAMENTO' && this.bulkFinRetirada()
      ? this.bulkFinRetirada() : undefined;
    this.service.aplicarEstadoMasivo(this.farmId(), {
      animalIds: ids,
      estadoSanitario: this.bulkHealthStatus(),
      fechaFinRetirada: finRetirada
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: count => {
        this.toast.success(`Estado aplicado a ${count} animales.`);
        this.bulkFinRetirada.set('');
        this.refreshAfterMutation();
      },
      error: (error: unknown) => this.error.set(
        httpErrorMessage(error, 'No se pudo aplicar el estado sanitario.'))
    });
  }

  clasificarIndividual(animal: GanaderiaAnimal): void {
    this.service.clasificarAnimales(this.farmId(), {
      animalIds: [animal.id],
      subtipo: this.editSubtipo().trim() || undefined,
      ubicacion: this.editUbicacion().trim() || undefined
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.toast.success('Clasificación individual actualizada.');
        this.refreshAfterMutation();
      },
      error: () => this.error.set('No se pudo actualizar la clasificación.')
    });
  }

  updateAnimalStatus(animal: GanaderiaAnimal): void {
    this.livestock.updateAnimalStatus(animal.id, this.selectedHealthStatus(), this.statusNotes())
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: () => {
          this.toast.success('Estado sanitario actualizado.');
          this.statusNotes.set('');
          this.selectedAnimal.update(current => current
            ? { ...current, estadoSanitario: this.selectedHealthStatus(), healthStatus: this.selectedHealthStatus() }
            : current);
          this.refreshAfterMutation();
        },
        error: () => this.error.set('No se pudo actualizar el estado sanitario del animal.')
      });
  }

  markProtocolApplied(protocol: ProtocolEvent): void {
    if (protocol.id === undefined) return;
    this.livestock.applyProtocol(protocol.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.toast.success('Protocolo marcado como aplicado.');
        this.refreshAfterMutation();
      },
      error: (error: unknown) => this.error.set(httpErrorMessage(error, 'No se pudo marcar el protocolo como aplicado.'))
    });
  }

  private isDue(alert: AlertaSistema): boolean {
    return new Date(alert.fechaProgramada).getTime() <= Date.now();
  }

  estadoClass(state?: string): string {
    return state ? ESTADO_CLASSES[state] ?? 'ok' : 'ok';
  }

  eventTypeLabel(type: string): string {
    return EVENT_TYPE_LABELS[type] ?? type;
  }

  /** Quedan dos días o menos: se resalta para que no se pase por alto el fin de la retirada. */
  retiradaCercana(item: GanaderiaRetirada): boolean {
    return item.diasRestantes !== undefined && item.diasRestantes !== null && item.diasRestantes <= 2;
  }

  estadoLabel(state?: string): string {
    return state ? ESTADO_LABELS[state] ?? state : 'Sin estado';
  }

  alertTypeLabel(type: string): string {
    return ALERT_TYPE_LABELS[type] ?? type;
  }

  roleLabel(role: string): string {
    return ROLE_LABELS[role] ?? role;
  }

  protocolStatusLabel(status?: string): string {
    return status ? PROTOCOL_STATUS_LABELS[status] ?? status : '—';
  }

  sendMessage(input: HTMLTextAreaElement): void {
    const text = input.value.trim();
    if (!text) return;
    this.livestock.sendFarmMessage(this.farmId(), text).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => input.value = '',
      error: () => this.error.set('No se pudo enviar el mensaje.')
    });
  }

  annul(alert: AlertaSistema): void {
    this.dialog.open(ConfirmDialogComponent, {
      data: {
        title: '¿Anular el mensaje?',
        description: 'El ganadero lo seguirá viendo, marcado como anulado.',
        confirmLabel: 'Anular',
        onConfirm: () => this.livestock.annulMessage(alert.id).pipe(
          tap(() => this.alertService.setInitialAlerts([{ ...alert, anulada: true, anulable: false }])))
      }
    });
  }

  markAlertRead(alert: AlertaSistema): void {
    this.livestock.markAlertRead(alert.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => this.alertService.setInitialAlerts([updated]),
      error: () => this.error.set('No se pudo marcar la alerta como leída.')
    });
  }

  private loadOptions(): void {
    this.service.findOpcionesClasificacion(this.farmId()).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: opciones => this.opciones.set(opciones),
      error: () => this.error.set('No se pudieron cargar las opciones de clasificación.')
    });
  }

  private refreshAfterMutation(): void {
    this.hud.selectedIds.set([]);
    this.loadGroups(this.selectedGroup()?.groupId ?? null);
    this.loadOptions();
    this.loadProtocols();
    this.loadInventory();
  }

  setGroupType(type: GanaderiaGroupType): void {
    this.groupType.set(type);
    this.selectedGroup.set(null);
    this.animals.set([]);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { type, group: null, page: 0, search: null },
      queryParamsHandling: 'merge'
    });
    this.page.set(0);
    this.search.set('');
    this.hud.selectedIds.set([]);
    this.loadGroups(null);
  }

  selectGroup(group: GanaderiaGroup): void {
    this.selectedGroup.set(group);
    this.page.set(0);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { type: this.groupType(), group: group.groupId, page: 0, search: this.search() || null },
      queryParamsHandling: 'merge'
    });
    this.loadAnimals();
  }

  loadAnimals(): void {
    const group = this.selectedGroup();
    if (!group) return;
    this.loading.set(true);
    this.error.set('');
    this.service.findAnimals(
      this.farmId(), group.groupId, this.groupType(),
      this.search(), this.page(), this.size(), 'earTag,asc'
    ).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (page: GanaderiaAnimalPage) => {
        this.animals.set(page.content);
        this.totalElements.set(page.totalElements);
        this.totalPages.set(page.totalPages);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.error.set('No se pudo cargar el grupo seleccionado.');
      }
    });
  }

  setPage(page: number): void {
    if (page < 0 || (this.totalPages() > 0 && page >= this.totalPages())) return;
    this.page.set(page);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { page, search: this.search() || null },
      queryParamsHandling: 'merge'
    });
    this.loadAnimals();
  }

  toggleSelected(animalId: number): void {
    this.hud.selectedIds.update(ids =>
      ids.includes(animalId)
        ? ids.filter(id => id !== animalId)
        : [...ids, animalId]);
  }

  openDetail(animal: GanaderiaAnimal): void {
    this.selectedAnimal.set(animal);
    this.editSubtipo.set(animal.subtipo ?? '');
    this.editUbicacion.set(animal.ubicacion ?? '');
    this.selectedHealthStatus.set(animal.estadoSanitario ?? 'SANO');
    this.statusNotes.set(animal.notas ?? '');
  }

  closeDetail(): void {
    this.selectedAnimal.set(null);
    this.bajaAbierta.set(false);
    this.bajaError.set('');
  }

  readonly motivosBaja: { value: MotivoBaja; label: string }[] = [
    { value: 'MUERTE', label: 'Muerte' },
    { value: 'VENTA', label: 'Venta' },
    { value: 'SACRIFICIO', label: 'Sacrificio' },
    { value: 'TRASLADO', label: 'Traslado a otra explotación' }
  ];
  readonly bajaAbierta = signal(false);
  readonly bajaMotivo = signal<MotivoBaja>('MUERTE');
  readonly bajaFecha = signal(todayLocal());
  readonly bajaError = signal('');
  readonly bajaCabezas = signal<number | null>(null);
  readonly hoy = todayLocal();

  abrirBaja(): void {
    this.bajaMotivo.set('MUERTE');
    this.bajaFecha.set(todayLocal());
    this.bajaError.set('');
    this.bajaCabezas.set(null);
    this.bajaAbierta.set(true);
  }

  darDeBaja(animal: GanaderiaAnimal): void {
    this.bajaError.set('');
    this.service.darDeBaja(this.farmId(), animal.id, { motivo: this.bajaMotivo(), fecha: this.bajaFecha(), cabezas: this.bajaCabezas() })
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: () => {
          this.toast.success(`Baja registrada: ${animal.earTag}.`);
          this.closeDetail();
          this.refreshAfterMutation();
        },
        // El mensaje del servidor explica la causa (p. ej. venta durante una retirada) y se queda dentro del panel.
        error: (error: unknown) => this.bajaError.set(httpErrorMessage(error, 'No se pudo registrar la baja.'))
      });
  }

  retry(): void {
    this.error.set('');
    if (this.tab() === 'protocolos') {
      this.loadProtocols();
      this.loadInventory();
    } else if (this.tab() === 'retiradas') {
      this.loadRetiradas();
    } else if (this.tab() === 'alertas') {
      this.livestock.alerts().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: alerts => this.alertService.setInitialAlerts(alerts),
        error: () => this.error.set('No se pudieron cargar las alertas.')
      });
    } else if (this.selectedGroup()) {
      this.loadAnimals();
    } else {
      this.loadGroups(null);
    }
  }

  private loadGroups(preferredGroupId: string | null = null): void {
    this.loading.set(true);
    this.error.set('');
    this.service.findGroups(this.farmId(), this.groupType()).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: groups => {
        this.groups.set(groups);
        this.loading.set(false);
        const sum = groups.reduce((total, group) => total + group.heads, 0);
        this.farmHeads.set(sum);
        // Alertas y pendientes son de la explotación y vienen repetidos en cada grupo: no se suman.
        this.farmActiveAlerts.set(groups[0]?.activeAlerts ?? 0);
        this.farmPendingActions.set(groups[0]?.pendingActions ?? 0);
        const selected = preferredGroupId
          ? groups.find(group => group.groupId === preferredGroupId)
          : undefined;
        this.selectedGroup.set(selected ?? null);
        if (selected) this.loadAnimals();
      },
      error: () => {
        this.loading.set(false);
        this.error.set('No se pudieron cargar los grupos de la explotación.');
      }
    });
  }

  private loadProtocols(): void {
    this.livestock.protocols(this.farmId()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: protocols => this.protocols.set(protocols),
      error: () => this.error.set('No se pudo cargar el historial de protocolos.')
    });
  }

  private loadInventory(): void {
    this.livestock.medicamentos().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: medications => {
        this.medications.set(medications);
        this.medicationCatalogLoaded = true;
        if (this.medicationSuggestionPending) this.applyProtocolMedicationSuggestion();
      },
      error: () => this.error.set('No se pudo cargar el catálogo de medicamentos.')
    });
    this.livestock.lotes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: lots => this.lots.set(lots),
      error: () => this.error.set('No se pudieron cargar los lotes de inventario.')
    });
  }

  private loadRetiradas(): void {
    this.service.retiradas(this.farmId()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: retiradas => this.retiradas.set(retiradas),
      error: (error: unknown) => this.error.set(httpErrorMessage(error, 'No se pudo cargar el informe de retiradas.'))
    });
  }
}
