export interface ClinicaCita {
  id: number;
  patientId: number;
  patientName: string;
  title: string;
  startsAt: string;
  endsAt?: string;
  notes?: string;
  status: 'SCHEDULED' | 'EN_SALA' | 'EN_CONSULTA' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';
  alergias: boolean;
  detalleAlergias?: string;
  patologiaCronica: boolean;
  detallePatologia?: string;
  manejoNervioso: boolean;
  ownerName: string;
  avisoId?: number;
}

export interface ClinicaCitaRequest {
  patientId: number;
  title: string;
  startsAt: string;
  endsAt?: string;
  notes?: string;
  status: ClinicaCita['status'];
  avisoId?: number;
}
