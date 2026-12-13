export type CategoriaAvisoClinico = 'VACUNACION' | 'TRATAMIENTO' | 'REVISION' | 'ESTACIONAL';
export type EstadoAvisoClinico =
  | 'PENDIENTE'
  | 'INTENTADO'
  | 'CONTACTADO'
  | 'CITA_AGENDADA'
  | 'POSPUESTA'
  | 'COMPLETADO'
  | 'DESCARTADA';
export type MotivoDescarteAviso =
  | 'YA_REALIZADO'
  | 'CAMBIO_CRITERIO'
  | 'PROPIETARIO_RECHAZO'
  | 'FALLECIMIENTO_BAJA'
  | 'OTRO';
/** Cola de trabajo: se reparte por fecha y estado, no por filtros sueltos. */
export type VistaAviso = 'VENCIDOS' | 'HOY' | 'SEMANA' | 'DESPUES' | 'CON_CITA' | 'ARCHIVO' | 'ABIERTOS';

export const CATEGORIA_AVISO_LABEL: Record<CategoriaAvisoClinico, string> = {
  VACUNACION: 'Vacunación',
  TRATAMIENTO: 'Tratamiento',
  REVISION: 'Revisión',
  ESTACIONAL: 'Estacional'
};

export const ESTADO_AVISO_LABEL: Record<EstadoAvisoClinico, string> = {
  PENDIENTE: 'Pendiente',
  INTENTADO: 'Sin respuesta',
  CONTACTADO: 'Contactado',
  CITA_AGENDADA: 'Con cita',
  POSPUESTA: 'Pospuesto',
  COMPLETADO: 'Hecho',
  DESCARTADA: 'Descartado'
};

export const MOTIVO_DESCARTE_LABEL: Record<MotivoDescarteAviso, string> = {
  YA_REALIZADO: 'Ya realizado',
  CAMBIO_CRITERIO: 'Cambio de criterio',
  PROPIETARIO_RECHAZO: 'El tutor lo rechaza',
  FALLECIMIENTO_BAJA: 'Fallecimiento / baja',
  OTRO: 'Otro'
};

export interface AvisoClinico {
  id: number;
  clinicaId: number;
  pacienteId: number;
  propietarioId: number;
  nombrePaciente: string;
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
  motivoDescarte?: MotivoDescarteAviso;
  discardReason?: string;
  discardedAt?: string;
  vaccineId?: number;
  citaId?: number;
  citaFecha?: string;
}

export interface AvisoPage {
  content: AvisoClinico[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface AvisoResumen {
  vencidos: number;
  hoy: number;
  semana: number;
  despues: number;
  conCita: number;
  archivo: number;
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
}
