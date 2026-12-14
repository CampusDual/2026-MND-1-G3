import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import {
  BajaAnimalRequest,
  GanaderiaAnimalPage,
  GanaderiaFarmPage,
  AltaGanaderiaAnimalRequest,
  ClasificacionGanaderiaRequest,
  OpcionesClasificacion,
  GanaderiaAnimal,
  GanaderiaBulkEstadoRequest,
  GanaderiaBulkProtocoloRequest,
  GanaderiaOperacionCampo,
  GanaderiaOperacionCampoSyncResult,
  GanaderiaGroup,
  GanaderiaGroupType,
  AltaExplotacionRequest,
  GanaderiaFarmSummary,
  GanaderiaRetirada
} from './ganaderia-hierarchy.models';

@Injectable({ providedIn: 'root' })
export class GanaderiaHierarchyService {
  private readonly http = inject(HttpClient);

  findFarms(search: string, page: number, size: number): Observable<GanaderiaFarmPage> {
    let params = new HttpParams()
      .set('page', page)
      .set('size', size)
      .set('sort', 'name,asc');
    if (search) params = params.set('search', search);
    return this.http.get<GanaderiaFarmPage>(
      '/api/ganaderia/explotaciones/resumen',
      { params });
  }

  createFarm(request: AltaExplotacionRequest): Observable<GanaderiaFarmSummary> {
    return this.http.post<GanaderiaFarmSummary>('/api/ganaderia/explotaciones', request);
  }

  findGroups(farmId: number, type: GanaderiaGroupType): Observable<GanaderiaGroup[]> {
    const params = new HttpParams().set('type', type);
    return this.http.get<GanaderiaGroup[]>(
      `/api/ganaderia/explotaciones/${farmId}/grupos`,
      { params });
  }

  findAnimals(
    farmId: number,
    groupId: string,
    type: GanaderiaGroupType,
    search: string,
    page: number,
    size: number,
    sort: string
  ): Observable<GanaderiaAnimalPage> {
    // El grupo va como parámetro y no en la ruta: nombres como «Sector A/B» no caben en una ruta.
    let params = new HttpParams()
      .set('type', type)
      .set('group', groupId)
      .set('page', page)
      .set('size', size)
      .set('sort', sort);
    if (search) params = params.set('search', search);
    return this.http.get<GanaderiaAnimalPage>(
      `/api/ganaderia/explotaciones/${farmId}/animales`,
      { params });
  }

  retiradas(farmId: number): Observable<GanaderiaRetirada[]> {
    return this.http.get<GanaderiaRetirada[]>(`/api/ganaderia/explotaciones/${farmId}/retiradas`);
  }

  altaAnimal(
    farmId: number,
    request: AltaGanaderiaAnimalRequest
  ): Observable<GanaderiaAnimal> {
    return this.http.post<GanaderiaAnimal>(
      `/api/ganaderia/explotaciones/${farmId}/animales`,
      request);
  }

  clasificarAnimales(
    farmId: number,
    request: ClasificacionGanaderiaRequest
  ): Observable<void> {
    return this.http.patch<void>(
      `/api/ganaderia/explotaciones/${farmId}/animales/clasificar`,
      request);
  }

  findOpcionesClasificacion(
    farmId: number
  ): Observable<OpcionesClasificacion> {
    return this.http.get<OpcionesClasificacion>(
      `/api/ganaderia/explotaciones/${farmId}/opciones-clasificacion`);
  }

  syncOperacionesCampo(
    operaciones: GanaderiaOperacionCampo[]
  ): Observable<GanaderiaOperacionCampoSyncResult[]> {
    return this.http.post<GanaderiaOperacionCampoSyncResult[]>(
      '/api/ganaderia/operaciones-campo/sync',
      {
        operaciones: operaciones.map(operation => ({
          operationId: operation.operationId,
          farmId: operation.farmId,
          animalId: operation.animalId,
          tipoOperacion: operation.tipoOperacion,
          detalle: operation.detalle
        }))
      });
  }

  aplicarEstadoMasivo(
    farmId: number,
    request: GanaderiaBulkEstadoRequest
  ): Observable<number> {
    return this.http.patch<number>(
      `/api/ganaderia/explotaciones/${farmId}/animales/estado`,
      request);
  }

  aplicarProtocoloMasivo(
    farmId: number,
    request: GanaderiaBulkProtocoloRequest
  ): Observable<number> {
    return this.http.post<number>(
      `/api/ganaderia/explotaciones/${farmId}/protocolos/bloque`,
      request);
  }

  darDeBaja(farmId: number, animalId: number, request: BajaAnimalRequest): Observable<void> {
    return this.http.post<void>(
      `/api/ganaderia/explotaciones/${farmId}/animales/${animalId}/baja`,
      request);
  }

  findByCrotal(farmId: number, crotal: string): Observable<GanaderiaAnimal> {
    const params = new HttpParams().set('crotal', crotal);
    return this.http.get<GanaderiaAnimal>(
      `/api/ganaderia/explotaciones/${farmId}/animales/buscar`,
      { params });
  }
}
