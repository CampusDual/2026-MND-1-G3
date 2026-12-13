import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { PropietarioClinica } from '../../core/clinica-paciente.models';
import { ClinicaRecordsService } from '../../core/clinica-records.service';
import { httpErrorMessage } from '../../core/http-error-message';
import { ToastService } from '../../core/toast.service';

/** Botón y formulario para corregir los datos de contacto del tutor. */
@Component({
  selector: 'app-owner-editor',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule],
  templateUrl: './owner-editor.component.html',
  styleUrl: './owner-editor.component.scss'
})
export class OwnerEditorComponent {
  readonly owner = input.required<PropietarioClinica>();
  readonly saved = output<PropietarioClinica>();

  private readonly service = inject(ClinicaRecordsService);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);

  readonly open = signal(false);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly form = new FormGroup({
    nombre: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    apellidos: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    telefono: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    dniNif: new FormControl('', { nonNullable: true, validators: [Validators.pattern(/^\s*([A-Za-z0-9]{6,20})?\s*$/)] }),
    email: new FormControl('', { nonNullable: true, validators: [Validators.email] })
  });

  edit(): void {
    const owner = this.owner();
    this.form.reset({
      nombre: owner.nombre, apellidos: owner.apellidos, telefono: owner.telefono,
      dniNif: owner.dniNif ?? '', email: owner.email ?? ''
    });
    this.error.set('');
    this.open.set(true);
  }

  save(): void {
    const value = this.form.getRawValue();
    let telefono = value.telefono.replace(/[\s-]/g, '');
    if (/^[6-9]\d{8}$/.test(telefono)) telefono = `+34${telefono}`;
    if (this.form.invalid || !/^\+[1-9]\d{7,14}$/.test(telefono)) {
      this.error.set('Revisa nombre, apellidos, teléfono (con prefijo si no es español) y email.');
      return;
    }
    this.saving.set(true);
    this.service.updateOwner(this.owner().id, { ...value, telefono, email: value.email || undefined })
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: owner => {
          this.saving.set(false);
          this.open.set(false);
          this.saved.emit(owner);
          this.toast.success('Datos del tutor actualizados.');
        },
        error: error => {
          this.saving.set(false);
          this.error.set(httpErrorMessage(error, 'No se pudieron guardar los datos del tutor.'));
        }
      });
  }
}
