import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { catchError, debounceTime, distinctUntilChanged, of } from 'rxjs';
import { ClinicaPacienteService } from '../core/clinica-paciente.service';
import { httpErrorMessage } from '../core/http-error-message';
import {
  ClinicPatientCounts, EspecieMascota, PacienteClinica, PacientePage, PropietarioDirectory
} from '../core/clinica-paciente.models';
import {
  LucideBird, LucideCat, LucideDog, LucidePlus, LucideRabbit,
  LucideSearch, LucideSettings2, LucideTriangleAlert
} from '@lucide/angular';

/** Directorio paginado de pacientes de la clínica. */
@Component({
  selector: 'app-clinica-pacientes',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    CommonModule, ReactiveFormsModule, RouterLink,
    LucideBird, LucideCat, LucideDog, LucidePlus, LucideRabbit,
    LucideSearch, LucideSettings2, LucideTriangleAlert
  ],
  templateUrl: './clinica-pacientes.component.html',
  styleUrl: './clinica-pacientes.component.scss'
})
export class ClinicaPacientesComponent {
  private readonly patientsService = inject(ClinicaPacienteService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  readonly search = new FormControl('', { nonNullable: true });
  readonly speciesFilter = new FormControl<EspecieMascota | ''>('', { nonNullable: true });
  readonly breedFilter = new FormControl('', { nonNullable: true });
  readonly breeds = signal<string[]>([]);
  readonly patients = signal<PacienteClinica[]>([]);
  readonly owners = signal<PropietarioDirectory[]>([]);
  readonly page = signal(0);
  readonly totalPages = signal(0);
  readonly totalElements = signal(0);
  readonly counts = signal<ClinicPatientCounts | null>(null);
  readonly tab = signal<'patients' | 'owners'>('patients');
  readonly filter = signal<'all' | 'alerts' | 'deceased'>('all');
  readonly withoutMicrochip = signal(false);
  readonly showAdvancedFilters = signal(false);
  readonly loading = signal(false);
  readonly error = signal('');
  private readonly pageSize = 20;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(params => {
      this.tab.set(params.get('tab') === 'owners' ? 'owners' : 'patients');
      this.search.setValue(params.get('search') ?? '', { emitEvent: false });
      this.filter.set(this.parseFilter(params.get('filter')));
      const species = this.parseSpecies(params.get('species'));
      this.speciesFilter.setValue(species, { emitEvent: false });
      this.breedFilter.setValue(params.get('breed') ?? '', { emitEvent: false });
      this.withoutMicrochip.set(params.get('withoutMicrochip') === 'true');
      const requestedPage = Number(params.get('page'));
      const page = Number.isInteger(requestedPage) && requestedPage >= 0 ? requestedPage : 0;
      if (species && this.tab() === 'patients') {
        this.loadBreeds(species, page);
      } else {
        this.breeds.set([]);
        this.load(page);
      }
    });
    this.search.valueChanges.pipe(
      debounceTime(250),
      distinctUntilChanged(),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(() => {
      if (this.tab() === 'patients') this.load(0);
    });
    this.speciesFilter.valueChanges.pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(species => {
      this.breedFilter.setValue('', { emitEvent: false });
      this.breeds.set([]);
      if (this.tab() !== 'patients') return;
      if (species) {
        this.loadBreeds(species);
      } else {
        this.load(0);
      }
    });
    this.breedFilter.valueChanges.pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(() => {
      if (this.tab() === 'patients') this.load(0);
    });
    this.patientsService.patientCounts().pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: counts => this.counts.set(counts),
      error: error => this.error.set(httpErrorMessage(error, 'No se pudieron cargar los contadores.'))
    });
  }

  selectTab(tab: 'patients' | 'owners'): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { tab },
      queryParamsHandling: 'merge'
    });
  }

  selectFilter(filter: 'all' | 'alerts' | 'deceased'): void {
    this.filter.set(filter);
    this.load(0);
  }

  toggleAdvancedFilters(): void {
    this.showAdvancedFilters.update(open => !open);
  }

  toggleWithoutMicrochip(event: Event): void {
    this.withoutMicrochip.set((event.target as HTMLInputElement).checked);
    this.load(0);
  }

  setPage(page: number): void {
    if (page < 0 || page >= this.totalPages()) return;
    this.load(page);
  }

  retry(): void {
    this.load(this.page());
    this.patientsService.patientCounts().pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: counts => this.counts.set(counts),
      error: error => this.error.set(httpErrorMessage(error, 'No se pudieron cargar los contadores.'))
    });
  }

  speciesLabel(species: EspecieMascota): string {
    const labels: Record<EspecieMascota, string> = {
      PERRO: 'Perro',
      GATO: 'Gato',
      PAJARO: 'Pájaro',
      OTRO: 'Exótico'
    };
    return labels[species];
  }

  age(patient: PacienteClinica): string {
    if (patient.fechaNacimiento) {
      const months = Math.max(0, Math.floor(
        (Date.now() - new Date(patient.fechaNacimiento).getTime()) / (30.4375 * 24 * 60 * 60 * 1000)
      ));
      if (months >= 12) {
        const years = Math.floor(months / 12);
        return `${years} ${years === 1 ? 'año' : 'años'}`;
      }
      return months ? `${months} meses` : '—';
    }
    if (patient.edadAproxAnos) return `${patient.edadAproxAnos} ${patient.edadAproxAnos === 1 ? 'año' : 'años'}`;
    if (patient.edadAproxMeses) return `${patient.edadAproxMeses} meses`;
    return '—';
  }

  private load(page: number): void {
    this.page.set(page);
    this.loading.set(true);
    this.error.set('');
    if (this.tab() === 'owners') {
      this.patientsService.findPropietarios(page, this.pageSize).pipe(
        takeUntilDestroyed(this.destroyRef)
      ).subscribe({
        next: result => {
          this.owners.set(result.content);
          this.totalPages.set(result.totalPages);
          this.totalElements.set(result.totalElements);
          this.loading.set(false);
        },
        error: error => {
          this.loading.set(false);
          this.error.set(httpErrorMessage(error, 'No se pudieron cargar los tutores.'));
        }
      });
      return;
    }
    this.patientsService.findPacientes(
      this.search.value, page, this.pageSize,
      this.filter() === 'all' ? '' : this.filter(),
      this.speciesFilter.value, this.withoutMicrochip(), this.breedFilter.value
    ).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => this.applyPage(result),
      error: error => {
        this.loading.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudieron cargar los pacientes.'));
      }
    });
  }

  openPatient(id: number): void {
    void this.router.navigate(['/clinica/pacientes', id], {
      queryParams: {
        tab: this.tab(),
        page: this.page(),
        search: this.search.value.trim() || null,
        filter: this.filter() === 'all' ? null : this.filter(),
        species: this.speciesFilter.value || null,
        breed: this.breedFilter.value || null,
        withoutMicrochip: this.withoutMicrochip() ? true : null
      }
    });
  }

  private applyPage(result: PacientePage): void {
    this.loading.set(false);
    this.patients.set(result.content);
    this.totalPages.set(result.totalPages);
    this.totalElements.set(result.totalElements);
  }

  private loadBreeds(species: EspecieMascota, page = 0): void {
    this.loading.set(true);
    this.error.set('');
    this.patientsService.razas(species).pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: breeds => {
        this.breeds.set(breeds);
        this.load(page);
      },
      error: error => {
        this.loading.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudieron cargar las razas.'));
      }
    });
  }

  private parseSpecies(value: string | null): EspecieMascota | '' {
    switch (value) {
      case 'PERRO':
      case 'GATO':
      case 'PAJARO':
      case 'OTRO':
        return value;
      default:
        return '';
    }
  }

  private parseFilter(value: string | null): 'all' | 'alerts' | 'deceased' {
    return value === 'alerts' || value === 'deceased' ? value : 'all';
  }
}
