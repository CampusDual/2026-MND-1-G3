import { HttpErrorResponse } from '@angular/common/http';
import { A11yModule } from '@angular/cdk/a11y';
import { ChangeDetectionStrategy, Component, DestroyRef, HostListener, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { LucidePackage, LucidePlus, LucideX } from '@lucide/angular';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { EMPTY, catchError, debounceTime, distinctUntilChanged, switchMap } from 'rxjs';
import { GanaderiaHierarchyService } from '../core/ganaderia-hierarchy.service';
import {
  AltaExplotacionRequest,
  GanaderiaFarmSummary,
  GanaderiaSpecies,
  SPECIES_LABELS,
  speciesLabel
} from '../core/ganaderia-hierarchy.models';
import { GanaderiaHudStateService } from '../core/ganaderia-hud-state.service';
import { AlertService } from '../core/alert.service';
import { AlertaSistema, LivestockService } from '../core/livestock.service';
import { ToastService } from '../core/toast.service';
import { httpErrorMessage } from '../core/http-error-message';

interface FarmErrorPayload {
  error?: unknown;
}

/** Directorio compacto y paginado de explotaciones ganaderas. */
@Component({
  selector: 'app-ganaderia-directorio',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, ReactiveFormsModule, RouterLink, A11yModule, LucidePackage, LucidePlus, LucideX],
  templateUrl: './ganaderia-directorio.component.html',
  styleUrl: './ganaderia-directorio.component.scss'
})
export class GanaderiaDirectorioComponent {
  private readonly service = inject(GanaderiaHierarchyService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly hud = inject(GanaderiaHudStateService);
  private readonly alertService = inject(AlertService);
  private readonly livestock = inject(LivestockService);
  private readonly toast = inject(ToastService);

  readonly searchControl = this.fb.control('');
  readonly loading = signal(false);
  readonly error = signal('');
  readonly farms = signal<GanaderiaFarmSummary[]>([]);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly totalElements = signal(0);
  readonly totalPages = signal(0);
  /** Reparto por subtipo de cada explotación: los cuatro mayores y el resto agrupado, con color de la paleta. */
  readonly cards = computed(() => this.farms().map(farm => {
    const parts = farm.subtypes.map(subtype => ({ label: subtype.label, percentage: subtype.percentage }));
    const shown = parts.slice(0, 4);
    const rest = parts.slice(4).reduce((sum, part) => sum + part.percentage, 0);
    if (rest > 0) shown.push({ label: 'Otros', percentage: rest });
    return { farm, segments: shown.map((part, index) => ({ ...part, color: `var(--series-${index + 1})` })) };
  }));
  readonly totals = computed(() => this.farms().reduce((sum, farm) => ({
    heads: sum.heads + farm.totalHeads,
    alerts: sum.alerts + farm.activeAlerts,
    pending: sum.pending + farm.pendingActions
  }), { heads: 0, alerts: 0, pending: 0 }));
  readonly createDrawerOpen = signal(false);
  readonly saving = signal(false);
  readonly createError = signal('');
  private readonly alerts = signal<AlertaSistema[]>([]);
  /** Avisos de toda la clínica (sin explotación): stock bajo y caducidad de lotes. */
  readonly inventoryAlerts = computed(() => this.alerts().filter(alert =>
    !alert.leida && alert.explotacionId == null
    && ['STOCK_BAJO', 'LOTE_POR_CADUCAR', 'LOTE_CADUCADO'].includes(alert.tipoAlerta)));
  readonly speciesOptions = (Object.keys(SPECIES_LABELS) as GanaderiaSpecies[])
    .filter(value => value !== 'VACUNO_CARNE')
    .map(value => ({ value, label: SPECIES_LABELS[value] }));
  readonly speciesLabel = speciesLabel;
  readonly createForm = this.fb.group({
    name: this.fb.control('', [Validators.required, Validators.maxLength(120)]),
    regaCode: this.fb.control('', [Validators.required, Validators.pattern(/^ES\d{10,12}$/)]),
    mainSpecies: this.fb.control<GanaderiaSpecies>('VACUNO_LECHE', [Validators.required]),
    municipality: this.fb.control('', [Validators.maxLength(160)]),
    managerName: this.fb.control('', [Validators.maxLength(120)]),
    veterinarianAssignedPhone: this.fb.control('', [Validators.maxLength(30)]),
    notes: this.fb.control('', [Validators.maxLength(1000)])
  });

  constructor() {
    this.alertService.alerts.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(alerts => this.alerts.set(alerts));
    this.hud.activeFarmId.set(null);
    this.hud.activeFarmName.set('');
    this.hud.selectedIds.set([]);
    const initialSearch = this.route.snapshot.queryParamMap.get('search') ?? '';
    const initialPage = Number(this.route.snapshot.queryParamMap.get('page') ?? '0');
    this.searchControl.setValue(initialSearch);
    this.page.set(Number.isFinite(initialPage) && initialPage >= 0 ? initialPage : 0);
    this.load(initialSearch);
    this.searchControl.valueChanges.pipe(
      debounceTime(300),
      distinctUntilChanged(),
      switchMap(search => {
        this.page.set(0);
        void this.router.navigate([], {
          relativeTo: this.route,
          queryParams: { search: search || null, page: 0 },
          queryParamsHandling: 'merge'
        });
        this.loading.set(true);
        return this.service.findFarms(search, 0, this.size()).pipe(
          catchError(() => {
            this.loading.set(false);
            this.error.set('No se pudo cargar el directorio de explotaciones.');
            return EMPTY;
          })
        );
      }),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: farms => {
        this.updateFarmPage(farms.content, farms.totalElements, farms.totalPages);
        this.loading.set(false);
      },
      error: () => this.loading.set(false)
    });
  }

