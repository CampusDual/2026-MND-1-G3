import { ChangeDetectionStrategy, Component, computed, DestroyRef, HostListener, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { A11yModule } from '@angular/cdk/a11y';
import { Dialog } from '@angular/cdk/dialog';
import { CommonModule } from '@angular/common';
import {
  AbstractControl, FormControl, FormGroup, NonNullableFormBuilder, ReactiveFormsModule, Validators
} from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { EMPTY, Observable, Subject, catchError, forkJoin, map, of, switchMap } from 'rxjs';
import {
  AvisoClinico, CATEGORIA_AVISO_LABEL, CategoriaAvisoClinico, ESTADO_AVISO_LABEL
} from '../core/aviso-clinico.models';
import { AvisoClinicoService } from '../core/aviso-clinico.service';
import { APPOINTMENT_STATUS_LABELS, ClinicaCita, appointmentStatusMessage, isLive } from '../core/clinica-agenda.models';
import { ClinicaAgendaService } from '../core/clinica-agenda.service';
import { ClinicaVacuna, ClinicaVacunaRequest } from '../core/clinica-vacuna.models';
import { ClinicaVacunaService } from '../core/clinica-vacuna.service';
import { ClinicaPacienteService } from '../core/clinica-paciente.service';
import { PropietarioClinica } from '../core/clinica-paciente.models';
import {
  ConsultaSoap, EspecieMascota, EstadoEsterilizacion, PacienteClinica, SexoMascota, UpdatePatientRequest, Veterinarian
} from '../core/clinica-paciente.models';

/** Banderas clínicas marcadas en el alta que se pueden activar o desactivar desde la ficha. */
type PatientFlag = 'allergies' | 'nervousHandling' | 'chronicCondition';
import { httpErrorMessage } from '../core/http-error-message';
import { ToastService } from '../core/toast.service';
import { OwnerEditorComponent } from '../shared/owner-editor/owner-editor.component';
import { PatientPrescriptionsComponent } from '../shared/patient-prescriptions/patient-prescriptions.component';
import { PatientAttachmentsComponent } from '../shared/patient-attachments/patient-attachments.component';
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
  LucideBird, LucideStethoscope, LucideTrash2, LucidePencil, LucideCalendarDays
} from '@lucide/angular';

/** Ficha clínica del paciente, historial SOAP y avisos asociados. */
@Component({
  selector: 'app-clinica-paciente-ficha',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    OwnerEditorComponent,
    PatientPrescriptionsComponent,
    PatientAttachmentsComponent,
    CommonModule, ReactiveFormsModule, RouterLink, A11yModule,
    MedicationPickerComponent, MedicationLinesComponent,
    LucideAlertTriangle, LucideCake, LucideCat, LucideDog, LucideMicroscope,
    LucidePawPrint, LucidePhone, LucideRabbit, LucideScale, LucideSyringe,
    LucideBird, LucideStethoscope, LucideTrash2, LucidePencil, LucideCalendarDays
  ],
  templateUrl: './clinica-paciente-ficha.component.html',
  styleUrl: './clinica-paciente-ficha.component.scss'
})
export class ClinicaPacienteFichaComponent {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly dialog = inject(Dialog);
  private readonly patientsService = inject(ClinicaPacienteService);
  private readonly noticesService = inject(AvisoClinicoService);
  private readonly agendaService = inject(ClinicaAgendaService);
  private readonly vaccinesService = inject(ClinicaVacunaService);
  private readonly medicationService = inject(MedicationService);
  private readonly toastService = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly formBuilder = inject(NonNullableFormBuilder);
  readonly returnParams: Record<string, string> = {};
  readonly patientId = signal<number | null>(null);

