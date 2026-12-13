export type AppointmentStatus = 'SCHEDULED' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';

export const APPOINTMENT_STATUS_LABELS: Record<AppointmentStatus, string> = {
  SCHEDULED: 'Programada', IN_PROGRESS: 'En consulta', COMPLETED: 'Completada', CANCELLED: 'Cancelada',
  NO_SHOW: 'No vino'
};

/** Cita viva: programada o ya en consulta. El resto está cerrada. */
export function isLive(status: AppointmentStatus): boolean {
  return status === 'SCHEDULED' || status === 'IN_PROGRESS';
}

/** Lo que se le dice al usuario al pasar una cita a otro estado (y qué le pasa a su aviso). */
export function appointmentStatusMessage(item: Pick<ClinicaCita, 'status' | 'avisoId' | 'patientName'>, status: AppointmentStatus): string {
  const withNotice = item.avisoId != null;
  switch (status) {
    case 'IN_PROGRESS': return `${item.patientName} pasa a «En consulta».`;
    case 'COMPLETED': return withNotice ? 'Cita completada. El aviso pasa a «Hecho».' : 'Cita completada.';
    case 'NO_SHOW': return withNotice ? 'Marcada como «No vino». El aviso vuelve a «Pendiente».' : 'Marcada como «No vino».';
    case 'CANCELLED': return withNotice ? 'Cita cancelada. El aviso vuelve a «Pendiente».' : 'Cita cancelada.';
    default:
      if (item.status === 'IN_PROGRESS') return 'La cita vuelve a «Programada».';
      return withNotice ? 'Cita reactivada. El aviso pasa a «Con cita».' : 'Cita reactivada.';
  }
}

/** «45 min», «2 h», «1 h 30 min»: así se muestra la duración de una cita. */
export function durationLabel(minutes: number): string {
  if (minutes < 60) return `${minutes} min`;
  const rest = minutes % 60;
  return rest ? `${Math.floor(minutes / 60)} h ${rest} min` : `${minutes / 60} h`;
}

export interface ClinicaCita {
  id: number;
  patientId: number;
  patientName: string;
  title: string;
  startsAt: string;
  endsAt?: string;
  notes?: string;
  status: AppointmentStatus;
  vetId?: number;
  vetName?: string;
  avisoId?: number;
  ownerName?: string;
  ownerPhone?: string;
  avisoTitulo?: string;
}

export interface ClinicaCitaRequest {
  vetId?: number;
  patientId: number;
  title: string;
  startsAt: string;
  endsAt?: string;
  notes?: string;
  status: AppointmentStatus;
  /** Aviso del que nace la cita; solo se envía al crearla. */
  avisoId?: number;
}
