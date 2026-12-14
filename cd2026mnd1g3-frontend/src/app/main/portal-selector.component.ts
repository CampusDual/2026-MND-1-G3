import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { LucideArrowRight, LucideLogOut, LucideStethoscope, LucideTractor } from '@lucide/angular';
import { catchError, forkJoin, of } from 'rxjs';
import { AuthService } from '../core/auth.service';
import { AvisoClinicoService } from '../core/aviso-clinico.service';
import { ClinicaAgendaService } from '../core/clinica-agenda.service';
import { GanaderiaHierarchyService } from '../core/ganaderia-hierarchy.service';

const plural = (count: number, one: string, many: string): string => `${count} ${count === 1 ? one : many}`;

/** Fecha local yyyy-MM-dd (toISOString daría la fecha UTC). */
function localDate(offset: number): string {
  const date = new Date();
  date.setDate(date.getDate() + offset);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

/**
 * Permite elegir el portal de trabajo de la plataforma.
 */
@Component({
  selector: 'app-portal-selector',
  standalone: true,
  imports: [RouterLink, LucideArrowRight, LucideLogOut, LucideStethoscope, LucideTractor],
  templateUrl: './portal-selector.component.html',
  styleUrl: './portal-selector.component.scss'
})
export class PortalSelectorComponent {
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly userName = computed<string>(() => this.authService.user()?.username ?? 'Usuario');
  readonly userInitial = computed<string>(() => this.userName().charAt(0).toUpperCase());
  /** Cifra de cada módulo en su tarjeta; si la llamada falla (p. ej. el rol no llega a ese módulo) la línea no se muestra. */
  readonly farmStats = signal('');
  readonly clinicStats = signal('');

  constructor() {
    const hierarchy = inject(GanaderiaHierarchyService);
    const agenda = inject(ClinicaAgendaService);
    const avisos = inject(AvisoClinicoService);

    // shortcut: las cabezas suman solo las primeras 100 explotaciones; si algún día hay más, pedir un total al backend.
    hierarchy.findFarms('', 0, 100).pipe(catchError(() => of(null)), takeUntilDestroyed(this.destroyRef)).subscribe(page => {
      if (!page) return;
      const heads = page.content.reduce((sum, farm) => sum + farm.totalHeads, 0);
      this.farmStats.set(`${plural(page.totalElements, 'explotación', 'explotaciones')} · ${plural(heads, 'cabeza', 'cabezas')}`);
    });

    const today = localDate(0);
    forkJoin({
      citas: agenda.find(today, localDate(1)).pipe(catchError(() => of(null))),
      avisos: avisos.countPendingToday().pipe(catchError(() => of(null)))
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe(({ citas, avisos: pending }) => {
      const parts: string[] = [];
      if (citas) {
        const count = citas.filter(item => item.startsAt.startsWith(today) && item.status !== 'CANCELLED').length;
        parts.push(plural(count, 'cita hoy', 'citas hoy'));
      }
      if (pending) parts.push(plural(pending.pendingToday, 'aviso por atender', 'avisos por atender'));
      this.clinicStats.set(parts.join(' · '));
    });
  }

  logout(): void {
    this.authService.logout();
    this.router.navigate(['/login']);
  }
}
