import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { Medication } from '../../core/medication.models';
import { MedicationService } from '../../core/medication.service';
import { ToastService } from '../../core/toast.service';
import { MedicationPickerComponent } from './medication-picker.component';

describe('MedicationPickerComponent', () => {
  let fixture: ComponentFixture<MedicationPickerComponent>;
  let medications: ReturnType<typeof signal<Medication[]>>;

  beforeEach(() => {
    medications = signal<Medication[]>([{
      id: 1, name: 'Meloxicám', unit: 'comprimido', stock: 5,
      minStock: 2, price: null, state: 'ok'
    }]);
    const medicationService: Pick<MedicationService, 'medications' | 'load' | 'create'> = {
      medications,
      load: () => of(medications()),
      create: jasmine.createSpy('create').and.returnValue(of({
        medication: medications()[0], existed: true
      }))
    };
    TestBed.configureTestingModule({
      imports: [MedicationPickerComponent],
      providers: [
        { provide: MedicationService, useValue: medicationService },
        { provide: ToastService, useValue: { success: jasmine.createSpy(), error: jasmine.createSpy() } }
      ]
    });
    fixture = TestBed.createComponent(MedicationPickerComponent);
  });

  it('matches accents and case without offering to add an exact match', () => {
    const component = fixture.componentInstance;
    component.onInput('MELOXICAM');
    expect(component.results().map(item => item.id)).toEqual([1]);
    expect(component.exactMatch()).toBeTrue();
    expect(component.canCreate()).toBeFalse();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('Añadir');
  });

  it('offers creation when there is no normalized exact match', () => {
    const component = fixture.componentInstance;
    component.onInput('Meloxicam oral');
    expect(component.exactMatch()).toBeFalse();
    expect(component.canCreate()).toBeTrue();
  });
});
