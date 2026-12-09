import { ChangeDetectionStrategy, Component, EventEmitter, Input, Output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Medication, MedicationLine } from '../../core/medication.models';

@Component({
  selector: 'app-medication-lines',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule],
  templateUrl: './medication-lines.component.html',
  styleUrl: './medication-lines.component.scss'
})
export class MedicationLinesComponent {
  @Input() lines: MedicationLine[] = [];
  @Input() showPrice = false;
  @Output() readonly linesChange = new EventEmitter<MedicationLine[]>();

  add(medication: Medication): void {
    const existing = this.lines.find(line => line.medicationId === medication.id);
    this.linesChange.emit(existing
      ? this.lines.map(line => line.medicationId === medication.id
        ? { ...line, qty: line.qty + 1 } : line)
      : [...this.lines, {
        medicationId: medication.id, name: medication.name, unit: medication.unit,
        qty: 1, price: medication.price, stock: medication.stock
      }]);
  }

  updateQuantity(index: number, value: string): void {
    const qty = this.parse(value);
    if (qty === null || qty <= 0) return;
    this.linesChange.emit(this.lines.map((line, position) =>
      position === index ? { ...line, qty } : line));
  }

  updateQuantityEvent(index: number, event: Event): void {
    if (event.target instanceof HTMLInputElement) {
      this.updateQuantity(index, event.target.value);
    }
  }

  updatePrice(index: number, value: string): void {
    const price = value.trim() === '' ? null : this.parse(value);
    if (value.trim() !== '' && (price === null || price < 0)) return;
    this.linesChange.emit(this.lines.map((line, position) =>
      position === index ? { ...line, price } : line));
  }

  updatePriceEvent(index: number, event: Event): void {
    if (event.target instanceof HTMLInputElement) this.updatePrice(index, event.target.value);
  }

  remove(index: number): void {
    this.linesChange.emit(this.lines.filter((_line, position) => position !== index));
  }

  lowStock(line: MedicationLine): boolean {
    return line.stock !== null && line.stock - line.qty < 0;
  }

  private parse(value: string): number | null {
    if (!/^\d+(?:[.,]\d{1,2})?$/.test(value.trim())) return null;
    const result = Number(value.trim().replace(',', '.'));
    return Number.isFinite(result) ? result : null;
  }
}
