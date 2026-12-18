import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, effect, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { httpErrorMessage } from '../core/http-error-message';

interface EntradaPendiente {
  procedencia: string;
  animales: { id: number; crotal: string; cabezas: number; llegoEnfermo: boolean }[];
}

/** Entradas de ganado en cuarentena que el veterinario tiene que revisar. */
@Component({
  selector: 'app-entradas-pendientes',
  standalone: true,
  template: `
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @for (entrada of entradas(); track entrada.procedencia) {
      <section [attr.aria-label]="entrada.procedencia">
        <h2>Entrada sin revisar · {{ entrada.animales.length }}</h2>
        <p>{{ entrada.procedencia }}</p>
        <div class="lista">
          @for (a of entrada.animales; track a.id) {
            <label>
              <input type="checkbox" [checked]="!excluidos().has(a.id)" (change)="alternar(a.id)">
              {{ a.crotal }}@if (a.cabezas > 1) { · {{ a.cabezas }} cabezas }
              @if (a.llegoEnfermo) { <strong>llegó enfermo</strong> }
            </label>
          }
        </div>
        <button type="button" [disabled]="enviando() || !marcados(entrada).length" (click)="validar(entrada)">
          Dar por sanos {{ marcados(entrada).length }}
        </button>
      </section>
    }
  `,
  styles: `
    section { margin-bottom: 16px; padding: 14px 16px; border: 1px solid var(--border-subtle); border-radius: var(--radius-card); background: var(--warning-soft-bg); }
    h2 { margin: 0; font-size: 16px; }
    .lista { display: flex; flex-wrap: wrap; gap: 4px 18px; max-height: 180px; overflow: auto; margin-bottom: 10px; }
    label { display: flex; align-items: center; gap: 6px; min-height: 36px; }
    button { min-height: 40px; padding: 8px 16px; border: 0; border-radius: 8px; background: var(--brand-primary); color: var(--text-on-brand); font: inherit; font-weight: 700; cursor: pointer; }
    button:disabled { opacity: .5; }
  `
})
export class EntradasPendientesComponent {
  private readonly http = inject(HttpClient);
  private readonly destroyRef = inject(DestroyRef);

  readonly farmId = input.required<number>();
  readonly validada = output<void>();
  readonly entradas = signal<EntradaPendiente[]>([]);
  /** Los que el veterinario deja en cuarentena; los que llegaron enfermos empiezan desmarcados. */
  readonly excluidos = signal(new Set<number>());
  readonly enviando = signal(false);
  readonly error = signal('');

  constructor() {
    effect(() => this.cargar(this.farmId()));
  }

  marcados(entrada: EntradaPendiente): number[] {
    return entrada.animales.map(a => a.id).filter(id => !this.excluidos().has(id));
  }

  alternar(id: number): void {
    this.excluidos.update(actual => {
      const nuevo = new Set(actual);
      if (!nuevo.delete(id)) nuevo.add(id);
      return nuevo;
    });
  }

  validar(entrada: EntradaPendiente): void {
    this.enviando.set(true);
    this.error.set('');
    this.http.post(`/api/explotaciones/${this.farmId()}/entradas/validar`, this.marcados(entrada))
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: () => {
          this.enviando.set(false);
          this.cargar(this.farmId());
          this.validada.emit();
        },
        error: (error: HttpErrorResponse) => {
          this.enviando.set(false);
          this.error.set(httpErrorMessage(error, 'No se pudo validar la entrada.'));
        }
      });
  }

  private cargar(farmId: number): void {
    this.http.get<EntradaPendiente[]>(`/api/explotaciones/${farmId}/entradas`)
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: entradas => {
          this.entradas.set(entradas);
          this.excluidos.set(new Set(entradas.flatMap(e => e.animales).filter(a => a.llegoEnfermo).map(a => a.id)));
        },
        error: () => this.error.set('No se pudieron cargar las entradas pendientes.')
      });
  }
}
