import { Dialog } from '@angular/cdk/dialog';
import { CommonModule } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { catchError, map, of, startWith, switchMap, tap, timer } from 'rxjs';
import { AuthService } from '../core/auth.service';
import { GranjaEntradaComponent } from './granja-entrada.component';
import { ConfirmDialogComponent } from '../shared/confirm-dialog/confirm-dialog.component';
import { httpErrorMessage } from '../core/http-error-message';
import { GanaderiaRetirada } from '../core/ganaderia-hierarchy.models';
import { AlertaSistema, ProtocolEvent } from '../core/livestock.service';

interface AnimalGranja {
  crotal: string;
  nombre?: string;
  estado: string;
  finRetirada?: string;
  ubicacion?: string;
  cabezas: number;
  subtipo?: string;
  nacimiento?: string;
}

type Columna = 'crotal' | 'nombre' | 'subtipo' | 'ubicacion' | 'nacimiento' | 'cabezas' | 'estado';

const PAGE_SIZE = 25;

interface ResumenGranja {
  nombre: string;
  rega: string;
  animales: AnimalGranja[];
  retiradas: GanaderiaRetirada[];
  protocolos: ProtocolEvent[];
  avisos: AlertaSistema[];
}

type TipoParte = 'ENFERMO' | 'NACIMIENTO' | 'BAJA' | 'CONSULTA';

const ESTADOS: Record<string, string> = {
  SANO: 'Sano', EN_TRATAMIENTO: 'En tratamiento', EN_RETIRADA_MEDICAMENTO: 'En retirada',
  ENFERMO: 'Enfermo', CUARENTENA: 'Cuarentena'
};

/** Portal del ganadero: su explotación y los avisos con su veterinario. */
@Component({
  selector: 'app-granja-portal',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, GranjaEntradaComponent],
  templateUrl: './granja-portal.component.html',
  styleUrl: './granja-portal.component.scss'
})
export class GranjaPortalComponent {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly dialog = inject(Dialog);

  readonly data = signal<ResumenGranja | null>(null);
  readonly propios = computed(() => (this.data()?.animales ?? []).map(a => a.crotal));
  readonly loadError = signal('');
  readonly formError = signal('');
  readonly sent = signal('');
  readonly sending = signal(false);
  readonly search = signal('');
  readonly tipo = signal<TipoParte>('ENFERMO');
  readonly vista = signal<'hoy' | 'animales' | 'entradas'>('hoy');

  readonly form = inject(FormBuilder).nonNullable.group({ crotal: '', nombre: '', fechaNacimiento: '', motivo: 'MUERTE', cabezas: null as unknown as number, detalle: '' });

  readonly cabezas = computed(() => this.total(this.data()?.animales ?? []));
  readonly enfermos = computed(() => this.total((this.data()?.animales ?? []).filter(a => a.estado === 'ENFERMO')));
  readonly pendientes = computed(() => (this.data()?.protocolos ?? [])
    .filter(p => p.status === 'PROGRAMADO' || p.status === 'VENCIDO')
    .sort((a, b) => a.applicationDate.localeCompare(b.applicationDate)));
  readonly hechos = computed(() => (this.data()?.protocolos ?? []).filter(p => p.status === 'APLICADO').slice(0, 5));
  readonly recibidos = computed(() => (this.data()?.avisos ?? []).filter(a => a.destinatarioRol === 'FARM_MANAGER'));
  readonly enviados = computed(() => (this.data()?.avisos ?? []).filter(a => a.destinatarioRol !== 'FARM_MANAGER'));
  readonly columnas: { key: Columna; label: string }[] = [
    { key: 'crotal', label: 'Crotal' }, { key: 'nombre', label: 'Nombre' }, { key: 'subtipo', label: 'Subtipo' },
    { key: 'ubicacion', label: 'Ubicación' }, { key: 'nacimiento', label: 'Nacimiento' },
    { key: 'cabezas', label: 'Cabezas' }, { key: 'estado', label: 'Estado' }
  ];
  readonly filtroEstado = signal('');
  readonly filtroSubtipo = signal('');
  readonly filtroUbicacion = signal('');
  readonly orden = signal<{ key: Columna; asc: boolean }>({ key: 'estado', asc: true });
  private readonly pagina = signal(0);

  readonly subtipos = computed(() => this.valores('subtipo'));
  readonly ubicaciones = computed(() => this.valores('ubicacion'));
  /** Estados presentes, con sus cabezas, para filtrar de un toque. */
  readonly estados = computed(() => Object.keys(ESTADOS)
    .map(key => ({ key, total: this.total((this.data()?.animales ?? []).filter(a => a.estado === key)) }))
    .filter(e => e.total > 0));

  readonly filtrados = computed(() => {
    const text = this.search().trim().toLowerCase();
    const estado = this.filtroEstado(), subtipo = this.filtroSubtipo(), ubicacion = this.filtroUbicacion();
    const { key, asc } = this.orden();
    return (this.data()?.animales ?? [])
      .filter(a => (!text || `${a.crotal} ${a.nombre ?? ''}`.toLowerCase().includes(text))
        && (!estado || a.estado === estado) && (!subtipo || a.subtipo === subtipo)
        && (!ubicacion || a.ubicacion === ubicacion))
      .sort((a, b) => (asc ? 1 : -1) * this.comparar(a, b, key) || a.crotal.localeCompare(b.crotal));
  });
  readonly paginas = computed(() => Math.max(1, Math.ceil(this.filtrados().length / PAGE_SIZE)));
  readonly paginaActual = computed(() => Math.min(this.pagina(), this.paginas() - 1));
  readonly visibles = computed(() =>
    this.filtrados().slice(this.paginaActual() * PAGE_SIZE, (this.paginaActual() + 1) * PAGE_SIZE));
  readonly hayFiltros = computed(() =>
    !!(this.search() || this.filtroEstado() || this.filtroSubtipo() || this.filtroUbicacion()));

