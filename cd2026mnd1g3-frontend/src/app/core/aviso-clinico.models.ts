export type CategoriaAvisoClinico = 'VACUNACION' | 'TRATAMIENTO' | 'REVISION' | 'ESTACIONAL';
export type EstadoAvisoClinico =
  | 'PENDIENTE'
  | 'INTENTADO'
  | 'CONTACTADO'
  | 'CITA_AGENDADA'
  | 'POSPUESTA'
  | 'DESCARTADA'
  | 'COMPLETADO';
export type MotivoDescarteAviso =
  | 'YA_REALIZADO'
  | 'CAMBIO_CRITERIO'
  | 'PROPIETARIO_RECHAZO'
  | 'FALLECIMIENTO_BAJA'
  | 'OTRO';

export interface AvisoClinico {
  id: number;
  clinicaId: number;
  pacienteId: number;
  propietarioId: number;
  nombrePaciente: string;
  alergias: boolean;
  detalleAlergias?: string;
  patologiaCronica: boolean;
  detallePatologia?: string;
  nombrePropietario: string;
  telefonoPropietario?: string;
  emailPropietario?: string;
  categoria: CategoriaAvisoClinico;
  titulo: string;
  detalleClinico?: string;
  fechaObjetivo: string;
  estado: EstadoAvisoClinico;
  intentos: number;
  ultimoIntento?: string;
  ultimoUsuario?: string;
  fechaInicio?: string;
  fechaFin?: string;
  progreso?: string;
  motivoDescarte?: MotivoDescarteAviso;
  activo: boolean;
  alertStatus: 'ACTIVE' | 'DISCARDED' | 'COMPLETED';
  discardReason?: string;
  citaId?: number;
  citaFechaHora?: string;
}

export interface AvisoPage {
  content: AvisoClinico[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ClinicDailyTaskCount {
  pendingToday: number;
}

export interface AvisoClinicoRequest {
  pacienteId: number;
  categoria: CategoriaAvisoClinico;
  titulo: string;
  detalleClinico?: string;
  fechaObjetivo: string;
  fechaInicio?: string;
  fechaFin?: string;
  progreso?: string;
  alertStatus?: 'ACTIVE' | 'DISCARDED' | 'COMPLETED';
  discardReason?: string;
}
