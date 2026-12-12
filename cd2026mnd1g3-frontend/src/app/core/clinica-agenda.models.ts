export type AppointmentStatus = 'SCHEDULED' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';

export const APPOINTMENT_STATUS_LABELS: Record<AppointmentStatus, string> = {
  SCHEDULED: 'Programada', COMPLETED: 'Completada', CANCELLED: 'Cancelada', NO_SHOW: 'No vino'
};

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
}

export interface ClinicaCitaRequest {
  vetId?: number;
  patientId: number;
  title: string;
  startsAt: string;
  endsAt?: string;
  notes?: string;
  status: AppointmentStatus;
}
