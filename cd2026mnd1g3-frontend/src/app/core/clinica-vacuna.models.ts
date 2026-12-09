export type ClinicAlertStatus = 'ACTIVE' | 'DISCARDED' | 'COMPLETED';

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
  alertStatus: ClinicAlertStatus;
  discardReason?: string;
  discardedAt?: string;
  medicationId?: number;
  medicationQty?: number;
}

export interface ClinicaVacunaRequest {
  vaccineName: string;
  vaccineDate: string;
  lotNumber?: string;
  lotExpirationDate?: string;
  nextDoseDate?: string;
  vetId?: number;
  notes?: string;
  alertStatus: ClinicAlertStatus;
  discardReason?: string;
  medicationId?: number;
  medicationQty?: number;
}
