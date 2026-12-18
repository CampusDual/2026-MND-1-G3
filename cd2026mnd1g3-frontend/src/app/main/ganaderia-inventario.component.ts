import { A11yModule } from '@angular/cdk/a11y';
import { CommonModule } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, HostListener, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { LucidePencil, LucidePlus, LucideX } from '@lucide/angular';
import { forkJoin } from 'rxjs';
import { AuthService } from '../core/auth.service';
import { GanaderiaHudStateService } from '../core/ganaderia-hud-state.service';
import { httpErrorMessage } from '../core/http-error-message';
import {
  CategoriaPran, LivestockService, LoteStock, Medicamento, MovimientoInventario, TipoMovimiento
} from '../core/livestock.service';
import { ToastService } from '../core/toast.service';

/** Mismo plazo que usa el servidor para avisar de que un lote va a caducar. */
const DIAS_AVISO_CADUCIDAD = 30;

const ESPECIES: ReadonlyArray<{ value: string; label: string }> = [
  { value: 'VACUNO', label: 'Vacuno' },
  { value: 'OVINO', label: 'Ovino' },
  { value: 'CAPRINO', label: 'Caprino' },
  { value: 'AVICOLA', label: 'Gallinas' },
  { value: 'PORCINO', label: 'Porcino' },
  { value: 'VARIAS', label: 'Varias especies' }
];

const CATEGORIAS: ReadonlyArray<{ value: CategoriaPran; label: string }> = [
  { value: 'A', label: 'A · Evitar' },
  { value: 'B', label: 'B · Restringir' },
  { value: 'C', label: 'C · Precaución' },
  { value: 'D', label: 'D · Prudencia' }
];

const MOVIMIENTOS: Record<TipoMovimiento, string> = {
  ENTRADA_COMPRA: 'Entrada',
  SALIDA_GANADERIA: 'Uso en explotación',
  SALIDA_CLINICA: 'Uso en clínica',
  MERMA_CADUCIDAD: 'Baja por caducidad',
  AJUSTE_ANULACION: 'Ajuste'
};

type Filtro = 'todos' | 'bajo' | 'caducidad';
type Panel =
  | { kind: 'medicamento'; id: number | null }
  | { kind: 'entrada'; medicamentoId: number | null }
  | { kind: 'detalle'; id: number };

interface LoteVista extends LoteStock {
  dias: number;
  /** Texto relativo a hoy: «en 12 días», «caducó hace 3 días»… */
  cuando: string;
}

interface FilaInventario {
  medicamento: Medicamento;
  lotes: LoteVista[];
  /** Unidades en lotes que todavía no han caducado. */
  disponible: number;
  /** Unidades que siguen en lotes ya caducados: no deben usarse. */
  caducadas: number;
  /** Lote con existencias que caduca antes (puede ser uno ya caducado). */
  proximo: LoteVista | null;
  bajo: boolean;
}

/** Días desde hoy (0 = hoy) hasta una fecha «aaaa-mm-dd», sin depender de la zona horaria. */
function diasHasta(fecha: string): number {
  const hoy = new Date();
  hoy.setHours(0, 0, 0, 0);
  const [anio, mes, dia] = fecha.split('-').map(Number);
  return Math.round((new Date(anio, mes - 1, dia).getTime() - hoy.getTime()) / 86_400_000);
}

function cuando(dias: number): string {
  const n = Math.abs(dias);
  const unidad = n === 1 ? 'día' : 'días';
  if (dias < 0) { return `caducó hace ${n} ${unidad}`; }
  return dias === 0 ? 'caduca hoy' : `en ${n} ${unidad}`;
}

function sinAcentos(texto: string): string {
  return texto.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLowerCase();
}

function hoyIso(): string {
  const hoy = new Date();
  return `${hoy.getFullYear()}-${String(hoy.getMonth() + 1).padStart(2, '0')}-${String(hoy.getDate()).padStart(2, '0')}`;
}

/** Inventario de medicamentos de uso ganadero. Es independiente del inventario de la clínica. */
@Component({
  selector: 'app-ganaderia-inventario',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, ReactiveFormsModule, A11yModule, RouterLink, LucidePencil, LucidePlus, LucideX],
  templateUrl: './ganaderia-inventario.component.html',
  styleUrl: './ganaderia-inventario.component.scss'
})
export class GanaderiaInventarioComponent {
  private readonly livestock = inject(LivestockService);
  private readonly hud = inject(GanaderiaHudStateService);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly auth = inject(AuthService);

