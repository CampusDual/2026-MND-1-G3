export interface ClinicaCita {
  id: number;
  patientId: number;
  patientName: string;
  title: string;
  startsAt: string;
  endsAt?: string;
  notes?: string;
  status: 'SCHEDULED' | 'COMPLETED' | 'CANCELLED';
}

export interface ClinicaCitaRequest {
  patientId: number;
  title: string;
  startsAt: string;
  endsAt?: string;
  notes?: string;
  status: 'SCHEDULED' | 'COMPLETED' | 'CANCELLED';
}
