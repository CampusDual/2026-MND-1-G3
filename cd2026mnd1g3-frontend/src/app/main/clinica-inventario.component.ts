import { DOCUMENT, CommonModule } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Dialog } from '@angular/cdk/dialog';
import { FormsModule } from '@angular/forms';
import { map } from 'rxjs';
import { httpErrorMessage } from '../core/http-error-message';
import { Medication, MedicationState, MedicationUnit, StockMovement } from '../core/medication.models';
import { MedicationService } from '../core/medication.service';
import { ToastService } from '../core/toast.service';
import { ConfirmDialogComponent, ConfirmDialogData } from '../shared/confirm-dialog/confirm-dialog.component';
import { MedicationPickerComponent } from '../shared/medication-picker/medication-picker.component';
import { LucideChevronDown, LucideChevronRight, LucidePackage, LucideUndo2 } from '@lucide/angular';

type InventoryFilter = 'ALL' | 'low' | 'out' | 'incomplete';
type EditableField = 'name' | 'unit' | 'stock' | 'minStock' | 'price';

/** Gestión del catálogo clínico de medicamentos y sus movimientos de stock. */
@Component({
  selector: 'app-clinica-inventario',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    CommonModule, FormsModule, MedicationPickerComponent,
    LucideChevronDown, LucideChevronRight, LucidePackage, LucideUndo2
  ],
  templateUrl: './clinica-inventario.component.html',
  styleUrl: './clinica-inventario.component.scss'
})
export class ClinicaInventarioComponent {
  private readonly service = inject(MedicationService);
  private readonly toast = inject(ToastService);
  private readonly dialog = inject(Dialog);
  private readonly destroyRef = inject(DestroyRef);
  private readonly document = inject(DOCUMENT);

  readonly loading = signal(false);
  readonly error = signal('');
  readonly search = signal('');
  readonly filter = signal<InventoryFilter>('ALL');
  readonly expandedId = signal<number | null>(null);
  readonly movements = signal<StockMovement[]>([]);
  readonly movementLoading = signal(false);
  readonly busy = signal(false);
  readonly entryQty = signal('1');
  readonly mergeTargetId = signal<number | null>(null);
  readonly editing = signal<{ id: number; field: EditableField } | null>(null);
  readonly editValue = signal('');
  readonly validationError = signal('');
  readonly units: MedicationUnit[] = ['ud', 'comprimido', 'ml', 'frasco', 'ampolla', 'sobre'];
  readonly medications = this.service.medications;

  readonly filtered = computed(() => {
    const term = this.normalize(this.search());
    const currentFilter = this.filter();
    return this.medications().filter(medication => {
      const matchesTerm = !term || this.normalize(medication.name).includes(term);
      const matchesFilter = currentFilter === 'ALL'
        || (currentFilter === 'incomplete' ? medication.price === null : medication.state === currentFilter);
      return matchesTerm && matchesFilter;
    });
  });
  readonly counts = computed(() => ({
    total: this.medications().length,
    low: this.medications().filter(item => item.state === 'low').length,
    out: this.medications().filter(item => item.state === 'out').length,
    incomplete: this.medications().filter(item => item.price === null).length
  }));