  markInventoryAlertRead(alert: AlertaSistema): void {
    this.livestock.markAlertRead(alert.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => this.alertService.setInitialAlerts([updated]),
      error: () => this.toast.error('No se pudo marcar el aviso como leído.')
    });
  }

  retry(): void {
    this.load(this.searchControl.value);
  }

  openCreateDrawer(): void {
    this.createError.set('');
    this.createDrawerOpen.set(true);
  }

  @HostListener('document:keydown.escape')
  closeCreateDrawer(): void {
    if (this.saving()) return;
    this.createDrawerOpen.set(false);
  }

  formatRega(event: Event): void {
    const input = event.target as HTMLInputElement;
    const normalized = input.value.replace(/\s+/g, '').toUpperCase();
    this.createForm.controls.regaCode.setValue(normalized);
    input.value = normalized;
  }

  createFarm(): void {
    if (this.saving()) return;
    if (this.createForm.invalid) {
      this.createForm.markAllAsTouched();
      return;
    }

    this.saving.set(true);
    this.createError.set('');
    const formValue = this.createForm.getRawValue();
    const request: AltaExplotacionRequest = {
      name: formValue.name.trim(),
      regaCode: formValue.regaCode,
      mainSpecies: formValue.mainSpecies,
      municipality: formValue.municipality.trim(),
      managerName: formValue.managerName.trim(),
      veterinarianAssignedPhone: formValue.veterinarianAssignedPhone.trim(),
      notes: formValue.notes.trim()
    };
    this.service.createFarm(request).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: farm => {
        this.saving.set(false);
        this.createDrawerOpen.set(false);
        this.createForm.reset();
        this.searchControl.setValue('', { emitEvent: false });
        this.page.set(0);
        this.farms.update(current => [
          farm,
          ...current.filter(existing => existing.farmId !== farm.farmId)
        ].sort((first, second) => first.name.localeCompare(second.name, 'es'))
          .slice(0, this.size()));
        this.toast.success('Explotación creada correctamente');
        this.service.findFarms('', 0, this.size()).pipe(
          takeUntilDestroyed(this.destroyRef)
        ).subscribe({
          next: page => this.updateFarmPage(page.content, page.totalElements, page.totalPages),
          error: () => this.toast.error(
            'Explotación creada correctamente. No se pudo actualizar el directorio.'
          )
        });
      },
      error: error => {
        this.saving.set(false);
        this.createError.set(this.createFarmErrorMessage(error));
      }
    });
  }

  setPage(page: number): void {
    if (page < 0 || (this.totalPages() > 0 && page >= this.totalPages())) return;
    this.page.set(page);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { search: this.searchControl.value || null, page },
      queryParamsHandling: 'merge'
    });
    this.load(this.searchControl.value);
  }

  private load(search: string): void {
    this.loading.set(true);
    this.error.set('');
    this.service.findFarms(search, this.page(), this.size()).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: farms => {
        this.updateFarmPage(farms.content, farms.totalElements, farms.totalPages);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.error.set('No se pudo cargar el directorio de explotaciones.');
      }
    });
  }

  private updateFarmPage(
    farms: GanaderiaFarmSummary[],
    totalElements: number,
    totalPages: number
  ): void {
    this.farms.set(farms);
    this.totalElements.set(totalElements);
    this.totalPages.set(totalPages);
  }

  private createFarmErrorMessage(error: unknown): string {
    if (error instanceof HttpErrorResponse && typeof error.error === 'object' && error.error !== null) {
      const payload = error.error as FarmErrorPayload;
      if (typeof payload.error === 'string' && payload.error.trim()) {
        return payload.error;
      }
    }
    return httpErrorMessage(error, 'No se pudo crear la explotación.');
  }
}
