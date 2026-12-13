import { EstadoAvisoClinico } from './aviso-clinico.models';

export interface ClinicaVacuna {
  id: number;
  patientId: number;
  vaccineName: string;
  vaccineDate: string;
  lotNumber?: string;
  lotExpirationDate?: string;
  nextDoseDate?: string;
  vetId?: number;
  vetName?: string;
  notes?: string;
  medicationId?: number;
  medicationQty?: number;
  /** Seguimiento de la próxima dosis: vive en Avisos, aquí solo se lee. */
  avisoId?: number;
  avisoEstado?: EstadoAvisoClinico;
  avisoFecha?: string;
}

export interface ClinicaVacunaRequest {
  vaccineName: string;
  vaccineDate: string;
  lotNumber?: string;
  lotExpirationDate?: string;
  nextDoseDate?: string;
  vetId?: number;
  notes?: string;
  medicationId?: number;
  medicationQty?: number;
}
