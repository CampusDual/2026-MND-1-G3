import { ChangeDetectionStrategy, Component, DestroyRef, EventEmitter, Output, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { Medication } from '../../core/medication.models';
import { MedicationService } from '../../core/medication.service';
import { ToastService } from '../../core/toast.service';
import { httpErrorMessage } from '../../core/http-error-message';

@Component({
  selector: 'app-medication-picker',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule],
  templateUrl: './medication-picker.component.html',
  styleUrl: './medication-picker.component.scss'
})
export class MedicationPickerComponent {
  private readonly service = inject(MedicationService);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);
  @Output() readonly picked = new EventEmitter<Medication>();
  readonly query = signal('');
  readonly open = signal(false);
  readonly activeIndex = signal(0);
  readonly creating = signal(false);
  readonly results = computed(() => {
    const words = this.normalize(this.query()).split(' ').filter(Boolean);
    return this.service.medications().filter(item => {
      const name = this.normalize(item.name);
      return words.every(word => name.includes(word));
    }).slice(0, 8);
  });
  readonly exactMatch = computed(() => this.service.medications()
    .some(item => this.normalize(item.name) === this.normalize(this.query())));
  readonly canCreate = computed(() => this.query().trim().length > 0 && !this.exactMatch());

  onFocus(): void {
    this.open.set(true);
    this.service.load().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      error: error => this.toast.error(httpErrorMessage(error, 'No se pudo cargar el inventario; puedes añadir el medicamento.'))
    });
  }

  onInput(value: string): void {
    this.query.set(value);
    this.activeIndex.set(0);
    this.open.set(true);
  }

  onInputEvent(event: Event): void {
    if (event.target instanceof HTMLInputElement) this.onInput(event.target.value);
  }

  onKeydown(event: KeyboardEvent): void {
    if (event.key === 'Escape') {
      event.preventDefault();
      this.open.set(false);
      return;
    }
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      const optionCount = this.results().length + (this.canCreate() ? 1 : 0);
      if (optionCount > 0) this.activeIndex.update(index => Math.min(index + 1, optionCount - 1));
      return;
    }
    if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.activeIndex.update(index => Math.max(0, index - 1));
      return;
    }
    if (event.key === 'Enter') {
      event.preventDefault();
      const index = this.activeIndex();
      const medication = this.results()[index];
      if (medication) this.select(medication);
      else if (index === this.results().length && this.canCreate()) this.create();
    }
  }

  select(medication: Medication): void {
    this.picked.emit(medication);
    this.query.set('');
    this.open.set(false);
  }

  create(): void {
    const name = this.query().trim();
    if (!name || this.creating()) return;
    this.creating.set(true);
    this.service.create(name).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => {
        this.creating.set(false);
        this.select(result.medication);
        this.toast.success(result.existed
          ? 'Ya estaba en el inventario'
          : 'Añadido · complétalo cuando puedas');
      },
      error: error => {
        this.creating.set(false);
        this.toast.error(httpErrorMessage(error, 'No se pudo añadir el medicamento.'));
      }
    });
  }

  private normalize(value: string): string {
    return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '')
      .toLocaleLowerCase('es').replace(/\s+/g, ' ').trim();
  }
}