  readonly especies = ESPECIES;
  readonly categorias = CATEGORIAS;
  readonly hoy = hoyIso();

  readonly loading = signal(true);
  readonly error = signal('');
  readonly medicamentos = signal<Medicamento[]>([]);
  private readonly lotes = signal<LoteStock[]>([]);
  private readonly movimientos = signal<MovimientoInventario[]>([]);

  readonly filtro = signal<Filtro>('todos');
  readonly busqueda = this.fb.control('');
  private readonly textoBusqueda = toSignal(this.busqueda.valueChanges, { initialValue: '' });

  readonly panel = signal<Panel | null>(null);
  readonly saving = signal(false);
  readonly formError = signal('');
  /** Lote cuya baja por caducidad está pendiente de confirmar. */
  readonly bajaPendiente = signal<number | null>(null);

  /** Solo el personal de clínica da de alta y modifica; el resto del equipo consulta. */
  readonly canEdit = computed(() => {
    const roles = this.auth.user()?.roles ?? [];
    return roles.includes('ROLE_CLINIC_ADMIN') || roles.includes('ROLE_VETERINARIAN');
  });

  readonly medicamentoForm = this.fb.group({
    nombreComercial: ['', [Validators.required, Validators.maxLength(150)]],
    principioActivo: ['', [Validators.required, Validators.maxLength(150)]],
    especieDestino: ['VACUNO', Validators.required],
    categoriaPran: ['C' as CategoriaPran, Validators.required],
    diasRetiradaDefecto: [0, [Validators.required, Validators.min(0), Validators.max(365)]],
    stockMinimoAlerta: [0, [Validators.required, Validators.min(0)]]
  });

  readonly entradaForm = this.fb.group({
    // Los ids empiezan en 0: la ausencia de selección es null, nunca 0.
    medicamentoId: this.fb.control<number | null>(null, Validators.required),
    numeroLote: ['', [Validators.required, Validators.maxLength(80)]],
    fechaCaducidad: ['', Validators.required],
    proveedor: ['', Validators.maxLength(150)],
    cantidad: [1, [Validators.required, Validators.min(0.01)]]
  });
  private readonly entradaValores = toSignal(this.entradaForm.valueChanges, {
    initialValue: this.entradaForm.getRawValue()
  });

  /** Lote ya existente al que se sumaría la entrada que se está rellenando. */
  readonly loteExistente = computed(() => {
    const { medicamentoId, numeroLote } = this.entradaValores();
    const numero = (numeroLote ?? '').trim().toLowerCase();
    if (!numero) { return null; }
    return this.vistaLotes().find(l => l.medicamentoId === medicamentoId && l.numeroLote.toLowerCase() === numero) ?? null;
  });

  private readonly vistaLotes = computed<LoteVista[]>(() => this.lotes().map(lote => {
    const dias = diasHasta(lote.fechaCaducidad);
    return { ...lote, dias, cuando: cuando(dias) };
  }));

  readonly filas = computed<FilaInventario[]>(() => {
    const lotesPorMedicamento = new Map<number, LoteVista[]>();
    for (const lote of this.vistaLotes()) {
      lotesPorMedicamento.set(lote.medicamentoId, [...(lotesPorMedicamento.get(lote.medicamentoId) ?? []), lote]);
    }
    return this.medicamentos().map(medicamento => {
      const lotes = lotesPorMedicamento.get(medicamento.id) ?? [];
      const disponible = lotes.filter(l => l.dias >= 0).reduce((suma, l) => suma + l.stockActual, 0);
      const caducadas = lotes.filter(l => l.dias < 0).reduce((suma, l) => suma + l.stockActual, 0);
      // El servidor ya ordena los lotes por caducidad: el primero con existencias es el más urgente.
      const proximo = lotes.find(l => l.stockActual > 0) ?? null;
      return { medicamento, lotes, disponible, caducadas, proximo, bajo: disponible < medicamento.stockMinimoAlerta };
    });
  });