  constructor() {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.error.set('');
    this.service.load(true).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.loading.set(false),
      error: error => {
        this.loading.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo cargar el inventario.'));
      }
    });
  }

  chooseMedication(medication: Medication): void {
    this.expandedId.set(medication.id);
    this.loadMovements(medication.id);
    requestAnimationFrame(() => this.document.getElementById(`medication-${medication.id}`)
      ?.scrollIntoView({ behavior: 'smooth', block: 'center' }));
  }

  toggleDetails(medication: Medication): void {
    if (this.expandedId() === medication.id) {
      this.expandedId.set(null);
      return;
    }
    this.expandedId.set(medication.id);
    this.mergeTargetId.set(null);
    this.loadMovements(medication.id);
  }

  startEdit(medication: Medication, field: EditableField): void {
    const value = medication[field];
    this.editing.set({ id: medication.id, field });
    this.editValue.set(value === null ? '' : String(value));
    this.validationError.set('');
  }

  saveEdit(medication: Medication): void {
    const current = this.editing();
    if (!current || current.id !== medication.id || this.busy()) return;
    const { field } = current;
    const raw = this.editValue().trim();
    let patch: Partial<Pick<Medication, EditableField>>;
    if (field === 'name') {
      if (!raw) return this.rejectEdit('El nombre es obligatorio.');
      patch = { name: raw };
    } else if (field === 'unit') {
      const unit = this.units.find(item => item === raw);
      if (!unit) return this.rejectEdit('Selecciona una unidad válida.');
      patch = { unit };
    } else {
      if (!raw) {
        if (field === 'stock') patch = { stock: null };
        else if (field === 'minStock') patch = { minStock: null };
        else patch = { price: null };
      } else {
        const number = this.parseNumber(raw);
        if (number === null) return this.rejectEdit('Escribe un número, p. ej. 12,5.');
        if (field !== 'stock' && number < 0) return this.rejectEdit('El valor debe ser igual o mayor que cero.');
        if (field === 'stock') patch = { stock: number };
        else if (field === 'minStock') patch = { minStock: number };
        else patch = { price: number };
      }
    }
    this.busy.set(true);
    this.service.update(medication.id, patch).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.busy.set(false);
        this.editing.set(null);
        this.toast.success('Medicamento actualizado.');
      },
      error: error => {
        this.busy.set(false);
        this.editing.set(null);
        this.editValue.set('');
        this.rejectEdit(httpErrorMessage(error, 'No se pudo guardar el cambio.'));
        this.toast.error(httpErrorMessage(error, 'No se pudo guardar el cambio.'));
      }
    });
  }

  cancelEdit(): void {
    this.editing.set(null);
    this.validationError.set('');
  }

  receive(medication: Medication): void {
    const qty = this.parseNumber(this.entryQty());
    if (qty === null || qty <= 0) {
      this.validationError.set('La cantidad debe ser mayor que cero.');
      return;
    }
    this.busy.set(true);
    this.validationError.set('');
    this.service.receive(medication.id, qty).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.busy.set(false);
        this.entryQty.set('1');
        this.toast.success('Entrada de stock registrada.');
        this.loadMovements(medication.id);
      },
      error: error => {
        this.busy.set(false);
        this.toast.error(httpErrorMessage(error, 'No se pudo registrar la entrada.'));
      }
    });
  }

  undo(movement: StockMovement): void {
    this.busy.set(true);
    this.service.undoMovement(movement).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.busy.set(false);
        this.toast.success('Movimiento deshecho.');
        this.loadMovements(movement.medicationId);
      },
      error: error => {
        this.busy.set(false);
        this.toast.error(httpErrorMessage(error, 'No se pudo deshacer el movimiento.'));
      }
    });
  }

  merge(medication: Medication): void {
    const targetId = this.mergeTargetId();
    if (!targetId || targetId === medication.id) return;
    const target = this.medications().find(item => item.id === targetId);
    if (!target) return;
    const data: ConfirmDialogData = {
      title: 'Fusionar medicamentos',
      description: `${medication.name} desaparecerá; su stock e historial pasarán a ${target.name}.`,
      confirmLabel: 'Fusionar',
      onConfirm: () => this.service.merge(medication.id, target.id).pipe(map(() => undefined))
    };
    this.dialog.open<boolean, ConfirmDialogData, ConfirmDialogComponent>(ConfirmDialogComponent, {
      data, role: 'alertdialog', ariaLabelledBy: 'confirm-dialog-title',
      ariaDescribedBy: 'confirm-dialog-description', ariaModal: true,
      disableClose: true, hasBackdrop: true, backdropClass: 'clinic-confirm-backdrop'
    }).closed.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(result => {
      if (result === true) {
        this.expandedId.set(null);
        this.toast.success('Medicamentos fusionados.');
      }
    });
  }

  isEditing(medication: Medication, field: EditableField): boolean {
    const current = this.editing();
    return current?.id === medication.id && current.field === field;
  }

  stateLabel(state: MedicationState): string {
    const labels: Record<MedicationState, string> = {
      untracked: 'Sin controlar', out: 'Sin stock', low: 'Bajo mínimo', ok: 'Correcto'
    };
    return labels[state];
  }

  movementLabel(movement: StockMovement): string {
    if (movement.reason === 'IN') return 'Entrada';
    if (movement.reason === 'USE') return movement.patientName ? `Uso · ${movement.patientName}` : 'Uso';
    return 'Ajuste';
  }

  formatDelta(value: number): string {
    return `${value > 0 ? '+' : ''}${new Intl.NumberFormat('es-ES', { maximumFractionDigits: 2 }).format(value)}`;
  }

  private loadMovements(medicationId: number): void {
    this.movementLoading.set(true);
    this.service.movements(medicationId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: items => {
        this.movements.set(items);
        this.movementLoading.set(false);
      },
      error: error => {
        this.movementLoading.set(false);
        this.toast.error(httpErrorMessage(error, 'No se pudieron cargar los movimientos.'));
      }
    });
  }

  private rejectEdit(message: string): void {
    this.validationError.set(message);
  }

  private parseNumber(value: string): number | null {
    if (!/^-?\d+(?:[.,]\d{1,2})?$/.test(value.trim())) return null;
    const parsed = Number(value.trim().replace(',', '.'));
    return Number.isFinite(parsed) ? parsed : null;
  }

  private normalize(value: string): string {
    return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '')
      .toLocaleLowerCase('es').replace(/\s+/g, ' ').trim();
  }
}
