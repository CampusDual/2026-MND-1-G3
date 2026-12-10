import { ChangeDetectionStrategy, Component, DestroyRef, HostListener, OnDestroy, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { A11yModule } from '@angular/cdk/a11y';
import { Dialog } from '@angular/cdk/dialog';
import { CommonModule } from '@angular/common';
import { HttpEventType } from '@angular/common/http';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import {
  AbstractControl, FormControl, FormGroup, NonNullableFormBuilder, ReactiveFormsModule, Validators
} from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { EMPTY, Observable, Subject, catchError, expand, forkJoin, of, reduce, switchMap } from 'rxjs';
import { AvisoClinico, AvisoPage, CategoriaAvisoClinico } from '../core/aviso-clinico.models';
import { AvisoClinicoService } from '../core/aviso-clinico.service';
import { ClinicaVacuna, ClinicaVacunaRequest, ClinicAlertStatus } from '../core/clinica-vacuna.models';
import { ClinicaVacunaService } from '../core/clinica-vacuna.service';
import { ClinicaPacienteService } from '../core/clinica-paciente.service';
import {
  ConsultaSoap, EstadoEsterilizacion, HistorialAdjunto, PacienteClinica,
  SexoMascota, UpdatePatientRequest, Veterinarian
} from '../core/clinica-paciente.models';

/** Banderas clínicas marcadas en el alta que se pueden activar o desactivar desde la ficha. */
type PatientFlag = 'allergies' | 'nervousHandling' | 'chronicCondition';
type ClinicalHistoryEntry =
  | { type: 'consultation'; id: number; createdAt: string; consultation: ConsultaSoap }
  | { type: 'attachment'; id: number; createdAt: string; attachment: HistorialAdjunto };
import { httpErrorMessage } from '../core/http-error-message';
import { ToastService } from '../core/toast.service';
import { Medication, MedicationLine } from '../core/medication.models';
import { MedicationService } from '../core/medication.service';
import { MedicationLinesComponent } from '../shared/medication-lines/medication-lines.component';
import { MedicationPickerComponent } from '../shared/medication-picker/medication-picker.component';
import {
  ConfirmDialogComponent, ConfirmDialogData
} from '../shared/confirm-dialog/confirm-dialog.component';
import {
  LucideAlertTriangle, LucideCake, LucideCat, LucideDog, LucideMicroscope,
  LucidePawPrint, LucidePhone, LucideRabbit, LucideScale, LucideSyringe,
  LucideBird, LucideStethoscope, LucideTrash2, LucidePencil, LucideBellOff, LucideRotateCcw
} from '@lucide/angular';

/** Ficha clínica del paciente, historial clínico y avisos asociados. */
@Component({
  selector: 'app-clinica-paciente-ficha',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    CommonModule, ReactiveFormsModule, RouterLink, A11yModule,
    MedicationPickerComponent, MedicationLinesComponent,
    LucideAlertTriangle, LucideCake, LucideCat, LucideDog, LucideMicroscope,
    LucidePawPrint, LucidePhone, LucideRabbit, LucideScale, LucideSyringe,
    LucideBird, LucideStethoscope, LucideTrash2, LucidePencil, LucideBellOff, LucideRotateCcw
  ],
  templateUrl: './clinica-paciente-ficha.component.html',
  styleUrl: './clinica-paciente-ficha.component.scss'
})
export class ClinicaPacienteFichaComponent implements OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly dialog = inject(Dialog);
  private readonly patientsService = inject(ClinicaPacienteService);
  private readonly noticesService = inject(AvisoClinicoService);
  private readonly vaccinesService = inject(ClinicaVacunaService);
  private readonly medicationService = inject(MedicationService);
  private readonly toastService = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly formBuilder = inject(NonNullableFormBuilder);
  private readonly sanitizer = inject(DomSanitizer);
  readonly returnParams: Record<string, string> = {};
  readonly patientId = signal<number | null>(null);

  readonly patient = signal<PacienteClinica | null>(null);
  readonly consultations = signal<ConsultaSoap[]>([]);
  readonly historyAttachments = signal<HistorialAdjunto[]>([]);
  readonly historyEntries = computed<ClinicalHistoryEntry[]>(() => [
    ...this.consultations().map(consultation => ({
      type: 'consultation' as const,
      id: consultation.id,
      createdAt: consultation.consultationDate,
      consultation
    })),
    ...this.historyAttachments().map(attachment => ({
      type: 'attachment' as const,
      id: attachment.id,
      createdAt: attachment.createdAt,
      attachment
    }))
  ].sort((left, right) => right.createdAt.localeCompare(left.createdAt)));
  readonly attachmentDialogOpen = signal(false);
  readonly selectedAttachmentFile = signal<File | null>(null);
  readonly attachmentUploading = signal(false);
  readonly attachmentProgress = signal<number | null>(null);
  readonly attachmentError = signal('');
  readonly attachmentName = new FormControl('', {
    nonNullable: true,
    validators: [Validators.maxLength(120)]
  });
  readonly attachmentPreviewUrls = signal<Record<number, string>>({});
  readonly viewerAttachment = signal<HistorialAdjunto | null>(null);
  readonly viewerImageUrl = signal<string | null>(null);
  readonly viewerPdfUrl = signal<SafeResourceUrl | null>(null);
  private viewerObjectUrl: string | null = null;
  private readonly previewObjectUrls = new Map<number, string>();
  readonly notices = signal<AvisoClinico[]>([]);
  readonly vaccines = signal<ClinicaVacuna[]>([]);
  readonly vaccineLoading = signal(false);
  readonly vaccineError = signal('');
  readonly vaccineSaving = signal(false);
  readonly vaccineActionId = signal<number | null>(null);
  readonly vaccineFormOpen = signal(false);
  readonly editingVaccineId = signal<number | null>(null);
  readonly vaccineFilter = signal<'ALL' | ClinicAlertStatus>('ALL');
  readonly selectedMedication = signal<Medication | null>(null);
  readonly medicationLines = signal<MedicationLine[]>([]);
  readonly soapMedicationLines = signal<MedicationLine[]>([]);
  readonly veterinarians = signal<Veterinarian[]>([]);
  readonly loading = signal(true);
  readonly savingConsultation = signal(false);
  readonly loadingVeterinarians = signal(false);
  readonly consultationError = signal('');
  readonly savingNotice = signal(false);
  readonly showConsultationForm = signal(false);
  readonly showNoticeForm = signal(false);
  readonly activeTab = signal<'soap' | 'vaccines' | 'management'>('soap');
  readonly savingPatientData = signal(false);
  readonly savingAlert = signal(false);
  readonly alertOptions = [
    'Alérgico a AINEs',
    'Insuficiencia renal crónica',
    'Muerde / Bozal',
    'Braquicéfalo – riesgo anestésico',
    'Diabético'
  ];
  readonly error = signal('');
  readonly success = signal('');
  readonly consultationForm = this.formBuilder.group({
    vetId: this.formBuilder.control<number | null>(null),
    weightKg: ['', [Validators.pattern(/^(?:\d{1,4}(?:[.,]\d{1,2})?|[.,]\d{1,2})?$/)]],
    subjective: ['', Validators.maxLength(2000)],
    objective: ['', Validators.maxLength(2000)],
    analysis: ['', Validators.maxLength(2000)],
    plan: ['', Validators.maxLength(2000)]
  });

  readonly savingFlag = signal(false);
  readonly patientFlags: { key: PatientFlag; label: string }[] = [
    { key: 'allergies', label: 'Alergias' },
    { key: 'nervousHandling', label: 'Manejo especial' },
    { key: 'chronicCondition', label: 'Patología crónica' }
  ];
  readonly today = this.localDate();

  readonly managementForm = new FormGroup({
    name: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(100)] }),
    sex: new FormControl<SexoMascota>('DESCONOCIDO', { nonNullable: true }),
    birthDate: new FormControl('', { nonNullable: true }),
    breed: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(100)] }),
    microchip: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(30)] }),
    sterilization: new FormControl<EstadoEsterilizacion>('DESCONOCIDO', { nonNullable: true }),
    weight: new FormControl<number | null>(null, [Validators.min(0.01)]),
    detalleAlergias: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(255)] }),
    detallePatologia: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(255)] })
  });
  readonly alertDraft = new FormControl(this.alertOptions[0], { nonNullable: true });

  readonly noticeForm = new FormGroup({
    categoria: new FormControl<CategoriaAvisoClinico>('REVISION', { nonNullable: true, validators: [Validators.required] }),
    titulo: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(150)] }),
    fechaObjetivo: new FormControl(this.localDate(), { nonNullable: true, validators: [Validators.required] }),
    detalleClinico: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(2000)] })
  });

  readonly vaccineForm = new FormGroup({
    vaccineName: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(120)] }),
    vaccineDate: new FormControl(this.localDate(), { nonNullable: true, validators: [Validators.required] }),
    lotNumber: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(100)] }),
    lotExpirationDate: new FormControl('', { nonNullable: true }),
    nextDoseDate: new FormControl('', { nonNullable: true }),
    vetId: new FormControl<number | null>(null),
    notes: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(2000)] }),
    alertStatus: new FormControl<ClinicAlertStatus>('ACTIVE', { nonNullable: true }),
    discardReason: new FormControl('', { nonNullable: true })
  });
  private readonly patientLoadRequests = new Subject<number | null>();

  constructor() {
    this.patientLoadRequests.pipe(
      switchMap(patientId => patientId === null ? EMPTY : forkJoin({
          patient: this.patientsService.findPaciente(patientId),
          consultations: this.patientsService.findSoapConsultations(patientId),
          attachments: this.patientsService.findHistoryAttachments(patientId).pipe(
            catchError(error => {
              this.toastService.error(httpErrorMessage(error, 'No se pudieron cargar los archivos del historial.'));
              return of<HistorialAdjunto[]>([]);
            })
          ),
          notices: this.findAllNotices(),
          vaccines: this.vaccinesService.find(patientId).pipe(catchError(error => {
            this.vaccineError.set(httpErrorMessage(error, 'No se pudieron cargar las vacunas.'));
            return of<ClinicaVacuna[]>([]);
          }))
        })),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: data => {
        this.patient.set(data.patient);
        this.consultations.set(data.consultations);
        this.setHistoryAttachments(data.attachments);
        this.notices.set(data.notices.filter(item => item.pacienteId === data.patient.id));
        this.vaccines.set(data.vaccines);
        this.vaccineLoading.set(false);
        this.managementForm.patchValue({
          name: data.patient.nombre,
          sex: data.patient.sexo,
          // Con edad estimada no hay fecha exacta que mostrar; el campo queda vacío hasta que se indique.
          birthDate: data.patient.fechaNacimientoEstimada ? '' : data.patient.fechaNacimiento ?? '',
          breed: data.patient.raza ?? '',
          microchip: data.patient.microchip ?? '',
          sterilization: data.patient.esterilizado,
          weight: data.patient.pesoInicial ?? null,
          detalleAlergias: data.patient.detalleAlergias ?? '',
          detallePatologia: data.patient.detallePatologia ?? ''
        }, { emitEvent: false });
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        this.vaccineLoading.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo cargar la ficha completa del paciente.'));
      }
    });
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(params => {
      Object.assign(this.returnParams, params.keys.reduce<Record<string, string>>((result, key) => {
        const value = params.get(key);
        if (value !== null) result[key] = value;
        return result;
      }, {}));
    });
    this.route.paramMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(params => {
      const id = Number(params.get('id'));
      this.patientId.set(Number.isInteger(id) && id > 0 ? id : null);
      this.patient.set(null);
      this.consultations.set([]);
      this.clearAttachmentUrls();
      this.historyAttachments.set([]);
      this.attachmentDialogOpen.set(false);
      this.notices.set([]);
      this.vaccines.set([]);
      if (!this.patientId()) {
        this.loading.set(false);
        this.error.set('El identificador del paciente no es válido.');
        this.patientLoadRequests.next(null);
        return;
      }

      const currentPatientId = this.patientId();
      if (currentPatientId) this.load(currentPatientId);
    });
  }

  ngOnDestroy(): void {
    this.clearAttachmentUrls();
  }

  openAttachmentDialog(): void {
    this.attachmentError.set('');
    this.selectedAttachmentFile.set(null);
    this.attachmentName.reset('');
    this.attachmentDialogOpen.set(true);
  }

  closeAttachmentDialog(): void {
    if (this.attachmentUploading()) return;
    this.attachmentDialogOpen.set(false);
    this.attachmentError.set('');
    this.selectedAttachmentFile.set(null);
  }

  selectAttachmentFile(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0] ?? null;
    input.value = '';
    this.validateSelectedFile(file);
  }

  dropAttachmentFile(event: DragEvent): void {
    event.preventDefault();
    const file = event.dataTransfer?.files.item(0) ?? null;
    this.validateSelectedFile(file);
  }

  formatAttachmentSize(bytes: number): string {
    return `${new Intl.NumberFormat('es-ES', { maximumFractionDigits: 1 }).format(bytes / 1024)} KB`;
  }

  openAttachment(attachment: HistorialAdjunto): void {
    this.closeAttachmentViewer();
    this.viewerAttachment.set(attachment);
    const cachedUrl = this.previewObjectUrls.get(attachment.id);
    if (attachment.mime.startsWith('image/') && cachedUrl) {
      this.viewerImageUrl.set(cachedUrl);
      return;
    }
    this.patientsService.downloadHistoryAttachment(attachment.id).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: blob => {
        const objectUrl = URL.createObjectURL(blob);
        if (this.viewerAttachment()?.id !== attachment.id) {
          URL.revokeObjectURL(objectUrl);
          return;
        }
        if (attachment.mime.startsWith('image/')) {
          this.setPreviewUrl(attachment.id, objectUrl);
          this.viewerImageUrl.set(objectUrl);
        } else {
          this.viewerObjectUrl = objectUrl;
          this.viewerPdfUrl.set(this.sanitizer.bypassSecurityTrustResourceUrl(objectUrl));
        }
      },
      error: error => {
        if (this.viewerAttachment()?.id !== attachment.id) return;
        this.viewerAttachment.set(null);
        this.toastService.error(httpErrorMessage(error, 'No se pudo abrir el archivo.'));
      }
    });
  }

  closeAttachmentViewer(): void {
    if (this.viewerObjectUrl) {
      URL.revokeObjectURL(this.viewerObjectUrl);
      this.viewerObjectUrl = null;
    }
    this.viewerAttachment.set(null);
    this.viewerImageUrl.set(null);
    this.viewerPdfUrl.set(null);
  }

  downloadAttachment(): void {
    const attachment = this.viewerAttachment();
    const objectUrl = this.viewerObjectUrl ?? (
      attachment ? this.previewObjectUrls.get(attachment.id) ?? null : null
    );
    if (!attachment || !objectUrl) return;
    const link = document.createElement('a');
    link.href = objectUrl;
    link.download = attachment.name;
    link.click();
  }

  openAttachmentInNewTab(): void {
    if (!this.viewerObjectUrl) return;
    window.open(this.viewerObjectUrl, '_blank', 'noopener,noreferrer');
  }

  deleteAttachment(attachment: HistorialAdjunto): void {
    const patientId = this.patient()?.id;
    if (!patientId) return;
    this.confirmDestructiveAction({
      title: 'Eliminar archivo',
      description: `Se eliminará "${attachment.name}" del historial clínico.`,
      confirmLabel: 'Eliminar archivo'
    }, () => this.patientsService.deleteHistoryAttachment(patientId, attachment.id), () => {
      this.historyAttachments.update(items => items.filter(item => item.id !== attachment.id));
      this.revokePreviewUrl(attachment.id);
      if (this.viewerAttachment()?.id === attachment.id) this.closeAttachmentViewer();
      this.toastService.success('Archivo eliminado del historial.');
    });
  }

  uploadAttachment(): void {
    const patientId = this.patient()?.id;
    const file = this.selectedAttachmentFile();
    if (!patientId || !file) {
      this.attachmentError.set('Selecciona un archivo para adjuntar.');
      return;
    }
    if (this.attachmentName.invalid) {
      this.attachmentError.set('La descripción no puede superar 120 caracteres.');
      return;
    }
    this.attachmentUploading.set(true);
    this.attachmentProgress.set(0);
    this.attachmentError.set('');
    this.patientsService.uploadHistoryAttachment(
      patientId, file, this.attachmentName.getRawValue()
    ).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: event => {
        if (event.type === HttpEventType.UploadProgress && event.total) {
          this.attachmentProgress.set(Math.round(event.loaded * 100 / event.total));
        }
        if (event.type === HttpEventType.Response && event.body) {
          this.historyAttachments.update(items =>
            [event.body!, ...items].sort((a, b) => b.createdAt.localeCompare(a.createdAt)));
          this.attachmentUploading.set(false);
          this.attachmentProgress.set(null);
          this.closeAttachmentDialog();
          this.loadAttachmentPreview(event.body);
          this.toastService.success('Archivo adjuntado');
        }
      },
      error: error => {
        this.attachmentUploading.set(false);
        this.attachmentProgress.set(null);
        this.attachmentError.set(httpErrorMessage(error, 'No se pudo adjuntar el archivo.'));
      }
    });
  }

  @HostListener('document:keydown.escape', ['$event'])
  onEscape(event: KeyboardEvent): void {
    if (this.viewerAttachment()) {
      event.preventDefault();
      this.closeAttachmentViewer();
      return;
    }
    if (this.attachmentDialogOpen()) {
      event.preventDefault();
      this.closeAttachmentDialog();
      return;
    }
    if (!this.showConsultationForm()) return;
    event.preventDefault();
    this.requestCloseConsultationForm();
  }

  openConsultationForm(): void {
    this.activeTab.set('soap');
    this.consultationError.set('');
    this.consultationForm.reset({
      vetId: this.veterinarians()[0]?.vetId ?? null,
      weightKg: this.patientWeightKg() === null ? '' : String(this.patientWeightKg()),
      subjective: '',
      objective: '',
      analysis: '',
      plan: ''
    });
    this.soapMedicationLines.set([]);
    this.showConsultationForm.set(true);
    this.success.set('');
    this.error.set('');
    this.loadVeterinarians();
  }

  openNoticeForm(): void {
    this.showNoticeForm.set(true);
    this.success.set('');
    this.error.set('');
  }

  openVaccineForm(vaccine?: ClinicaVacuna): void {
    this.editingVaccineId.set(vaccine?.id ?? null);
    this.selectedMedication.set(null);
    this.medicationLines.set([]);
    this.vaccineForm.reset({
      vaccineName: vaccine?.vaccineName ?? '',
      vaccineDate: vaccine?.vaccineDate ?? this.localDate(),
      lotNumber: vaccine?.lotNumber ?? '',
      lotExpirationDate: vaccine?.lotExpirationDate ?? '',
      nextDoseDate: vaccine?.nextDoseDate ?? '',
      vetId: vaccine?.vetId ?? null,
      notes: vaccine?.notes ?? '',
      alertStatus: vaccine?.alertStatus ?? 'ACTIVE',
      discardReason: vaccine?.discardReason ?? ''
    });
    if (vaccine?.medicationId) {
      this.medicationService.load().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: items => {
          const medication = items.find(item => item.id === vaccine.medicationId);
          if (medication) {
            this.selectedMedication.set(medication);
            this.medicationLines.set([{
              medicationId: medication.id, name: medication.name, unit: medication.unit,
              qty: vaccine.medicationQty ?? 1, price: medication.price, stock: medication.stock
            }]);
          }
        },
        error: error => this.toastService.error(httpErrorMessage(error, 'No se pudo cargar el medicamento vinculado.'))
      });
    }
    this.vaccineError.set('');
    this.vaccineFormOpen.set(true);
    this.loadVeterinarians();
  }

  closeVaccineForm(): void {
    if (this.vaccineSaving()) return;
    this.vaccineFormOpen.set(false);
    this.editingVaccineId.set(null);
  }

  onMedicationPicked(medication: Medication): void {
    this.selectedMedication.set(medication);
    this.medicationLines.set([{
      medicationId: medication.id, name: medication.name, unit: medication.unit,
      qty: 1, price: medication.price, stock: medication.stock
    }]);
  }

  onSoapMedicationPicked(medication: Medication): void {
    const existing = this.soapMedicationLines().find(line => line.medicationId === medication.id);
    this.soapMedicationLines.set(existing
      ? this.soapMedicationLines().map(line => line.medicationId === medication.id
        ? { ...line, qty: line.qty + 1 } : line)
      : [...this.soapMedicationLines(), {
        medicationId: medication.id, name: medication.name, unit: medication.unit,
        qty: 1, price: medication.price, stock: medication.stock
      }]);
  }

  saveVaccine(): void {
    const patientId = this.patientId();
    if (!patientId || this.vaccineSaving()) return;
    this.vaccineForm.markAllAsTouched();
    if (this.vaccineForm.invalid) {
      this.vaccineError.set('Indica el nombre y la fecha de administración.');
      return;
    }
    const value = this.vaccineForm.getRawValue();
    const medicationLine = this.medicationLines()[0];
    const request: ClinicaVacunaRequest = {
      vaccineName: value.vaccineName.trim(),
      vaccineDate: value.vaccineDate,
      lotNumber: value.lotNumber.trim() || undefined,
      lotExpirationDate: value.lotExpirationDate || undefined,
      nextDoseDate: value.nextDoseDate || undefined,
      vetId: value.vetId ?? undefined,
      notes: value.notes.trim() || undefined,
      alertStatus: value.alertStatus,
      discardReason: value.discardReason.trim() || undefined,
      medicationId: medicationLine?.medicationId,
      medicationQty: medicationLine?.qty
    };
    this.vaccineSaving.set(true);
    const vaccineId = this.editingVaccineId();
    const request$ = vaccineId
      ? this.vaccinesService.update(patientId, vaccineId, request)
      : this.vaccinesService.create(patientId, request);
    request$.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: vaccine => {
        this.vaccineSaving.set(false);
        this.vaccineFormOpen.set(false);
        this.editingVaccineId.set(null);
        this.upsertVaccine(vaccine);
        this.noticesService.changes.next();
        this.toastService.success(vaccineId ? 'Vacuna actualizada.' : 'Vacuna registrada.');
        if (!vaccineId && medicationLine) this.useMedication(patientId, medicationLine);
      },
      error: error => {
        this.vaccineSaving.set(false);
        this.vaccineError.set(httpErrorMessage(error, 'No se pudo guardar la vacuna.'));
      }
    });
  }

  changeVaccineStatus(vaccine: ClinicaVacuna): void {
    const patientId = this.patientId();
    if (!patientId || this.vaccineActionId() !== null) return;
    const status: ClinicAlertStatus = vaccine.alertStatus === 'DISCARDED' ? 'ACTIVE' : 'DISCARDED';
    const discardReason = status === 'DISCARDED' ? 'Descartada desde la ficha clínica' : undefined;
    this.vaccineActionId.set(vaccine.id);
    this.vaccinesService.changeStatus(patientId, vaccine.id, status, discardReason)
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: updated => {
          this.vaccineActionId.set(null);
          this.upsertVaccine(updated);
          this.toastService.success(status === 'DISCARDED' ? 'Aviso de próxima dosis descartado.' : 'Aviso reactivado.');
        },
        error: error => {
          this.vaccineActionId.set(null);
          this.toastService.error(httpErrorMessage(error, 'No se pudo cambiar el estado del aviso.'));
        }
      });
  }

  deleteVaccine(vaccine: ClinicaVacuna): void {
    const patientId = this.patientId();
    if (!patientId) return;
    this.confirmDestructiveAction({
      title: 'Eliminar vacuna',
      description: 'La vacuna y su aviso de próxima dosis dejarán de mostrarse.',
      confirmLabel: 'Eliminar vacuna'
    }, () => this.vaccinesService.delete(patientId, vaccine.id), () => {
      this.vaccines.update(items => items.filter(item => item.id !== vaccine.id));
      this.noticesService.changes.next();
      this.toastService.success('Vacuna eliminada.');
    });
  }

  filteredVaccines(): ClinicaVacuna[] {
    const filter = this.vaccineFilter();
    return this.vaccines().filter(vaccine => filter === 'ALL' || vaccine.alertStatus === filter);
  }

  vaccineCountByStatus(status: ClinicAlertStatus): number {
    return this.vaccines().filter(vaccine => vaccine.alertStatus === status).length;
  }

  closeNoticeForm(): void {
    this.showNoticeForm.set(false);
  }

  closeConsultationForm(): void {
    this.showConsultationForm.set(false);
    this.consultationError.set('');
    this.consultationForm.reset({
      vetId: this.veterinarians()[0]?.vetId ?? null,
      weightKg: '',
      subjective: '',
      objective: '',
      analysis: '',
      plan: ''
    });
  }

  requestCloseConsultationForm(): void {
    if (!this.showConsultationForm() || this.savingConsultation()) return;
    if (this.hasSoapText()
      && !window.confirm('Hay texto sin guardar. ¿Quieres descartarlo?')) return;
    this.closeConsultationForm();
  }

  ageLabel(patient: PacienteClinica): string {
    if (patient.fechaNacimiento) {
      const months = Math.max(0, Math.floor(
        (Date.now() - new Date(patient.fechaNacimiento).getTime()) / (30.4375 * 24 * 60 * 60 * 1000)
      ));
      if (months >= 12) {
        const years = Math.floor(months / 12);
        return `${years} ${years === 1 ? 'año' : 'años'}`;
      }
      return months ? `${months} meses` : '—';
    }
    if (patient.edadAproxAnos) return `${patient.edadAproxAnos} ${patient.edadAproxAnos === 1 ? 'año' : 'años'}`;
    if (patient.edadAproxMeses) return `${patient.edadAproxMeses} meses`;
    return '—';
  }

  speciesLabel(species: PacienteClinica['especie']): string {
    const labels: Record<PacienteClinica['especie'], string> = {
      PERRO: 'Perro',
      GATO: 'Gato',
      PAJARO: 'Pájaro',
      OTRO: 'Exótico'
    };
    return labels[species];
  }

  sexLabel(sex: PacienteClinica['sexo']): string {
    const labels: Record<PacienteClinica['sexo'], string> = {
      MACHO: 'Macho',
      HEMBRA: 'Hembra',
      DESCONOCIDO: 'Sin dato'
    };
    return labels[sex];
  }

  fieldError(control: AbstractControl): string {
    if (!control.touched || !control.errors) return '';
    if (control.errors['required']) return 'Este campo es obligatorio.';
    if (control.errors['min']) return 'La cantidad debe ser mayor que cero.';
    if (control.errors['dateInPast']) return 'La fecha debe ser hoy o posterior.';
    if (control.errors['dateBeforeConsultation']) return 'La próxima vacuna debe ser posterior a la fecha de consulta.';
    if (control.errors['maxlength']) return 'Se ha superado la longitud máxima.';
    return 'Revisa el valor introducido.';
  }

  hasSoapText(): boolean {
    const form = this.consultationForm.getRawValue();
    return Boolean(form.subjective.trim() || form.objective.trim()
      || form.analysis.trim() || form.plan.trim());
  }

  hasConsultationContent(): boolean {
    return this.hasSoapText() && this.consultationForm.valid;
  }

  patientWeightKg(): number | null {
    const latestSoapWeight = this.consultations().find(consultation =>
      consultation.weightKg !== null && consultation.weightKg !== undefined && consultation.weightKg > 0
    )?.weightKg;
    if (latestSoapWeight !== undefined) return Math.round((latestSoapWeight + Number.EPSILON) * 100) / 100;
    const patient = this.patient();
    if (!patient?.pesoInicial || patient.pesoInicial <= 0) return null;
    const weightKg = patient.unidadPeso === 'g'
      ? patient.pesoInicial / 1000
      : patient.pesoInicial;
    return Math.round((weightKg + Number.EPSILON) * 100) / 100;
  }

  weightLabel(weight: number | null | undefined): string {
    if (weight === null || weight === undefined || weight <= 0) return 'Sin peso';
    return `${new Intl.NumberFormat('es-ES', { maximumFractionDigits: 2 }).format(weight)} kg`;
  }

  consultationWeightLabel(consultation: ConsultaSoap): string {
    return consultation.weightKg ? this.weightLabel(consultation.weightKg) : '';
  }

  submitConsultation(): void {
    this.consultationError.set('');
    this.success.set('');
    this.consultationForm.markAllAsTouched();
    const form = this.consultationForm.getRawValue();
    if (this.consultationForm.invalid) {
      this.consultationError.set('Revisa el formato del peso y la longitud de los campos.');
      return;
    }
    if (!this.hasSoapText()) {
      this.consultationError.set('Escribe contenido en al menos un campo SOAP.');
      return;
    }
    const normalizedWeight = form.weightKg.trim()
      ? Number(form.weightKg.trim().replace(',', '.'))
      : undefined;
    if (normalizedWeight !== undefined && (!Number.isFinite(normalizedWeight)
      || normalizedWeight <= 0 || normalizedWeight > 9999.99)) {
      this.consultationError.set('El peso debe ser mayor que cero y no superar 9999,99 kg.');
      return;
    }

    const patient = this.patient();
    if (!patient) return;
    const medicationsToUse = [...this.soapMedicationLines()];
    this.savingConsultation.set(true);
    this.patientsService.createSoapConsultation(patient.id, {
      vetId: form.vetId ?? undefined,
      weightKg: normalizedWeight,
      subjective: form.subjective.trim() || undefined,
      objective: form.objective.trim() || undefined,
      analysis: form.analysis.trim() || undefined,
      plan: form.plan.trim() || undefined
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: consultation => {
        this.consultations.update(current => [consultation, ...current]);
        if (normalizedWeight !== undefined) {
          this.patient.update(current => current ? {
            ...current,
            pesoInicial: normalizedWeight,
            unidadPeso: 'kg'
          } : current);
          this.managementForm.controls.weight.setValue(normalizedWeight);
        }
        this.savingConsultation.set(false);
        this.closeConsultationForm();
        this.success.set('Consulta SOAP registrada correctamente.');
        if (medicationsToUse.length > 0) {
          this.medicationService.use(patient.id, medicationsToUse.map(line => ({
            medicationId: line.medicationId, qty: line.qty
          }))).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
            next: response => {
              if (response.warnings.length > 0) this.toastService.error(response.warnings.join(' · '));
            },
            error: error => this.toastService.error(httpErrorMessage(
              error, 'La consulta se guardó, pero no se pudo registrar el consumo de medicamentos.'
            ))
          });
        }
      },
      error: error => {
        this.savingConsultation.set(false);
        this.consultationError.set(httpErrorMessage(error, 'No se pudo guardar la consulta SOAP.'));
      }
    });
  }

  submitNotice(): void {
    this.error.set('');
    this.success.set('');
    this.noticeForm.markAllAsTouched();
    const form = this.noticeForm.getRawValue();
    const dateControl = this.noticeForm.controls.fechaObjetivo;
    const dateErrors = { ...(dateControl.errors ?? {}) };
    if (form.fechaObjetivo && form.fechaObjetivo < this.localDate()) {
      dateErrors['dateInPast'] = true;
    } else {
      delete dateErrors['dateInPast'];
    }
    dateControl.setErrors(Object.keys(dateErrors).length ? dateErrors : null);
    if (this.noticeForm.invalid) {
      this.error.set('Revisa los campos obligatorios del aviso.');
      return;
    }
    const patient = this.patient();
    if (!patient) return;
    this.savingNotice.set(true);
    this.noticesService.crear({
      pacienteId: patient.id,
      categoria: form.categoria,
      titulo: form.titulo.trim(),
      fechaObjetivo: form.fechaObjetivo,
      detalleClinico: form.detalleClinico.trim() || undefined
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.savingNotice.set(false);
        this.showNoticeForm.set(false);
        this.noticeForm.reset({
          categoria: 'REVISION', titulo: '', fechaObjetivo: this.localDate(), detalleClinico: ''
        });
        this.success.set('Aviso creado correctamente.');
        this.load(patient.id);
      },
      error: error => {
        this.savingNotice.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo crear el aviso.'));
      }
    });
  }

  selectTab(tab: 'soap' | 'vaccines' | 'management'): void {
    this.activeTab.set(tab);
    this.error.set('');
  }

  retryLoad(): void {
    const patientId = this.patientId();
    if (!patientId) {
      this.error.set('El identificador del paciente no es válido.');
      return;
    }
    this.load(patientId);
  }

  savePatientData(): void {
    this.error.set('');
    this.success.set('');
    this.managementForm.markAllAsTouched();
    if (this.managementForm.invalid) {
      this.error.set('Revisa los datos del paciente antes de guardar.');
      return;
    }
    const patient = this.patient();
    if (!patient) return;
    const form = this.managementForm.getRawValue();
    if (form.birthDate && form.birthDate > this.today) {
      this.error.set('La fecha de nacimiento no puede ser futura.');
      return;
    }
    this.savingPatientData.set(true);
    this.patientsService.updatePatient(patient.id, {
      breed: form.breed.trim() || undefined,
      microchip: form.microchip.trim() || undefined,
      sterilization: form.sterilization,
      weight: form.weight ?? undefined,
      name: form.name.trim(),
      sex: form.sex,
      birthDate: form.birthDate || undefined,
      detalleAlergias: form.detalleAlergias.trim(),
      detallePatologia: form.detallePatologia.trim()
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => {
        this.patient.set(updated);
        this.savingPatientData.set(false);
        this.success.set('Datos del paciente actualizados.');
      },
      error: error => {
        this.savingPatientData.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudieron guardar los datos.'));
      }
    });
  }

  /**
   * Activa o desactiva una bandera clínica del alta y la guarda al momento.
   * Se envían los datos ya guardados del paciente, no los del formulario, para no guardar ediciones a medias.
   */
  toggleFlag(flag: PatientFlag, event: Event): void {
    const patient = this.patient();
    const input: HTMLInputElement | null = event.target instanceof HTMLInputElement ? event.target : null;
    if (!patient || !input || this.savingFlag()) return;
    const checked: boolean = input.checked;
    const request: UpdatePatientRequest = {
      breed: patient.raza ?? undefined,
      microchip: patient.microchip ?? undefined,
      sterilization: patient.esterilizado,
      weight: patient.pesoInicial ?? undefined,
      [flag]: checked
    };
    this.error.set('');
    this.success.set('');
    this.savingFlag.set(true);
    this.patientsService.updatePatient(patient.id, request).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => {
        this.patient.set(updated);
        this.managementForm.patchValue({
          detalleAlergias: updated.detalleAlergias ?? '',
          detallePatologia: updated.detallePatologia ?? ''
        }, { emitEvent: false });
        this.savingFlag.set(false);
      },
      error: error => {
        // Se recarga el paciente guardado para que la casilla vuelva a su estado real.
        this.patient.set({ ...patient });
        this.savingFlag.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo guardar la alerta.'));
      }
    });
  }

  /** Estado actual de una bandera clínica del paciente. */
  flagValue(patient: PacienteClinica, flag: PatientFlag): boolean {
    return flag === 'allergies' ? patient.alergias
      : flag === 'nervousHandling' ? patient.manejoNervioso
      : patient.patologiaCronica;
  }

  addClinicalAlert(): void {
    const patient = this.patient();
    const label = this.alertDraft.value.trim();
    if (!patient || !label || this.savingAlert()) return;
    const alertKey = label.normalize('NFD')
      .replace(/[\u0300-\u036f]/g, '')
      .toUpperCase()
      .replace(/[^A-Z0-9]+/g, '_')
      .replace(/^_|_$/g, '')
      .slice(0, 60);
    this.savingAlert.set(true);
    this.patientsService.addAlert(patient.id, alertKey, label).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: () => {
        this.savingAlert.set(false);
        this.success.set('Alerta clínica añadida.');
        this.load(patient.id);
      },
      error: error => {
        this.savingAlert.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo añadir la alerta.'));
      }
    });
  }

  removeClinicalAlert(alertId: number): void {
    const patient = this.patient();
    if (!patient) return;
    this.patientsService.removeAlert(patient.id, alertId).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: () => {
        this.success.set('Alerta clínica eliminada.');
        this.load(patient.id);
      },
      error: error => this.error.set(httpErrorMessage(error, 'No se pudo eliminar la alerta.'))
    });
  }

  confirmDeceased(): void {
    const patient = this.patient();
    if (!patient || patient.fallecido) return;
    if (!window.confirm(`¿Confirmas que ${patient.nombre} debe marcarse como fallecido o dado de baja?`)) return;
    if (!window.confirm('Esta acción cancela avisos futuros y no se puede deshacer desde esta ficha. ¿Continuar?')) return;
    this.patientsService.markDeceased(patient.id).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: updated => {
        this.patient.set(updated);
        this.success.set('Paciente marcado como fallecido. Se cancelaron sus avisos pendientes.');
        this.load(patient.id);
      },
      error: error => this.error.set(httpErrorMessage(error, 'No se pudo completar la baja.'))
    });
  }

  deleteSoapConsultation(consultation: ConsultaSoap): void {
    const patient = this.patient();
    if (!patient) return;
    this.confirmDestructiveAction({
      title: 'Eliminar consulta SOAP',
      description: 'La consulta dejará de mostrarse en el historial. Esta acción no modifica al resto de consultas.',
      confirmLabel: 'Eliminar consulta'
    }, () => this.patientsService.deleteSoapConsultation(patient.id, consultation.id), () => {
      const remaining = this.consultations().filter(item => item.id !== consultation.id);
      this.consultations.set(remaining);
      if (consultation.weightKg !== null && consultation.weightKg !== undefined) {
        const latestWeight = remaining.find(item =>
          item.weightKg !== null && item.weightKg !== undefined && item.weightKg > 0
        )?.weightKg;
        this.patient.update(current => current ? {
          ...current,
          pesoInicial: latestWeight,
          unidadPeso: latestWeight === undefined ? current.unidadPeso : 'kg'
        } : current);
        this.managementForm.controls.weight.setValue(latestWeight ?? null);
      }
      this.toastService.success('Consulta eliminada.');
    });
  }

  deletePatient(): void {
    const patient = this.patient();
    if (!patient) return;
    this.confirmDestructiveAction({
      title: 'Eliminar mascota',
      description: 'Sus consultas SOAP y avisos pendientes futuros se retirarán del portal. El tutor y sus datos se conservarán.',
      confirmLabel: 'Eliminar mascota',
      requireConfirmationText: patient.nombre
    }, () => this.patientsService.deletePatient(patient.id), () => {
      this.toastService.success('Mascota eliminada del directorio.');
      void this.router.navigateByUrl('/clinica/pacientes');
    });
  }

  private load(patientId: number): void {
    this.loading.set(true);
    this.error.set('');
    this.vaccineLoading.set(true);
    this.vaccineError.set('');
    this.patientLoadRequests.next(patientId);
  }

  private validateSelectedFile(file: File | null): void {
    this.attachmentError.set('');
    if (!file) return;
    const allowedTypes = ['image/png', 'image/jpeg', 'image/webp', 'application/pdf'];
    if (!allowedTypes.includes(file.type)) {
      this.attachmentError.set('Formato no permitido. Selecciona un PNG, JPG, WEBP o PDF.');
      this.selectedAttachmentFile.set(null);
      return;
    }
    if (file.size === 0) {
      this.attachmentError.set('El archivo está vacío.');
      this.selectedAttachmentFile.set(null);
      return;
    }
    if (file.size > 10 * 1024 * 1024) {
      this.attachmentError.set('El archivo supera el límite de 10 MB.');
      this.selectedAttachmentFile.set(null);
      return;
    }
    this.selectedAttachmentFile.set(file);
  }

  private setHistoryAttachments(attachments: HistorialAdjunto[]): void {
    this.historyAttachments.set(attachments);
    for (const attachment of attachments) {
      if (attachment.mime.startsWith('image/')) this.loadAttachmentPreview(attachment);
    }
  }

  private loadAttachmentPreview(attachment: HistorialAdjunto): void {
    if (!attachment.mime.startsWith('image/') || this.previewObjectUrls.has(attachment.id)) return;
    this.patientsService.downloadHistoryAttachment(attachment.id).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: blob => {
        const objectUrl = URL.createObjectURL(blob);
        if (!this.historyAttachments().some(item => item.id === attachment.id)) {
          URL.revokeObjectURL(objectUrl);
          return;
        }
        this.setPreviewUrl(attachment.id, objectUrl);
      },
      error: error => this.toastService.error(httpErrorMessage(
        error, `No se pudo cargar la miniatura de "${attachment.name}".`
      ))
    });
  }

  private setPreviewUrl(attachmentId: number, objectUrl: string): void {
    this.revokePreviewUrl(attachmentId);
    this.previewObjectUrls.set(attachmentId, objectUrl);
    this.attachmentPreviewUrls.update(urls => ({ ...urls, [attachmentId]: objectUrl }));
  }

  private revokePreviewUrl(attachmentId: number): void {
    const objectUrl = this.previewObjectUrls.get(attachmentId);
    if (objectUrl) URL.revokeObjectURL(objectUrl);
    this.previewObjectUrls.delete(attachmentId);
    this.attachmentPreviewUrls.update(urls => {
      const { [attachmentId]: removed, ...remaining } = urls;
      return remaining;
    });
  }

  private clearAttachmentUrls(): void {
    for (const objectUrl of this.previewObjectUrls.values()) URL.revokeObjectURL(objectUrl);
    this.previewObjectUrls.clear();
    this.attachmentPreviewUrls.set({});
    if (this.viewerObjectUrl) URL.revokeObjectURL(this.viewerObjectUrl);
    this.viewerObjectUrl = null;
    this.viewerAttachment.set(null);
    this.viewerImageUrl.set(null);
    this.viewerPdfUrl.set(null);
  }

  private upsertVaccine(vaccine: ClinicaVacuna): void {
    this.vaccines.update(current => {
      const existing = current.some(item => item.id === vaccine.id);
      return existing
        ? current.map(item => item.id === vaccine.id ? vaccine : item)
        : [vaccine, ...current];
    });
  }

  private useMedication(
    patientId: number, line: MedicationLine
  ): void {
    this.medicationService.use(patientId, [{
      medicationId: line.medicationId, qty: line.qty
    }]).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: response => {
        if (response.warnings.length > 0) this.toastService.error(response.warnings.join(' · '));
      },
      error: error => this.toastService.error(httpErrorMessage(
        error, 'La vacuna se guardó, pero no se pudo registrar el consumo de medicamento.'
      ))
    });
  }

  private loadVeterinarians(): void {
    if (this.veterinarians().length > 0 || this.loadingVeterinarians()) return;
    this.loadingVeterinarians.set(true);
    this.patientsService.findVeterinarians().pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: veterinarians => {
        this.veterinarians.set(veterinarians);
        const selected = this.consultationForm.controls.vetId.value;
        if (!selected || !veterinarians.some(vet => vet.vetId === selected)) {
          this.consultationForm.controls.vetId.setValue(veterinarians[0]?.vetId ?? null);
          this.consultationForm.controls.vetId.markAsPristine();
        }
        this.loadingVeterinarians.set(false);
      },
      error: error => {
        this.loadingVeterinarians.set(false);
        this.consultationError.set(httpErrorMessage(
          error, 'No se pudo cargar el listado de veterinarios.'
        ));
      }
    });
  }

  private findAllNotices(): Observable<AvisoClinico[]> {
    return this.noticesService.find(0, 100).pipe(
      expand((page: AvisoPage) =>
        page.page + 1 < page.totalPages
          ? this.noticesService.find(page.page + 1, 100)
          : EMPTY
      ),
      reduce((all: AvisoClinico[], page: AvisoPage) => [...all, ...page.content], [])
    );
  }

  private confirmDestructiveAction(
    data: Omit<ConfirmDialogData, 'onConfirm'>,
    onConfirm: () => Observable<void>,
    onSuccess: () => void
  ): void {
    const dialogRef = this.dialog.open<boolean, ConfirmDialogData, ConfirmDialogComponent>(
      ConfirmDialogComponent,
      {
        data: { ...data, onConfirm },
        role: 'alertdialog',
        ariaLabelledBy: 'confirm-dialog-title',
        ariaDescribedBy: 'confirm-dialog-description',
        ariaModal: true,
        disableClose: true,
        hasBackdrop: true,
        backdropClass: 'clinic-confirm-backdrop'
      }
    );
    dialogRef.closed.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(result => {
      if (result === true) onSuccess();
    });
  }

  private localDate(): string {
    const date = new Date();
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }

}
