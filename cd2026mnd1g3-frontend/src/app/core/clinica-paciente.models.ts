export type EspecieMascota = 'PERRO' | 'GATO' | 'PAJARO' | 'OTRO';
export type SexoMascota = 'MACHO' | 'HEMBRA' | 'DESCONOCIDO';
export type EstadoEsterilizacion = 'SI' | 'NO' | 'DESCONOCIDO';
export type EstadoPaciente = 'ACTIVO' | 'INACTIVO';

export interface PropietarioClinica {
  id: number;
  nombre: string;
  apellidos: string;
  dniNif?: string;
  telefono: string;
  email?: string;
  notificacionesInternas: boolean;
  mascotasTotales?: number;
}

export interface PacienteClinica {
  id: number;
  clinicaId: number;
  propietarioId: number;
  nombre: string;
  especie: EspecieMascota;
  raza?: string;
  microchip?: string;
  fechaNacimiento?: string;
  fechaNacimientoEstimada: boolean;
  edadAproxAnos?: number;
  edadAproxMeses?: number;
  sexo: SexoMascota;
  esterilizado: EstadoEsterilizacion;
  pesoInicial?: number;
  unidadPeso?: 'kg' | 'g';
  alergias: boolean;
  detalleAlergias?: string;
  manejoNervioso: boolean;
  patologiaCronica: boolean;
  detallePatologia?: string;
  notaBanderas?: string;
  estadoPaciente: EstadoPaciente;
  propietario: PropietarioClinica;
  fallecido: boolean;
  alertasClinicas: AlertaClinica[];
}

export interface AlertaClinica {
  id: number;
  alertKey: string;
  label: string;
}

export interface PropietarioDirectory {
  ownerId: number;
  firstName: string;
  lastName: string;
  nationalId?: string;
  phone: string;
  email?: string;
  pets: Array<{ patientId: number; name: string; deceased: boolean }>;
}

export interface ClinicPatientCounts {
  all: number;
  withAlerts: number;
  deceased: number;
}

export interface AltaPropietarioRequest {
  nombre: string;
  apellidos: string;
  dniNif?: string;
  telefono: string;
  email?: string;
}

export interface AltaPacienteRequest {
  clienteExistenteId?: number;
  nuevoCliente?: AltaPropietarioRequest;
  nombre: string;
  especie: EspecieMascota;
  raza?: string;
  microchip?: string;
  sinMicrochip: boolean;
  fechaNacimiento?: string;
  fechaNacimientoEstimada: boolean;
  edadAproxAnos?: number;
  edadAproxMeses?: number;
  sexo: SexoMascota;
  esterilizado: EstadoEsterilizacion;
  pesoInicial?: number;
  alergias: boolean;
  detalleAlergias?: string;
  manejoNervioso: boolean;
  patologiaCronica: boolean;
  detallePatologia?: string;
  notaBanderas?: string;
}

/** breed, microchip y weight se sustituyen siempre; el resto, si se omite, no cambia. */
export interface UpdatePatientRequest {
  breed?: string;
  microchip?: string;
  sterilization: EstadoEsterilizacion;
  weight?: number;
  name?: string;
  sex?: SexoMascota;
  /** Fecha local en formato yyyy-MM-dd. */
  birthDate?: string;
  allergies?: boolean;
  nervousHandling?: boolean;
  chronicCondition?: boolean;
  detalleAlergias?: string;
  detallePatologia?: string;
}

export interface AltaPacienteResponse {
  paciente: PacienteClinica;
  propietario: PropietarioClinica;
}

export interface PacientePage {
  content: PacienteClinica[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ConsultaClinica {
  id: number;
  clinicaId: number;
  pacienteId: number;
  nombrePaciente: string;
  especie: EspecieMascota;
  raza?: string;
  microchip?: string;
  alergias: boolean;
  detalleAlergias?: string;
  patologiaCronica: boolean;
  detallePatologia?: string;
  propietarioId: number;
  nombrePropietario: string;
  apellidosPropietario: string;
  fechaConsulta: string;
  motivo?: string;
  notas?: string;
  proximaVacuna?: string;
  subjective?: string;
  objective?: string;
  assessment?: string;
  treatmentPlan?: string;
  veterinarianName?: string;
}

export interface AltaConsultaClinicaRequest {
  pacienteId: number;
  fechaConsulta: string;
  motivo?: string;
  notas?: string;
  proximaVacuna?: string;
  subjective?: string;
  objective?: string;
  assessment?: string;
  treatmentPlan?: string;
  veterinarianName?: string;
}

export interface ConsultaSoap {
  id: number;
  patientId: number;
  vetId?: number;
  vetName?: string;
  consultationDate: string;
  weightKg?: number;
  subjective?: string;
  objective?: string;
  analysis?: string;
  plan?: string;
}

export interface HistorialAdjunto {
  id: number;
  name: string;
  mime: 'image/png' | 'image/jpeg' | 'image/webp' | 'application/pdf';
  size: number;
  createdAt: string;
}

export interface CreateConsultaSoapRequest {
  vetId?: number;
  weightKg?: number;
  subjective?: string;
  objective?: string;
  analysis?: string;
  plan?: string;
}

export interface Veterinarian {
  vetId: number;
  fullName: string;
}

export interface RecetaClinica {
  id: number;
  clinicaId: number;
  consultaId: number;
  pacienteId: number;
  nombrePaciente: string;
  medicamentoId?: number;
  loteStockId?: number;
  indicaciones?: string;
  fechaEmision: string;
}

export interface AltaRecetaClinicaRequest {
  consultaId: number;
  pacienteId: number;
  medicamentoId?: number;
  loteStockId?: number;
  indicaciones?: string;
  fechaEmision: string;
}
