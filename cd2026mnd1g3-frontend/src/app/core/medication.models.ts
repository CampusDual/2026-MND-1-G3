export type MedicationState = 'untracked' | 'out' | 'low' | 'ok';
export type MedicationUnit = 'ud' | 'comprimido' | 'ml' | 'frasco' | 'ampolla' | 'sobre';

export interface Medication {
  id: number;
  name: string;
  unit: MedicationUnit;
  stock: number | null;
  minStock: number | null;
  price: number | null;
  state: MedicationState;
}

export interface MedicationCreateResponse {
  medication: Medication;
  existed: boolean;
}

export interface MedicationLine {
  medicationId: number;
  name: string;
  unit: MedicationUnit;
  qty: number;
  price: number | null;
  stock: number | null;
}

export interface StockMovement {
  id: number;
  medicationId: number;
  delta: number;
  reason: 'USE' | 'IN' | 'ADJUST';
  patientId?: number;
  patientName?: string;
  createdAt: string;
}

export interface MedicationUsageResponse { warnings: string[]; }
