import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthService } from '../core/auth.service';
import { httpErrorMessage } from '../core/http-error-message';

interface Borrador {
  fecha: string;
  origen: string;
  guia: string;
  subtipo: string;
  ubicacion: string;
  esperados: string;
  motivoDiferencia: string;
  lista: string;
  lote: boolean;
  cabezas: string;
  enfermos: string[];
}

interface Resultado {
  registrados: string[];
  rechazados: { crotal: string; motivo: string }[];
}

const VACIO: Borrador = {
  fecha: '', origen: '', guia: '', subtipo: '', ubicacion: '', esperados: '', motivoDiferencia: '',
  lista: '', lote: false, cabezas: '', enfermos: []
};

/** Entrada de animales comprados: anotar, revisar y enviar. */
@Component({
  selector: 'app-granja-entrada',
  standalone: true,
  templateUrl: './granja-entrada.component.html',
  styleUrl: './granja-portal.component.scss'
})
export class GranjaEntradaComponent implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);

  readonly propios = input<string[]>([]);
  readonly subtipos = input<string[]>([]);
  readonly ubicaciones = input<string[]>([]);
  readonly enviada = output<void>();

  readonly borrador = signal<Borrador>({ ...VACIO });
  readonly sending = signal(false);
  readonly error = signal('');
  readonly resultado = signal<Resultado | null>(null);

  private readonly leidos = computed(() => this.borrador().lista.split(/[\n,;\t]+/)
    .map(c => c.replace(/\s/g, '').toUpperCase()).filter(Boolean));
  readonly repetidos = computed(() => this.leidos().length - new Set(this.leidos()).size);
  readonly revision = computed(() => {
    const propios = new Set(this.propios().map(c => c.toUpperCase()));
    return [...new Set(this.leidos())].map(crotal => ({
      crotal,
      fallo: !/^[A-Z0-9][A-Z0-9-]{1,39}$/.test(crotal) ? 'Formato no válido'
        : propios.has(crotal) ? 'Ya está en tu explotación' : '',
      enfermo: this.borrador().enfermos.includes(crotal)
    }));
  });
  readonly validos = computed(() => this.revision().filter(r => !r.fallo));
  readonly llegados = computed(() => this.borrador().lote ? Number(this.borrador().cabezas) || 0 : this.validos().length);
  readonly difiere = computed(() => !!this.borrador().esperados && Number(this.borrador().esperados) !== this.llegados());
  readonly listo = computed(() => this.validos().length > 0 && this.llegados() > 0
    && (!this.borrador().lote || this.revision().length === 1)
    && (!this.difiere() || !!this.borrador().motivoDiferencia.trim()));

  ngOnInit(): void {
    try {
      this.borrador.set({ ...VACIO, ...JSON.parse(localStorage.getItem(this.clave()) ?? '{}') });
    } catch {
      localStorage.removeItem(this.clave());
    }
  }

  cambiar<K extends keyof Borrador>(campo: K, valor: Borrador[K]): void {
    this.borrador.update(b => ({ ...b, [campo]: valor }));
    this.resultado.set(null);
    this.guardar();
  }

  marcarEnfermo(crotal: string, enfermo: boolean): void {
    const otros = this.borrador().enfermos.filter(c => c !== crotal);
    this.cambiar('enfermos', enfermo ? [...otros, crotal] : otros);
  }

  enviar(): void {
    const b = this.borrador();
    this.error.set('');
    this.sending.set(true);
    this.http.post<Resultado>('/api/granja/entradas', {
      fecha: b.fecha || null, origen: b.origen, guia: b.guia, subtipo: b.subtipo, ubicacion: b.ubicacion,
      esperados: Number(b.esperados) || null, motivoDiferencia: this.difiere() ? b.motivoDiferencia : null,
      crotales: this.validos().map(r => r.crotal), enfermos: b.enfermos,
      cabezas: b.lote ? Number(b.cabezas) : null
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: resultado => {
        this.sending.set(false);
        // Lo que no entró se queda en la lista para corregirlo.
        const registrados = new Set(resultado.registrados);
        const pendientes = this.revision().map(r => r.crotal).filter(c => !registrados.has(c));
        this.borrador.set(pendientes.length ? { ...b, lista: pendientes.join('\n'), esperados: '', enfermos: [] } : { ...VACIO });
        this.guardar();
        this.resultado.set(resultado);
        this.enviada.emit();
      },
      error: (error: HttpErrorResponse) => {
        this.sending.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo enviar.') + ' La lista sigue guardada en este dispositivo.');
      }
    });
  }

  private clave(): string {
    return `vetora.entrada.${this.auth.user()?.username}`;
  }

  private guardar(): void {
    localStorage.setItem(this.clave(), JSON.stringify(this.borrador()));
  }
}