  readonly patient = signal<PacienteClinica | null>(null);
  /** Razas sugeridas para la especie del paciente; el campo sigue siendo de texto libre. */
  readonly breedOptions = signal<string[]>([]);
  private breedOptionsSpecies: EspecieMascota | null = null;
  readonly consultations = signal<ConsultaSoap[]>([]);
  readonly notices = signal<AvisoClinico[]>([]);
  readonly vaccines = signal<ClinicaVacuna[]>([]);
  /** Los avisos de próxima dosis ya salen en la fila de su vacuna: aquí solo los manuales. */
  readonly manualNotices = computed(() => this.notices().filter(notice => notice.vaccineId == null));
  readonly appointments = signal<ClinicaCita[]>([]);
  /** Cita que se está atendiendo en el formulario de consulta abierto; al guardar queda completada. */
  readonly attending = signal<ClinicaCita | null>(null);
  private pendingAttend: number | null = null;
  /** La cita en consulta, si la hay, o la programada más cercana que no ha terminado. */
  readonly nextAppointment = computed(() => {
    const now = Date.now();
    const rank = (item: ClinicaCita) => item.status === 'IN_PROGRESS' ? 0 : 1;
    return this.appointments()
      .filter(item => item.status === 'IN_PROGRESS' || (item.status === 'SCHEDULED' && this.endOf(item) >= now))
      .sort((a, b) => rank(a) - rank(b) || a.startsAt.localeCompare(b.startsAt))[0] ?? null;
  });
  readonly changingAppointment = signal(false);
  readonly vaccineLoading = signal(false);
  readonly vaccineError = signal('');
  readonly vaccineSaving = signal(false);
  readonly vaccineFormOpen = signal(false);
  readonly editingVaccineId = signal<number | null>(null);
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
  readonly activeTab = signal<'soap' | 'appointments' | 'vaccines' | 'management' | 'files' | 'prescriptions'>('soap');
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
    weightKg: ['', [Validators.pattern(/^(?:\d{1,5}(?:[.,]\d{1,3})?|[.,]\d{1,3})?$/)]],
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
    weight: new FormControl<number | null>(null, [Validators.min(0.01)])
  });
  readonly alertDraft = new FormControl('', { nonNullable: true, validators: [Validators.maxLength(60)] });
  /** Sugerencias fijas más las alertas ya usadas en la clínica; el campo sigue siendo de texto libre. */
  readonly alertSuggestions = signal<string[]>([...this.alertOptions]);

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
  });
  private readonly patientLoadRequests = new Subject<number | null>();

  constructor() {
    this.patientLoadRequests.pipe(
      switchMap(patientId => patientId === null ? EMPTY : forkJoin({
          patient: this.patientsService.findPaciente(patientId),
          consultations: this.patientsService.findSoapConsultations(patientId),
          notices: this.findPatientNotices(patientId),
          appointments: this.agendaService.findByPatient(patientId).pipe(catchError(() => of<ClinicaCita[]>([]))),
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
        this.notices.set(data.notices);
        this.vaccines.set(data.vaccines);
        this.appointments.set(data.appointments);
        this.vaccineLoading.set(false);
        this.managementForm.patchValue({
          name: data.patient.nombre,
          sex: data.patient.sexo,
          // Con edad estimada no hay fecha exacta que mostrar; el campo queda vacío hasta que se indique.
          birthDate: data.patient.fechaNacimientoEstimada ? '' : data.patient.fechaNacimiento ?? '',
          breed: data.patient.raza ?? '',
          microchip: data.patient.microchip ?? '',
          sterilization: data.patient.esterilizado,
          weight: data.patient.pesoInicial ?? null
        }, { emitEvent: false });
        this.loading.set(false);
        this.startPendingAttendance();
      },
      error: error => {
        this.loading.set(false);
        this.vaccineLoading.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo cargar la ficha completa del paciente.'));
      }
    });
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(params => {
      const attend = params.get('atender');
      if (attend !== null && /^\d+$/.test(attend)) this.pendingAttend = Number(attend);
      Object.assign(this.returnParams, params.keys.filter(key => key !== 'atender').reduce<Record<string, string>>((result, key) => {
        const value = params.get(key);
        if (value !== null) result[key] = value;
        return result;
      }, {}));
    });
    this.route.paramMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(params => {
      const id = Number(params.get('id'));
      this.patientId.set(Number.isInteger(id) && id >= 0 ? id : null);
      this.patient.set(null);
      this.consultations.set([]);
      this.notices.set([]);
      this.vaccines.set([]);
      this.appointments.set([]);
      if (this.patientId() === null) {
        this.loading.set(false);
        this.error.set('El identificador del paciente no es válido.');
        this.patientLoadRequests.next(null);
        return;
      }
      const currentPatientId = this.patientId();
      if (currentPatientId !== null) this.load(currentPatientId);
    });
  }

  openConsultationForm(appointment?: ClinicaCita): void {
    this.attending.set(appointment ?? null);
    this.activeTab.set('soap');
    this.consultationError.set('');
    this.consultationForm.reset({
      vetId: this.veterinarians()[0]?.vetId ?? null,
      weightKg: this.patientWeightKg() === null ? '' : String(this.usesGrams()
        ? Math.round(this.patientWeightKg()! * 1000) : this.patientWeightKg()),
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
      notes: vaccine?.notes ?? ''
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
    if (patientId === null || this.vaccineSaving()) return;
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
        if (vaccineId === null && medicationLine) this.useMedication(patientId, medicationLine);
      },
      error: error => {
        this.vaccineSaving.set(false);
        this.vaccineError.set(httpErrorMessage(error, 'No se pudo guardar la vacuna.'));
      }
    });
  }

  deleteVaccine(vaccine: ClinicaVacuna): void {
    const patientId = this.patientId();
    if (patientId === null) return;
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

  appointmentStatusLabel(item: ClinicaCita): string {
    return APPOINTMENT_STATUS_LABELS[item.status];
  }

  /** Programada cuya hora de fin ya pasó, o en consulta desde un día anterior: nadie la cerró. */
  isUnclosed(item: ClinicaCita): boolean {
    if (item.status === 'IN_PROGRESS') return item.startsAt.slice(0, 10) < this.today;
    return item.status === 'SCHEDULED' && this.endOf(item) < Date.now();
  }

  /** Cita viva (programada o en consulta): la única que se puede editar, cerrar o cancelar. */
  isOpen(item: ClinicaCita): boolean {
    return isLive(item.status);
  }

  /** «Completar» o «No vino» una cita que ya pasó y nadie cerró, sin salir de la ficha. */
  closeAppointment(item: ClinicaCita, status: 'COMPLETED' | 'NO_SHOW'): void {
    this.changeAppointment(item, status);
  }

  /** Cancelar pide confirmación: desde la ficha no hay «Reactivar» (se hace en la Agenda). */
  cancelAppointment(item: ClinicaCita): void {
    this.confirmDestructiveAction({
      title: 'Cancelar cita',
      description: `La cita «${item.title}» de ${item.patientName} se cancelará. Podrás reactivarla desde la Agenda.`,
      confirmLabel: 'Sí, cancelar cita'
    }, () => this.agendaService.changeStatus(item.id, 'CANCELLED').pipe(map(() => undefined)), () => {
      this.toastService.success(appointmentStatusMessage(item, 'CANCELLED'));
      this.refreshAfterAttendance(item.patientId);
    });
  }

  /** Cita programada de hoy: se puede atender desde la ficha (pasa a «En consulta»). */
  canAttend(item: ClinicaCita): boolean {
    return item.status === 'SCHEDULED' && item.startsAt.startsWith(this.today);
  }

  /** «Atender»: la cita pasa a «En consulta» sin salir de la ficha. La consulta se escribe al completarla. */
  startAttending(item: ClinicaCita): void {
    this.changeAppointment(item, 'IN_PROGRESS');
  }

  /** Una visita sin informe (solo vacuna, corte de uñas...) se cierra sin abrir la consulta. */
  closeWithoutConsultation(item: ClinicaCita): void {
    this.changeAppointment(item, 'COMPLETED', 'Cita completada sin consulta.');
  }

  private changeAppointment(
    item: ClinicaCita, status: ClinicaCita['status'], message = appointmentStatusMessage(item, status)
  ): void {
    if (this.changingAppointment()) return;
    this.changingAppointment.set(true);
    this.agendaService.changeStatus(item.id, status).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.changingAppointment.set(false);
        this.toastService.success(message);
        this.refreshAfterAttendance(item.patientId);
      },
      error: error => {
        this.changingAppointment.set(false);
        this.toastService.error(httpErrorMessage(error, 'No se pudo actualizar la cita.'));
      }
    });
  }

  noticeStateLabel(notice: Pick<AvisoClinico, 'estado'> | { avisoEstado?: AvisoClinico['estado'] }): string {
    const state = 'estado' in notice ? notice.estado : notice.avisoEstado;
    return state ? ESTADO_AVISO_LABEL[state] : '';
  }

  categoryLabel(category: CategoriaAvisoClinico): string {
    return CATEGORIA_AVISO_LABEL[category];
  }

  closeNoticeForm(): void {
    this.showNoticeForm.set(false);
  }

  closeConsultationForm(): void {
    this.showConsultationForm.set(false);
    this.attending.set(null);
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
      !consultation.annulled && consultation.weightKg !== null && consultation.weightKg !== undefined && consultation.weightKg > 0
    )?.weightKg;
    if (latestSoapWeight !== undefined) return Math.round((latestSoapWeight + Number.EPSILON) * 1000) / 1000;
    const patient = this.patient();
    if (!patient?.pesoInicial || patient.pesoInicial <= 0) return null;
    const weightKg = patient.unidadPeso === 'g'
      ? patient.pesoInicial / 1000
      : patient.pesoInicial;
    return Math.round((weightKg + Number.EPSILON) * 1000) / 1000;
  }

  /** Aves y exóticos se pesan en gramos; perros y gatos en kg. */
  usesGrams(): boolean {
    const species = this.patient()?.especie;
    return species === 'PAJARO' || species === 'OTRO';
  }

  /** Recibe el peso en kg y lo muestra en la unidad de la especie. */
  weightLabel(weight: number | null | undefined): string {
    if (weight === null || weight === undefined || weight <= 0) return 'Sin peso';
    if (this.usesGrams()) return `${new Intl.NumberFormat('es-ES', { maximumFractionDigits: 0 }).format(weight * 1000)} g`;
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
      this.consultationError.set('Escribe contenido en al menos un campo de la consulta.');
      return;
    }
    const grams = this.usesGrams();
    const typedWeight = form.weightKg.trim()
      ? Number(form.weightKg.trim().replace(',', '.'))
      : undefined;
    // La consulta siempre se guarda en kg; en aves y exóticos se escribe en gramos.
    const normalizedWeight = typedWeight === undefined ? undefined
      : grams ? Math.round(typedWeight) / 1000 : typedWeight;
    if (normalizedWeight !== undefined && (!Number.isFinite(normalizedWeight)
      || normalizedWeight <= 0 || normalizedWeight > (grams ? 50 : 500))) {
      this.consultationError.set(grams
        ? 'El peso debe ser mayor que cero y no superar 50 000 g.'
        : 'El peso debe ser mayor que cero y no superar 500 kg.');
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
      plan: form.plan.trim() || undefined,
      citaId: this.attending()?.id
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: consultation => {
        this.consultations.update(current => [consultation, ...current]);
        if (normalizedWeight !== undefined) {
          this.patient.update(current => current ? {
            ...current,
            pesoInicial: grams ? Math.round(normalizedWeight * 1000) : normalizedWeight,
            unidadPeso: grams ? 'g' : 'kg'
          } : current);
          this.managementForm.controls.weight.setValue(grams ? Math.round(normalizedWeight * 1000) : normalizedWeight);
        }
        const attended = this.attending() !== null;
        this.savingConsultation.set(false);
        this.closeConsultationForm();
        this.success.set(attended
          ? 'Consulta registrada. La cita queda completada.' : 'Consulta registrada correctamente.');
        if (attended) this.refreshAfterAttendance(patient.id);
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
        this.consultationError.set(httpErrorMessage(error, 'No se pudo guardar la consulta.'));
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

  selectTab(tab: 'soap' | 'appointments' | 'vaccines' | 'management' | 'files' | 'prescriptions'): void {
    this.activeTab.set(tab);
    if (tab === 'management') this.loadAlertSuggestions();
    const species = this.patient()?.especie;
    if (tab === 'management' && species && species !== this.breedOptionsSpecies) {
      this.breedOptionsSpecies = species;
      this.patientsService.razas(species).pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({ next: breeds => this.breedOptions.set(breeds), error: () => this.breedOptionsSpecies = null });
    }
    this.error.set('');
  }

  onOwnerSaved(owner: PropietarioClinica): void {
    this.patient.update(patient => patient ? { ...patient, propietario: owner } : patient);
  }

  retryLoad(): void {
    const patientId = this.patientId();
    if (patientId === null) {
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
      // Cadena vacía = quitar el dato; omitirlo lo deja como está.
      breed: form.breed.trim(),
      microchip: form.microchip.trim(),
      sterilization: form.sterilization,
      weight: form.weight ?? undefined,
      name: form.name.trim(),
      sex: form.sex,
      birthDate: form.birthDate || undefined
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
    const typed = this.alertDraft.value.trim();
    if (!patient || !typed || this.savingAlert()) return;
    const alertKey = this.alertKey(typed);
    if (alertKey.length < 2) {
      this.error.set('La alerta debe tener al menos dos letras o números.');
      return;
    }
    // Si coincide con una sugerencia (sin tildes ni mayúsculas) se usa la sugerencia, para no duplicar variantes.
    const label = this.alertSuggestions().find(option => this.alertKey(option) === alertKey) ?? typed;
    this.error.set('');
    this.savingAlert.set(true);
    this.patientsService.addAlert(patient.id, alertKey, label).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: () => {
        this.savingAlert.set(false);
        this.success.set('Alerta clínica añadida.');
        this.alertDraft.setValue('');
        this.loadAlertSuggestions();
        this.load(patient.id);
      },
      error: error => {
        this.savingAlert.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo añadir la alerta.'));
      }
    });
  }

  private alertKey(text: string): string {
    return text.normalize('NFD')
      .replace(/[\u0300-\u036f]/g, '')
      .toUpperCase()
      .replace(/[^A-Z0-9]+/g, '_')
      .replace(/^_|_$/g, '')
      .slice(0, 60);
  }

  private loadAlertSuggestions(): void {
    this.patientsService.alertLabels().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: labels => {
        const seen = new Set<string>();
        this.alertSuggestions.set([...this.alertOptions, ...labels].filter(label => {
          const key = this.alertKey(label);
          return !seen.has(key) && !!seen.add(key);
        }));
      },
      error: () => undefined // sin la lista se siguen ofreciendo las sugerencias fijas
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
        this.success.set('Paciente marcado como fallecido. Sus avisos pendientes pasaron al archivo.');
        this.load(patient.id);
      },
      error: error => this.error.set(httpErrorMessage(error, 'No se pudo completar la baja.'))
    });
  }

  reactivatePatient(): void {
    const patient = this.patient();
    if (!patient || !patient.fallecido) return;
    if (!window.confirm(`¿Reactivar a ${patient.nombre}? Volverá a estar activo; los avisos descartados no se restauran.`)) return;
    this.patientsService.reactivate(patient.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => {
        this.patient.set(updated);
        this.success.set('Paciente reactivado.');
        this.load(patient.id);
      },
      error: error => this.error.set(httpErrorMessage(error, 'No se pudo reactivar al paciente.'))
    });
  }

  deleteSoapConsultation(consultation: ConsultaSoap): void {
    const patient = this.patient();
    if (!patient) return;
    this.confirmDestructiveAction({
      title: 'Anular consulta',
      description: 'La consulta quedará en el historial marcada como anulada. Esta acción no modifica al resto.',
      confirmLabel: 'Anular consulta'
    }, () => this.patientsService.deleteSoapConsultation(patient.id, consultation.id), () => {
      this.consultations.update(items => items.map(item =>
        item.id === consultation.id ? { ...item, annulled: true } : item));
      // El peso vigente lo recalcula el servidor.
      this.patientsService.findPaciente(patient.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: updated => {
          this.patient.set(updated);
          this.managementForm.controls.weight.setValue(updated.pesoInicial ?? null);
        },
        error: error => this.toastService.error(httpErrorMessage(error, 'No se pudo actualizar el peso.'))
      });
      this.toastService.success('Consulta anulada.');
    });
  }

  deletePatient(): void {
    const patient = this.patient();
    if (!patient) return;
    this.confirmDestructiveAction({
      title: 'Eliminar mascota',
      description: 'Sus consultas y avisos pendientes futuros se retirarán del portal. El tutor y sus datos se conservarán.',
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

  /** Atender una cita la completa y puede cerrar su aviso: se recargan ambos y los contadores del menú. */
  private refreshAfterAttendance(patientId: number): void {
    this.agendaService.findByPatient(patientId).pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(appointments => this.appointments.set(appointments));
    this.findPatientNotices(patientId).pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(notices => this.notices.set(notices));
    this.noticesService.changes.next();
  }

  /** Llegada desde «Atender» (?atender=id): abre la consulta ligada a esa cita si sigue programada. */
  private startPendingAttendance(): void {
    const id = this.pendingAttend;
    if (id === null) return;
    this.pendingAttend = null;
    void this.router.navigate([], { queryParams: {}, replaceUrl: true });
    const appointment = this.appointments().find(item => item.id === id && isLive(item.status));
    if (appointment && !this.patient()?.fallecido) this.openConsultationForm(appointment);
    else this.toastService.error('Esa cita ya no está pendiente.');
  }

  private endOf(item: ClinicaCita): number {
    return item.endsAt ? Date.parse(item.endsAt) : Date.parse(item.startsAt) + 30 * 60_000;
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

  private findPatientNotices(patientId: number): Observable<AvisoClinico[]> {
    return this.noticesService.find('ABIERTOS', 0, 50, { pacienteId: patientId }).pipe(map(page => page.content));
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

  @HostListener('document:keydown.escape', ['$event'])
  onEscape(event: KeyboardEvent): void {
    if (!this.showConsultationForm()) return;
    event.preventDefault();
    this.requestCloseConsultationForm();
  }
}
