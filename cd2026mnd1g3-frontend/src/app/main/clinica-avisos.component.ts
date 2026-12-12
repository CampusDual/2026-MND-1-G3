import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Dialog } from '@angular/cdk/dialog';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { AvisoClinicoService } from '../core/aviso-clinico.service';
import { httpErrorMessage } from '../core/http-error-message';
import { ClinicaPacienteService } from '../core/clinica-paciente.service';
import { PacienteClinica } from '../core/clinica-paciente.models';
import { ToastService } from '../core/toast.service';
import { ConfirmDialogComponent, ConfirmDialogData } from '../shared/confirm-dialog/confirm-dialog.component';
import { Observable, finalize } from 'rxjs';
import {
  AvisoClinico,
  EstadoAvisoClinico,
  MotivoDescarteAviso
} from '../core/aviso-clinico.models';

interface AvisoOwnerGroup {
  propietarioId: number;
  nombrePropietario: string;
  telefonoPropietario?: string;
  emailPropietario?: string;
  avisos: AvisoClinico[];
}

/** Avisos clínicos manuales por tutor y mascota. */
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
  private readonly destroyRef = inject(DestroyRef);

  readonly loading = signal(false);
  readonly loadError = signal('');
  readonly actionError = signal('');
  readonly avisos = signal<AvisoClinico[]>([]);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly totalElements = signal(0);
  readonly totalPages = signal(0);
  readonly grouped = signal(true);
  readonly expandedClinicalDetails = signal<Set<number>>(new Set<number>());
  readonly discardAvisoId = signal<number | null>(null);
  readonly discardReason = signal<MotivoDescarteAviso>('OTRO');
  readonly discardNote = signal('');
  readonly postponerAvisoId = signal<number | null>(null);
  readonly postponerFecha = signal('');
  readonly statusFilter = signal<'ACTIVE' | 'DISCARDED' | 'COMPLETED'>('ACTIVE');
  readonly editingAviso = signal<AvisoClinico | null>(null);
  readonly editSaving = signal(false);
  readonly creating = signal(false);
  readonly editError = signal('');
  readonly pendingNoticeIds = signal<Set<number>>(new Set());
  readonly patients = signal<PacienteClinica[]>([]);
  readonly patientsLoading = signal(false);
  readonly editForm = new FormGroup({
    pacienteId: new FormControl<number | null>(null, [Validators.required]),
    categoria: new FormControl<AvisoClinico['categoria']>('REVISION', { nonNullable: true, validators: [Validators.required] }),
    titulo: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(150)] }),
    fechaObjetivo: new FormControl(this.localDate(), { nonNullable: true, validators: [Validators.required] }),
    fechaInicio: new FormControl('', { nonNullable: true }),
    fechaFin: new FormControl('', { nonNullable: true }),
    progreso: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(30)] }),
    detalleClinico: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(2000)] }),
    alertStatus: new FormControl<'ACTIVE' | 'DISCARDED' | 'COMPLETED'>('ACTIVE', { nonNullable: true }),
    discardReason: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(255)] })
  });

  readonly groupedAvisos = computed<AvisoOwnerGroup[]>(() => {
    if (!this.grouped()) {
      return [];
    }
    const map = new Map<number, AvisoOwnerGroup>();
    for (const aviso of this.avisos()) {
      const existing = map.get(aviso.propietarioId);
      if (existing) {
        existing.avisos.push(aviso);
      } else {
        map.set(aviso.propietarioId, {
          propietarioId: aviso.propietarioId,
          nombrePropietario: aviso.nombrePropietario,
          telefonoPropietario: aviso.telefonoPropietario,
          emailPropietario: aviso.emailPropietario,
          avisos: [aviso]
        });
      }
    }
    return [...map.values()];
  });

  constructor() {
    this.loadPatients();
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.loadError.set('');
    this.service.find(this.page(), this.size(), this.statusFilter()).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: page => {
        this.avisos.set(page.content);
        this.totalElements.set(page.totalElements);
        this.totalPages.set(page.totalPages);
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        this.loadError.set(httpErrorMessage(error, 'No se pudieron cargar los avisos clínicos.'));
      }
    });
  }

  retry(): void {
    this.load();
  }

  setPage(page: number): void {
    if (page < 0 || (this.totalPages() > 0 && page >= this.totalPages())) return;
    this.page.set(page);
    this.load();
  }

  setStatusFilter(status: 'ACTIVE' | 'DISCARDED' | 'COMPLETED'): void {
    this.statusFilter.set(status);
    this.page.set(0);
    this.load();
  }

  openCreate(): void {
    this.editError.set('');
    this.editForm.reset({ pacienteId: null, categoria: 'REVISION', fechaObjetivo: this.localDate() });
    this.creating.set(true);
  }

  openEdit(aviso: AvisoClinico): void {
    this.editingAviso.set(aviso);
    this.editError.set('');
    this.editForm.reset({
      pacienteId: aviso.pacienteId,
      categoria: aviso.categoria,
      titulo: aviso.titulo,
      fechaObjetivo: aviso.fechaObjetivo,
      fechaInicio: aviso.fechaInicio ?? '',
      fechaFin: aviso.fechaFin ?? '',
      progreso: aviso.progreso ?? '',
      detalleClinico: aviso.detalleClinico ?? '',
      alertStatus: aviso.alertStatus,
      discardReason: aviso.discardReason ?? ''
    });
  }

  closeEdit(): void {
    if (this.editSaving()) return;
    this.editingAviso.set(null);
    this.creating.set(false);
  }

  saveEdit(): void {
    const aviso = this.editingAviso();
    if (!aviso && !this.creating()) return;
    this.editForm.markAllAsTouched();
    if (this.editForm.invalid) {
      this.editError.set('Revisa los campos obligatorios y sus longitudes.');
      return;
    }
    const form = this.editForm.getRawValue();
    this.editSaving.set(true);
    const request = {
      pacienteId: form.pacienteId!,
      categoria: form.categoria,
      titulo: form.titulo.trim(),
      fechaObjetivo: form.fechaObjetivo,
      fechaInicio: form.fechaInicio || undefined,
      fechaFin: form.fechaFin || undefined,
      progreso: form.progreso.trim() || undefined,
      detalleClinico: form.detalleClinico.trim() || undefined,
      alertStatus: form.alertStatus,
      discardReason: form.discardReason.trim() || undefined
    };
    const save$ = aviso ? this.service.actualizar(aviso.id, request) : this.service.crear(request);
    save$.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: saved => {
        this.editSaving.set(false);
        this.editingAviso.set(null);
        this.creating.set(false);
        if (aviso) this.replace(saved);
        else this.load();
        this.toast.success(aviso ? 'Aviso actualizado.' : 'Aviso creado.');
      },
      error: error => {
        this.editSaving.set(false);
        this.editError.set(httpErrorMessage(error, 'No se pudo actualizar el aviso.'));
      }
    });
  }

  reactivate(aviso: AvisoClinico): void {
    this.runNoticeAction(aviso, this.service.cambiarEstado(aviso.id, 'PENDIENTE'),
      'No se pudo reactivar el aviso.', updated => {
        this.replace(updated);
        this.toast.success('Aviso reactivado.');
      });
  }

  delete(aviso: AvisoClinico): void {
    const data: ConfirmDialogData = {
      title: 'Eliminar aviso',
      description: `El aviso «${aviso.titulo}» dejará de mostrarse en Mi día.`,
      confirmLabel: 'Eliminar aviso',
      onConfirm: () => this.service.eliminar(aviso.id)
    };
    this.dialog.open<boolean, ConfirmDialogData, ConfirmDialogComponent>(ConfirmDialogComponent, {
      data, role: 'alertdialog', ariaLabelledBy: 'confirm-dialog-title',
      ariaDescribedBy: 'confirm-dialog-description', ariaModal: true,
      disableClose: true, hasBackdrop: true, backdropClass: 'clinic-confirm-backdrop'
    }).closed.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(result => {
      if (result === true) {
        this.avisos.update(items => items.filter(item => item.id !== aviso.id));
        this.toast.success('Aviso eliminado.');
      }
    });
  }

  toggleClinicalDetails(avisoId: number): void {
    this.expandedClinicalDetails.update(current => {
      const updated = new Set(current);
      if (updated.has(avisoId)) updated.delete(avisoId);
      else updated.add(avisoId);
      return updated;
    });
  }

  clinicalDetailsExpanded(avisoId: number): boolean {
    return this.expandedClinicalDetails().has(avisoId);
  }

  isBusy(avisoId: number): boolean {
    return this.pendingNoticeIds().has(avisoId);
  }

  marcarIntentado(aviso: AvisoClinico): void {
    this.runNoticeAction(aviso, this.service.marcarIntentado(aviso.id),
      'No se pudo registrar el intento.');
  }

  contactar(aviso: AvisoClinico): void {
    this.setState(aviso, 'CONTACTADO');
  }

  cita(aviso: AvisoClinico): void {
    void this.router.navigate(['/clinica/agenda'], {
      queryParams: { paciente: aviso.pacienteId, motivo: aviso.titulo, aviso: aviso.id }
    });
  }

  posponer(aviso: AvisoClinico, days?: number): void {
    // Un aviso atrasado se pospone desde hoy, no desde su fecha original.
    const today = this.localDate();
    const date = new Date(aviso.fechaObjetivo > today ? aviso.fechaObjetivo : today);
    if (days) {
      date.setDate(date.getDate() + days);
      const formatted = date.toISOString().slice(0, 10);
      this.runNoticeAction(aviso, this.service.posponer(aviso.id, formatted),
        'No se pudo posponer el aviso.');
      return;
    }
    this.postponerAvisoId.set(aviso.id);
  }

  confirmarPosponer(): void {
    const id = this.postponerAvisoId();
    if (id === null || !this.postponerFecha()) return;
    const aviso = this.avisos().find(item => item.id === id);
    if (!aviso) return;
    this.runNoticeAction(aviso, this.service.posponer(id, this.postponerFecha()),
      'No se pudo posponer el aviso.', updated => {
        this.replace(updated);
        this.postponerAvisoId.set(null);
        this.postponerFecha.set('');
      });
  }

  abrirDescarte(aviso: AvisoClinico): void {
    this.discardAvisoId.set(aviso.id);
  }

  confirmarDescarte(): void {
    const id = this.discardAvisoId();
    if (id === null) return;
    if (this.discardReason() === 'FALLECIMIENTO_BAJA'
      && !window.confirm('Confirma de nuevo: ¿dar de baja por fallecimiento y cancelar avisos futuros?')) {
      return;
    }
    const aviso = this.avisos().find(item => item.id === id);
    if (!aviso) return;
    this.runNoticeAction(aviso, this.service.descartar(
      id,
      this.discardReason(),
      this.discardNote().trim() || undefined,
      this.discardReason() === 'FALLECIMIENTO_BAJA'
    ), 'No se pudo descartar el aviso.', () => {
        this.discardAvisoId.set(null);
        this.load();
        this.toast.success('Aviso descartado.');
    });
  }

  async copyText(aviso: AvisoClinico): Promise<void> {
    const text = `Hola ${aviso.nombrePropietario}, le recordamos el aviso de ${aviso.categoria.toLowerCase()} para ${aviso.nombrePaciente}: ${aviso.titulo}. Fecha: ${aviso.fechaObjetivo}.`;
    await navigator.clipboard.writeText(text);
  }

  call(aviso: AvisoClinico): void {
    if (aviso.telefonoPropietario) {
      window.location.href = `tel:${aviso.telefonoPropietario}`;
    }
  }

  email(aviso: AvisoClinico): void {
    if (aviso.emailPropietario) {
      window.location.href = `mailto:${aviso.emailPropietario}?subject=${encodeURIComponent(aviso.titulo)}&body=${encodeURIComponent(aviso.titulo)}`;
    }
  }

  private setState(aviso: AvisoClinico, estado: EstadoAvisoClinico): void {
    this.runNoticeAction(aviso, this.service.cambiarEstado(aviso.id, estado),
      'No se pudo actualizar el estado.');
  }

  private replace(updated: AvisoClinico): void {
    this.avisos.update(current =>
      current.map(aviso => aviso.id === updated.id ? updated : aviso));
  }

  private localDate(): string {
    const date = new Date();
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }

  private loadPatients(): void {
    this.patientsLoading.set(true);
    this.patientService.findPacientes('', 0, 2000).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: page => {
        this.patients.set(page.content);
        this.patientsLoading.set(false);
      },
      error: error => {
        this.patientsLoading.set(false);
        this.toast.error(httpErrorMessage(error, 'No se pudo cargar el selector de pacientes.'));
      }
    });
  }

  private runNoticeAction(
    aviso: AvisoClinico,
    request: Observable<AvisoClinico>,
    fallback: string,
    onSuccess: (updated: AvisoClinico) => void = updated => this.replace(updated)
  ): void {
    if (this.isBusy(aviso.id)) return;
    this.pendingNoticeIds.update(current => new Set(current).add(aviso.id));
    request.pipe(
      finalize(() => this.pendingNoticeIds.update(current => {
        const next = new Set(current);
        next.delete(aviso.id);
        return next;
      })),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: onSuccess,
      error: error => this.actionError.set(httpErrorMessage(error, fallback))
    });
  }
}
