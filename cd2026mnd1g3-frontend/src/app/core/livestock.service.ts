import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export type AnimalHealthStatus = 'SANO' | 'EN_TRATAMIENTO' | 'EN_RETIRADA_MEDICAMENTO' | 'ENFERMO' | 'CUARENTENA';
export type ProtocolEventType = 'VACUNACION' | 'TRATAMIENTO_MEDICO' | 'PARTO' | 'REVISION_PERIODICA';
export type DestinatarioRol = 'VETERINARIAN' | 'FARM_MANAGER' | 'CLINIC_ADMIN';
export type TipoAlerta = 'RECORDATORIO_CICLICO' | 'FIN_RETIRADA_MEDICAMENTO' | 'URGENCIA_ANIMAL_ENFERMO' | 'STOCK_BAJO'
  | 'LOTE_POR_CADUCAR' | 'LOTE_CADUCADO' | 'PARTE_GANADERO' | 'MENSAJE_VETERINARIO';
export type TipoMovimiento = 'ENTRADA_COMPRA' | 'SALIDA_GANADERIA' | 'SALIDA_CLINICA' | 'MERMA_CADUCIDAD' | 'AJUSTE_ANULACION';
export type CategoriaPran = 'A' | 'B' | 'C' | 'D';

export interface Farm {
  id?: number;
  name: string;
  regaCode: string;
  mainSpecies: string;
  managerName?: string;
  clinicaId?: number;
  veterinarianAssignedPhone?: string;
}

export interface ProtocolEvent {
  id?: number;
  eventType: ProtocolEventType;
  title: string;
  medication?: string;
  applicationDate: string;
  withdrawalDays: number;
  withdrawalEndDate?: string;
  nextReminderDays?: number;
  nextCycleDays?: number;
  status?: 'PROGRAMADO' | 'APLICADO' | 'PENDIENTE_REVISION' | 'VENCIDO';
  animalId?: number;
  animalEarTag?: string;
  farmId: number;
  loteStockId?: number;
  cantidadUsada?: number;
  /** Número del lote del que salió el medicamento, cuando el protocolo descontó stock. */
  loteNumero?: string;
}
export interface AlertaSistema {
  id: number;
  clinicaId: number;
  destinatarioRol: DestinatarioRol;
  tipoAlerta: TipoAlerta;
  titulo: string;
  mensaje: string;
  fechaProgramada: string;
  leida: boolean;
  confirmadaPorGranja: boolean;
  explotacionId?: number;
  animalId?: number;
  anulada?: boolean;
  anulable?: boolean;
}
export interface Medicamento {
  id: number;
  clinicaId: number;
  nombreComercial: string;
  principioActivo: string;
  especieDestino: string;
  categoriaPran: CategoriaPran;
  diasRetiradaDefecto: number;
  stockMinimoAlerta: number;
}
/** Alta o edición de un medicamento del inventario ganadero. */
export interface MedicamentoRequest {
  nombreComercial: string;
  principioActivo: string;
  especieDestino: string;
  categoriaPran: CategoriaPran;
  diasRetiradaDefecto: number;
  stockMinimoAlerta: number;
}
/** Entrada de unidades: si el número de lote ya existe para el medicamento, se suman a ese lote. */
export interface EntradaStockRequest {
  medicamentoId: number;
  numeroLote: string;
  fechaCaducidad: string;
  proveedor: string;
  cantidad: number;
}
export interface LoteStock {
  id: number;
  medicamentoId: number;
  numeroLote: string;
  fechaCaducidad: string;
  proveedor: string;
  /** Unidades que quedan (calculado en el servidor). */
  stockActual: number;
}
export interface MovimientoInventario {
  id: number;
  clinicaId: number;
  loteStockId: number;
  tipoMovimiento: TipoMovimiento;
  cantidad: number;
  fechaHora: string;
  veterinarioId?: number;
  animalId?: number;
  explotacionId?: number;
  protocoloEventoId?: number;
  explotacionNombre?: string;
  animalCrotal?: string;
  protocoloTitulo?: string;
}

@Injectable({ providedIn: 'root' })
export class LivestockService {
  private readonly http = inject(HttpClient);
  farms(): Observable<Farm[]> { return this.http.get<Farm[]>('/api/explotaciones'); }
  farmById(id: number): Observable<Farm> { return this.http.get<Farm>(`/api/explotaciones/${id}`); }
  protocols(farmId: number): Observable<ProtocolEvent[]> {
    return this.http.get<ProtocolEvent[]>('/api/protocolos', { params: { farmId } });
  }
  applyProtocol(id: number): Observable<ProtocolEvent> {
    return this.http.post<ProtocolEvent>(`/api/protocolos/${id}/aplicar`, {});
  }
  alerts(): Observable<AlertaSistema[]> { return this.http.get<AlertaSistema[]>('/api/alertas'); }
  markAlertRead(id: number): Observable<AlertaSistema> { return this.http.post<AlertaSistema>(`/api/alertas/${id}/leida`, {}); }
  sendFarmMessage(farmId: number, texto: string): Observable<void> {
    return this.http.post<void>(`/api/explotaciones/${farmId}/mensajes`, { texto });
  }
  annulMessage(id: number): Observable<void> { return this.http.post<void>(`/api/alertas/${id}/anular`, {}); }
  createProtocol(protocol: ProtocolEvent): Observable<ProtocolEvent> { return this.http.post<ProtocolEvent>('/api/protocolos', protocol); }
  updateAnimalStatus(id: number, status: AnimalHealthStatus, notes: string): Observable<void> {
    const params = { estado: status, notas: notes };
    return this.http.post<void>(`/api/ganaderia/animales/${id}/estado`, {}, { params });
  }
  medicamentos(): Observable<Medicamento[]> { return this.http.get<Medicamento[]>('/api/inventario/medicamentos'); }
  lotes(): Observable<LoteStock[]> { return this.http.get<LoteStock[]>('/api/inventario/lotes'); }
  crearMedicamento(request: MedicamentoRequest): Observable<Medicamento> {
    return this.http.post<Medicamento>('/api/inventario/medicamentos', request);
  }
  actualizarMedicamento(id: number, request: MedicamentoRequest): Observable<Medicamento> {
    return this.http.put<Medicamento>(`/api/inventario/medicamentos/${id}`, request);
  }
  registrarEntrada(request: EntradaStockRequest): Observable<LoteStock> {
    return this.http.post<LoteStock>('/api/inventario/entradas', request);
  }
  movimientos(): Observable<MovimientoInventario[]> { return this.http.get<MovimientoInventario[]>('/api/inventario/movimientos'); }
  registrarMovimiento(movimiento: { loteStockId: number; cantidad: number; tipo: TipoMovimiento; veterinarioId?: number; animalId?: number; explotacionId?: number; protocoloEventoId?: number }): Observable<MovimientoInventario> {
    return this.http.post<MovimientoInventario>('/api/inventario/movimientos', {}, {
      params: {
        loteStockId: movimiento.loteStockId,
        cantidad: movimiento.cantidad,
        tipo: movimiento.tipo,
        ...(movimiento.veterinarioId !== undefined ? { veterinarioId: movimiento.veterinarioId } : {}),
        ...(movimiento.animalId !== undefined ? { animalId: movimiento.animalId } : {}),
        ...(movimiento.explotacionId !== undefined ? { explotacionId: movimiento.explotacionId } : {}),
        ...(movimiento.protocoloEventoId !== undefined ? { protocoloEventoId: movimiento.protocoloEventoId } : {})
      }
    });
  }
}