  readonly visibles = computed(() => {
    const texto = sinAcentos(this.textoBusqueda().trim());
    return this.filas().filter(fila => {
      if (texto && !sinAcentos(`${fila.medicamento.nombreComercial} ${fila.medicamento.principioActivo}`).includes(texto)) {
        return false;
      }
      switch (this.filtro()) {
        case 'bajo': return fila.bajo;
        case 'caducidad': return fila.caducadas > 0 || (fila.proximo !== null && fila.proximo.dias <= DIAS_AVISO_CADUCIDAD);
        default: return true;
      }
    });
  });

  readonly resumen = computed(() => {
    const conStock = this.vistaLotes().filter(l => l.stockActual > 0);
    return {
      bajos: this.filas().filter(f => f.bajo).length,
      porCaducar: conStock.filter(l => l.dias >= 0 && l.dias <= DIAS_AVISO_CADUCIDAD).length,
      caducados: conStock.filter(l => l.dias < 0).length
    };
  });

  /** Ficha abierta en el panel lateral (null si el panel es un formulario). */
  readonly detalle = computed(() => {
    const panel = this.panel();
    return panel?.kind === 'detalle' ? this.filas().find(f => f.medicamento.id === panel.id) ?? null : null;
  });

  /** Últimos movimientos de los lotes del medicamento abierto. */
  readonly historial = computed(() => {
    const fila = this.detalle();
    if (!fila) { return []; }
    const ids = new Set(fila.lotes.map(l => l.id));
    // shortcut: el servidor devuelve todos los movimientos de la clínica sin paginar; paginar si el historial crece.
    return this.movimientos().filter(m => ids.has(m.loteStockId)).slice(0, 8);
  });

