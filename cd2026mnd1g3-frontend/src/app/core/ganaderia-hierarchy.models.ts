export type GanaderiaGroupType = 'SUBTIPO' | 'UBICACION' | 'ESTADO_SANITARIO';
export type GanaderiaSpecies =
  | 'VACUNO_LECHE'
  | 'VACUNO_CEBO'
  | 'OVINO'
  | 'CAPRINO'
  | 'PORCINO'
  | 'MIXTO'
  | 'AVICOLA'
  | 'VACUNO_CARNE';
export const SPECIES_LABELS: Record<GanaderiaSpecies, string> = {
  VACUNO_LECHE: 'Vacuno de leche',
  VACUNO_CEBO: 'Vacuno de cebo',
  VACUNO_CARNE: 'Vacuno de carne',
  OVINO: 'Ovino',
  CAPRINO: 'Caprino',
  PORCINO: 'Porcino',
  MIXTO: 'Mixto',
  AVICOLA: 'Gallinas'
};

/** Etiqueta en castellano de una especie; si llega un código desconocido se muestra tal cual. */
export function speciesLabel(species: string | null | undefined): string {
  return species ? SPECIES_LABELS[species as GanaderiaSpecies] ?? species : '';
}

export type GanaderiaEstadoSanitario =
  | 'SANO'
  | 'EN_TRATAMIENTO'
  | 'EN_RETIRADA_MEDICAMENTO'
  | 'ENFERMO'
  | 'CUARENTENA';

export interface GanaderiaSubtype {
  groupId: string;
  label: string;
  heads: number;
  percentage: number;
}

export interface GanaderiaFarmSummary {
  ownerId: number;
  farmId: number;
  clinicaId: number;
  name: string;
  regaCode: string;
  mainSpecies: GanaderiaSpecies;
  municipality?: string | null;
  totalHeads: number;
  subtypes: GanaderiaSubtype[];
  activeAlerts: number;
  pendingActions: number;
}

export interface GanaderiaGroup {
  groupId: string;
  label: string;
  heads: number;
  percentage: number;
  activeAlerts: number;
  pendingActions: number;
}

export interface GanaderiaAnimal {
  id: number;
  earTag: string;
  name?: string;
  species: string;
  birthDate?: string | null;
  healthStatus: string;
  estadoSanitario?: 'SANO' | 'EN_TRATAMIENTO' | 'EN_RETIRADA_MEDICAMENTO' | 'ENFERMO' | 'CUARENTENA';
  fechaFinRetirada?: string;
  notas?: string;
  farmId: number;
  clinicaId: number;
  subtipo?: string;
  ubicacion?: string;
  cantidadCabezas?: number;
}

export type MotivoBaja = 'MUERTE' | 'VENTA' | 'SACRIFICIO' | 'TRASLADO';

export interface BajaAnimalRequest {
  cabezas?: number | null;
  motivo: MotivoBaja;
  fecha: string;
}

export interface GanaderiaRetirada {
  animalId: number;
  crotal: string;
  nombre?: string;
  subtipo?: string;
  ubicacion?: string;
  /** Vacío si el estado se puso a mano y no hay protocolo detrás. */
  medicamento?: string;
  protocolo?: string;
  /** Lote del medicamento usado, si el protocolo descontó stock. */
  lote?: string;
  fechaInicio?: string;
  fechaFin?: string;
  diasRestantes?: number;
}

export interface GanaderiaAnimalPage {
  content: GanaderiaAnimal[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface GanaderiaFarmPage {
  content: GanaderiaFarmSummary[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface GanaderiaOperacionCampo {
  operationId: string;
  farmId: number;
  animalId?: number;
  tipoOperacion: 'INCIDENCIA' | 'ACTUACION_RAPIDA' | 'VACUNA_BLOQUE' | 'TRATAMIENTO_BLOQUE';
  detalle?: string;
  createdAt: string;
  sincronizada: boolean;
}

export interface GanaderiaOperacionCampoSyncResult {
  operationId: string;
  estado: string;
  /** En una operación RECHAZADA, el motivo. */
  detalle?: string;
}

export interface GanaderiaBulkEstadoRequest {
  animalIds: number[];
  estadoSanitario: GanaderiaEstadoSanitario;
  fechaFinRetirada?: string;
}

export interface GanaderiaBulkProtocoloRequest {
  animalIds: number[];
  eventType: 'VACUNACION' | 'TRATAMIENTO_MEDICO' | 'PARTO' | 'REVISION_PERIODICA';
  title: string;
  applicationDate: string;
  withdrawalDays: number;
  withdrawalEndDate?: string;
  medication?: string;
  nextCycleDays?: number;
  /** Lote del que sale el medicamento y unidades por animal: van juntos o ninguno. */
  loteStockId?: number;
  cantidadPorAnimal?: number;
}

export interface AltaGanaderiaAnimalRequest {
  crotal: string;
  nombre?: string;
  especie?: GanaderiaSpecies;
  subtipo?: string;
  ubicacion?: string;
  estadoSanitario: GanaderiaEstadoSanitario;
  cabezas: number;
}

export interface AltaExplotacionRequest {
  name: string;
  regaCode: string;
  mainSpecies: GanaderiaSpecies;
  municipality?: string;
  managerName?: string;
  veterinarianAssignedPhone?: string;
  notes?: string;
}

export interface ClasificacionGanaderiaRequest {
  animalIds: number[];
  subtipo?: string;
  ubicacion?: string;
  estadoSanitario?: GanaderiaEstadoSanitario;
}

export interface OpcionesClasificacion {
  subtipos: string[];
  ubicaciones: string[];
  subtiposRecomendados: string[];
  ubicacionesRecomendadas: string[];
}
