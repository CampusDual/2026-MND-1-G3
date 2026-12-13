import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { Observable, finalize } from 'rxjs';
import {
  AvisoClinico,
  ESTADO_AVISO_LABEL,
  MOTIVO_DESCARTE_LABEL,
  MotivoDescarteAviso
} from '../core/aviso-clinico.models';
import { AvisoClinicoService } from '../core/aviso-clinico.service';
import { httpErrorMessage } from '../core/http-error-message';
import { ToastService } from '../core/toast.service';

type Modo = 'llamando' | 'posponer' | 'descartar';

/**
 * Fila de un aviso en «Mi día»: el mismo ciclo que la pantalla Avisos (llamar, sin respuesta o contactado,
 * dar cita, hecho, posponer con fecha, descartar con motivo), sin salir de la portada.
 * shortcut: Avisos conserva su propia copia de esta lógica; unificarlas cuando se vuelva a tocar esa pantalla.
 */
@Component({
  selector: 'app-inicio-aviso-fila',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './inicio-aviso-fila.component.html',
  styleUrl: './inicio-aviso-fila.component.scss'
})
export class InicioAvisoFilaComponent {
  private readonly service = inject(AvisoClinicoService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);

  readonly aviso = input.required<AvisoClinico>();
  readonly mismoTutor = input(false);
  /** Solo la primera fila (la más urgente) lleva su acción principal en sólido. */
  readonly destacado = input(false);

  readonly estadoLabel = ESTADO_AVISO_LABEL;
  readonly motivos = Object.entries(MOTIVO_DESCARTE_LABEL) as [MotivoDescarteAviso, string][];
  readonly plazos = [
    { label: '3 días', days: 3 }, { label: '1 semana', days: 7 },
    { label: '2 semanas', days: 14 }, { label: '1 mes', days: 30 }
  ];

  readonly modo = signal<Modo | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly postponeDate = signal('');
  readonly discardReason = signal<MotivoDescarteAviso>('YA_REALIZADO');
  readonly discardNote = signal('');
  readonly confirmBaja = signal(false);

  readonly today = this.localIso(new Date());
  readonly vencido = computed(() => this.aviso().fechaObjetivo.slice(0, 10) < this.today);
  readonly contactado = computed(() => this.aviso().estado === 'CONTACTADO');
  readonly esBaja = computed(() => this.discardReason() === 'FALLECIMIENTO_BAJA');
  readonly intentos = computed(() => {
    const aviso = this.aviso();
    if (!aviso.intentos) return 'Sin intentos de contacto';
    const who = aviso.ultimoUsuario ? ` · ${aviso.ultimoUsuario}` : '';
    return `${aviso.intentos} ${aviso.intentos === 1 ? 'intento' : 'intentos'}`
      + (aviso.ultimoIntento ? ` · último ${this.relativeDay(aviso.ultimoIntento)}` : '') + who;
  });

  abrir(modo: Modo | null): void {
    this.error.set('');
    this.postponeDate.set('');
    this.discardReason.set('YA_REALIZADO');
    this.discardNote.set('');
    this.confirmBaja.set(false);
    this.modo.set(modo);
  }

  resultadoLlamada(resultado: 'sin-respuesta' | 'contactado'): void {
    const aviso = this.aviso();
    if (resultado === 'sin-respuesta') {
      this.run(this.service.marcarIntentado(aviso.id), 'No se pudo registrar el intento.', 'Intento registrado.');
    } else {
      this.run(this.service.cambiarEstado(aviso.id, 'CONTACTADO'), 'No se pudo registrar el contacto.',
        'Contacto registrado. Falta dar cita o marcarlo como hecho.');
    }
  }

  darCita(): void {
    const aviso = this.aviso();
    void this.router.navigate(['/clinica/agenda'], {
      queryParams: { paciente: aviso.pacienteId, motivo: aviso.titulo, aviso: aviso.id }
    });
  }

  hecho(): void {
    this.run(this.service.cambiarEstado(this.aviso().id, 'COMPLETADO'),
      'No se pudo marcar como hecho.', 'Aviso hecho. Lo encuentras en el archivo.');
  }

  posponerEn(days: number): void {
    const date = new Date();
    date.setDate(date.getDate() + days);
    this.postponeDate.set(this.localIso(date));
    this.confirmarPosponer();
  }

  confirmarPosponer(): void {
    const date = this.postponeDate();
    if (!date) return this.error.set('Elige una fecha.');
    if (date < this.today) return this.error.set('La nueva fecha no puede ser pasada.');
    this.run(this.service.posponer(this.aviso().id, date), 'No se pudo posponer el aviso.',
      `Aviso pospuesto al ${this.shortDate(date)}.`);
  }

  confirmarDescartar(): void {
    if (this.esBaja() && !this.confirmBaja()) {
      return this.error.set('Marca la confirmación para dar de baja al paciente.');
    }
    this.run(this.service.descartar(this.aviso().id, this.discardReason(),
      this.discardNote().trim() || undefined, this.esBaja()),
    'No se pudo descartar el aviso.', 'Aviso descartado.');
  }

  private run(request: Observable<AvisoClinico>, fallback: string, success: string): void {
    if (this.busy()) return;
    this.error.set('');
    this.busy.set(true);
    request.pipe(finalize(() => this.busy.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.modo.set(null);
        this.toast.success(success);
      },
      error: error => this.error.set(httpErrorMessage(error, fallback))
    });
  }

  private relativeDay(iso: string): string {
    const [year, month, day] = iso.slice(0, 10).split('-').map(Number);
    const today = new Date();
    const days = Math.round((new Date(year, month - 1, day).getTime()
      - new Date(today.getFullYear(), today.getMonth(), today.getDate()).getTime()) / 86_400_000);
    return days === 0 ? 'hoy' : days === -1 ? 'ayer' : `hace ${-days} días`;
  }

  private shortDate(iso: string): string {
    const [year, month, day] = iso.split('-');
    return `${day}/${month}/${year}`;
  }

  private localIso(date: Date): string {
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }
}