  constructor() {
    this.hud.sectionLabel.set('Inventario');
    this.destroyRef.onDestroy(() => this.hud.sectionLabel.set(''));
    this.entradaForm.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => this.sincronizarFechaDelLote());
    this.load();
  }

  tipoMovimiento(tipo: TipoMovimiento): string { return MOVIMIENTOS[tipo]; }
  esEspecieConocida(codigo: string): boolean { return ESPECIES.some(e => e.value === codigo); }
  especie(codigo: string): string { return ESPECIES.find(e => e.value === codigo)?.label ?? codigo; }

  setFiltro(filtro: Filtro): void { this.filtro.set(filtro); }

  load(): void {
    this.loading.set(true);
    this.error.set('');
    this.traerTodo().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: datos => { this.aplicar(datos); this.loading.set(false); },
      error: err => {
        this.error.set(httpErrorMessage(err, 'No se pudo cargar el inventario. Inténtalo de nuevo.'));
        this.loading.set(false);
      }
    });
  }

  openDetalle(id: number): void {
    this.bajaPendiente.set(null);
    this.formError.set('');
    this.panel.set({ kind: 'detalle', id });
  }

  openMedicamento(id: number | null): void {
    const existente = this.medicamentos().find(m => m.id === id);
    this.medicamentoForm.reset({
      nombreComercial: existente?.nombreComercial ?? '',
      principioActivo: existente?.principioActivo ?? '',
      especieDestino: existente?.especieDestino ?? 'VACUNO',
      categoriaPran: existente?.categoriaPran ?? 'C',
      diasRetiradaDefecto: existente?.diasRetiradaDefecto ?? 0,
      stockMinimoAlerta: existente?.stockMinimoAlerta ?? 0
    });
    this.formError.set('');
    this.panel.set({ kind: 'medicamento', id });
  }

  openEntrada(medicamentoId: number | null): void {
    this.entradaForm.reset({
      medicamentoId, numeroLote: '', fechaCaducidad: '', proveedor: '', cantidad: 1
    });
    this.entradaForm.controls.fechaCaducidad.enable({ emitEvent: false });
    this.formError.set('');
    this.panel.set({ kind: 'entrada', medicamentoId });
  }

  /** Atrás desde un formulario: vuelve a la ficha si venía de ella; si no, cierra el panel. */
  cancelar(): void {
    const panel = this.panel();
    const id = panel?.kind === 'medicamento' ? panel.id : panel?.kind === 'entrada' ? panel.medicamentoId : null;
    if (id !== null && id !== undefined && this.filas().some(f => f.medicamento.id === id)) {
      this.openDetalle(id);
    } else {
      this.close();
    }
  }

  @HostListener('document:keydown.escape')
  close(): void {
    this.panel.set(null);
    this.bajaPendiente.set(null);
  }

  saveMedicamento(): void {
    const panel = this.panel();
    if (panel?.kind !== 'medicamento' || this.saving()) { return; }
    if (this.medicamentoForm.invalid) {
      this.medicamentoForm.markAllAsTouched();
      return;
    }
    const request = this.medicamentoForm.getRawValue();
    const operacion = panel.id === null
      ? this.livestock.crearMedicamento(request)
      : this.livestock.actualizarMedicamento(panel.id, request);
    this.saving.set(true);
    this.formError.set('');
    operacion.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: guardado => {
        this.saving.set(false);
        this.toast.success(panel.id === null ? 'Medicamento dado de alta.' : 'Medicamento actualizado.');
        this.refrescar(() => this.openDetalle(guardado.id));
      },
      error: err => {
        this.saving.set(false);
        this.formError.set(httpErrorMessage(err, 'No se pudo guardar el medicamento.'));
      }
    });
  }

  saveEntrada(): void {
    if (this.panel()?.kind !== 'entrada' || this.saving()) { return; }
    if (this.entradaForm.invalid) {
      this.entradaForm.markAllAsTouched();
      return;
    }
    const valores = this.entradaForm.getRawValue();
    if (valores.medicamentoId === null) { return; }
    this.saving.set(true);
    this.formError.set('');
    this.livestock.registrarEntrada({ ...valores, medicamentoId: valores.medicamentoId, numeroLote: valores.numeroLote.trim() })
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: lote => {
          this.saving.set(false);
          this.toast.success(`Entrada registrada en el lote ${lote.numeroLote}: ${lote.stockActual} unidades en total.`);
          this.refrescar(() => this.openDetalle(lote.medicamentoId));
        },
        error: err => {
          this.saving.set(false);
          this.formError.set(httpErrorMessage(err, 'No se pudo registrar la entrada.'));
        }
      });
  }

  /** Da de baja lo que queda de un lote caducado; el movimiento queda en el historial. */
  confirmarBaja(lote: LoteVista): void {
    if (this.saving()) { return; }
    this.saving.set(true);
    this.formError.set('');
    this.livestock.registrarMovimiento({ loteStockId: lote.id, cantidad: lote.stockActual, tipo: 'MERMA_CADUCIDAD' })
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: () => {
          this.saving.set(false);
          this.bajaPendiente.set(null);
          this.toast.success(`Lote ${lote.numeroLote} dado de baja por caducidad.`);
          this.refrescar();
        },
        error: err => {
          this.saving.set(false);
          this.formError.set(httpErrorMessage(err, 'No se pudo dar de baja el lote.'));
        }
      });
  }

  private refrescar(despues?: () => void): void {
    this.traerTodo().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: datos => { this.aplicar(datos); despues?.(); },
      error: err => this.error.set(httpErrorMessage(err, 'Se guardó, pero no se pudo actualizar la lista. Recarga la página.'))
    });
  }

  private traerTodo() {
    return forkJoin({
      medicamentos: this.livestock.medicamentos(),
      lotes: this.livestock.lotes(),
      movimientos: this.livestock.movimientos()
    });
  }

  private aplicar(datos: { medicamentos: Medicamento[]; lotes: LoteStock[]; movimientos: MovimientoInventario[] }): void {
    this.medicamentos.set([...datos.medicamentos].sort((a, b) => a.nombreComercial.localeCompare(b.nombreComercial, 'es')));
    this.lotes.set(datos.lotes);
    this.movimientos.set(datos.movimientos);
  }

  /** Si el lote escrito ya existe, su caducidad no se puede cambiar: se copia y se bloquea el campo. */
  private sincronizarFechaDelLote(): void {
    const fecha = this.entradaForm.controls.fechaCaducidad;
    const existente = this.loteExistente();
    if (existente) {
      if (fecha.enabled) { fecha.disable({ emitEvent: false }); }
      if (fecha.value !== existente.fechaCaducidad) { fecha.setValue(existente.fechaCaducidad, { emitEvent: false }); }
    } else if (fecha.disabled) {
      fecha.enable({ emitEvent: false });
    }
  }
}