  filtrar(filtro: 'search' | 'filtroEstado' | 'filtroSubtipo' | 'filtroUbicacion', value: string): void {
    this[filtro].set(value);
    this.pagina.set(0);
  }

  limpiar(): void {
    for (const filtro of [this.search, this.filtroEstado, this.filtroSubtipo, this.filtroUbicacion]) filtro.set('');
    this.pagina.set(0);
  }

  ordenar(key: Columna): void {
    this.orden.update(o => ({ key, asc: o.key === key ? !o.asc : true }));
    this.pagina.set(0);
  }

  irA(pagina: number): void {
    this.pagina.set(pagina);
  }

  /** Lleva el crotal al formulario para no tener que copiarlo. */
  avisarSobre(animal: AnimalGranja): void {
    this.vista.set('hoy');
    this.tipo.set('ENFERMO');
    this.sent.set('');
    this.formError.set('');
    this.form.patchValue({ crotal: animal.crotal });
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  private valores(campo: 'subtipo' | 'ubicacion'): string[] {
    return [...new Set((this.data()?.animales ?? []).map(a => a[campo]).filter((v): v is string => !!v))].sort();
  }

  private comparar(a: AnimalGranja, b: AnimalGranja, key: Columna): number {
    if (key === 'cabezas') return a.cabezas - b.cabezas;
    // Por estado, primero lo que necesita atención.
    if (key === 'estado') return Number(a.estado === 'SANO') - Number(b.estado === 'SANO')
      || this.estado(a.estado).localeCompare(this.estado(b.estado));
    return (a[key] ?? '').localeCompare(b[key] ?? '', 'es', { numeric: true });
  }

  constructor() {
    // shortcut: consulta cada 5 s; con muchos ganaderos, un tema WebSocket propio por explotación.
    timer(0, 5000).pipe(switchMap(() => this.load()), takeUntilDestroyed()).subscribe();
  }

  estado(value: string): string {
    return ESTADOS[value] ?? value;
  }

  send(): void {
    this.formError.set('');
    this.sent.set('');
    const tipo = this.tipo();
    const value = this.form.getRawValue();
    const body = { tipo, ...value, motivo: tipo === 'BAJA' ? value.motivo : null, cabezas: tipo === 'BAJA' ? value.cabezas : null,
      fechaNacimiento: tipo === 'NACIMIENTO' && value.fechaNacimiento ? value.fechaNacimiento : null };
    const post = () => this.http.post('/api/granja/partes', body).pipe(
      tap(() => {
        this.form.reset();
        this.sent.set('Enviado a tu veterinario.');
        this.refresh();
      }),
      map(() => undefined));

    if (tipo === 'BAJA') {
      // La baja no se puede deshacer: se confirma antes de enviarla.
      const cuantas = value.cabezas ? ` (${value.cabezas} cabezas)` : '';
      this.dialog.open(ConfirmDialogComponent, {
        data: {
          title: '¿Registrar la baja?',
          description: `${value.crotal}${cuantas} · ${value.motivo.toLowerCase()}. No se puede deshacer.`,
          confirmLabel: 'Dar de baja',
          onConfirm: post
        }
      });
      return;
    }
    this.sending.set(true);
    post().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.sending.set(false),
      error: (error: HttpErrorResponse) => {
        this.sending.set(false);
        this.formError.set(httpErrorMessage(error, 'No se pudo enviar el aviso.'));
      }
    });
  }

  done(alert: AlertaSistema): void {
    this.http.post(`/api/granja/avisos/${alert.id}/hecho`, {}).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.refresh(),
      error: () => this.formError.set('No se pudo confirmar.')
    });
  }

  annul(alert: AlertaSistema): void {
    const sigueEnfermo = alert.titulo.startsWith('Animal enfermo')
      ? ' El animal seguirá como enfermo hasta que tu veterinario lo revise.' : '';
    this.dialog.open(ConfirmDialogComponent, {
      data: {
        title: '¿Anular el aviso?',
        description: 'Tu veterinario lo seguirá viendo, marcado como anulado.' + sigueEnfermo,
        confirmLabel: 'Anular',
        onConfirm: () => this.http.post(`/api/granja/avisos/${alert.id}/anular`, {}).pipe(
          tap(() => this.refresh()), map(() => undefined))
      }
    });
  }

  logout(): void {
    this.auth.logout();
    void this.router.navigate(['/login']);
  }

  refresh(): void {
    this.load().pipe(takeUntilDestroyed(this.destroyRef)).subscribe();
  }

  private load() {
    return this.http.get<ResumenGranja>('/api/granja').pipe(
      catchError((error: HttpErrorResponse) => {
        this.loadError.set(httpErrorMessage(error, 'No se pudo actualizar tu explotación.'));
        return of(null);
      }),
      switchMap(data => {
        if (data) {
          this.data.set(data);
          this.loadError.set('');
        }
        return of(data);
      }),
      startWith(null)
    );
  }

  private total(animals: AnimalGranja[]): number {
    return animals.reduce((sum, a) => sum + a.cabezas, 0);
  }
}
