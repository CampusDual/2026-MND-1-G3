import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink, RouterOutlet } from '@angular/router';
import { LucideArrowLeftRight, LucideChevronRight, LucideRefreshCw, LucideScanLine } from '@lucide/angular';
import { fromEvent, interval } from 'rxjs';
import { GanaderiaHudStateService } from '../core/ganaderia-hud-state.service';
import { GanaderiaOfflineService } from '../core/ganaderia-offline.service';
import { GanaderiaScannerService } from '../core/ganaderia-scanner.service';
import { GanaderiaHierarchyService } from '../core/ganaderia-hierarchy.service';
import { AlertService } from '../core/alert.service';
import { LivestockService } from '../core/livestock.service';
import { ToastService } from '../core/toast.service';
import { ToastOutletComponent } from '../shared/toast-outlet/toast-outlet.component';

/** Shell HUD único para las vistas de explotaciones ganaderas. */
@Component({
  selector: 'app-ganaderia-hud',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    CommonModule, FormsModule, RouterLink, RouterOutlet, ToastOutletComponent,
    LucideArrowLeftRight, LucideChevronRight, LucideRefreshCw, LucideScanLine
  ],
  templateUrl: './ganaderia-hud.component.html',
  styleUrl: './ganaderia-hud.component.scss'
})
export class GanaderiaHudComponent {
  readonly state = inject(GanaderiaHudStateService);
  readonly offline = inject(GanaderiaOfflineService);
  readonly scanner = inject(GanaderiaScannerService);
  private readonly hierarchy = inject(GanaderiaHierarchyService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly alertService = inject(AlertService);
  private readonly livestock = inject(LivestockService);
  private readonly toast = inject(ToastService);
  readonly connectionState = this.alertService.connected.asObservable();

  readonly online = signal(navigator.onLine);
  readonly scanInput = signal('');
  readonly quickDetail = signal('');
  readonly lastScannedAnimalId = signal<number | null>(null);
  readonly lastScannedFarmId = signal<number | null>(null);

  constructor() {
    this.alertService.connect();
    // Los partes que llegan con la pantalla abierta se anuncian al momento.
    const openedAt = Date.now();
    let lastAnnounced = 0;
    this.alertService.alerts.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(alerts => {
      const fresh = alerts.find(a => a.id > lastAnnounced && !a.leida && !a.anulada && a.destinatarioRol === 'VETERINARIAN'
        && (a.tipoAlerta === 'PARTE_GANADERO' || a.tipoAlerta === 'URGENCIA_ANIMAL_ENFERMO')
        && new Date(a.fechaProgramada).getTime() >= openedAt);
      if (fresh) {
        lastAnnounced = fresh.id;
        this.toast.success(`${fresh.titulo}: ${fresh.mensaje}`);
      }
    });
    this.livestock.alerts().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: alerts => this.alertService.setInitialAlerts(alerts),
      error: () => this.toast.error('No se pudieron cargar las alertas.')
    });
    this.offline.synchronizedOperationIds.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(ids => {
      if (this.pendingSyncOperationId && ids.includes(this.pendingSyncOperationId)) {
        this.toast.success('Incidencia sincronizada.');
        this.pendingSyncOperationId = null;
      }
    });
    this.offline.rejectedOperations.pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(reason => this.toast.error(`Incidencia rechazada: ${reason}`));
    this.offline.syncErrors.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      if (this.pendingSyncOperationId) {
        this.toast.error('No se pudo sincronizar la incidencia; permanece en la cola.');
      }
    });
    fromEvent(window, 'online').pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.offline.syncPending());
    // Lo que quedó en la cola de una sesión anterior también se envía al abrir, y se reintenta cada 30 s.
    this.offline.syncPending();
    interval(30_000).pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => this.offline.syncPending());
  }

  scanEnter(): void {
    const crotal = this.scanInput().trim().toUpperCase();
    if (!crotal) return;
    const farmId = this.state.activeFarmId();
    if (farmId === null) {
      this.toast.error('Selecciona una explotación antes de escanear.');
      return;
    }
    this.hierarchy.findByCrotal(farmId, crotal)
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: animal => {
        this.state.selectedIds.update(ids =>
          ids.includes(animal.id) ? ids : [...ids, animal.id]);
        this.lastScannedAnimalId.set(animal.id);
        this.lastScannedFarmId.set(farmId);
        this.toast.success(`Crotal ${crotal} encontrado y seleccionado.`);
        this.quickDetail.set(`Crotal ${crotal} seleccionado`);
        this.scanInput.set('');
      },
      error: (error: unknown) => this.toast.error(error instanceof HttpErrorResponse && error.status === 404
        ? `El crotal ${crotal} no está en esta explotación.`
        : 'No se pudo consultar el crotal.')
    });
  }

  addOfflineOperation(): void {
    const farmId = this.state.activeFarmId();
    if (farmId === null) {
      this.toast.error('Selecciona una explotación antes de registrar una incidencia.');
      return;
    }
    let operationId: string;
    try {
      operationId = this.offline.enqueue({
        farmId,
        tipoOperacion: 'INCIDENCIA',
        detalle: this.quickDetail() || 'Incidencia registrada desde campo',
        animalId: this.lastScannedFarmId() === farmId
          ? this.lastScannedAnimalId() ?? undefined
          : undefined
      });
    } catch {
      this.toast.error('No se pudo guardar la incidencia en la cola local.');
      return;
    }
    if (!navigator.onLine) {
      this.toast.success('Incidencia guardada pendiente de sincronizar.');
      return;
    }
    this.pendingSyncOperationId = operationId;
    this.toast.success('Enviando incidencia y esperando confirmación...');
    this.offline.syncPending();
  }

  private pendingSyncOperationId: string | null = null;
}
