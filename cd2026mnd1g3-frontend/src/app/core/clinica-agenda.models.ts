export interface ClinicaCita {
  id: number;
  patientId: number;
  patientName: string;
  title: string;
  startsAt: string;
  endsAt?: string;
  notes?: string;
  status: 'SCHEDULED' | 'COMPLETED' | 'CANCELLED';
  alergias: boolean;
  detalleAlergias?: string;
  patologiaCronica: boolean;
  detallePatologia?: string;
}

export interface ClinicaCitaRequest {
  patientId: number;
  title: string;
  startsAt: string;
  endsAt?: string;
  notes?: string;
  status: 'SCHEDULED' | 'COMPLETED' | 'CANCELLED';
}
