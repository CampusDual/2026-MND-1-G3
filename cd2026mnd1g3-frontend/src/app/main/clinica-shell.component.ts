import { ChangeDetectionStrategy, Component, DestroyRef, HostListener, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DOCUMENT } from '@angular/common';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import {
  LucideBell, LucideCalendarDays, LucideChevronDown, LucideDownload, LucidePackage,
  LucidePanelLeftClose, LucidePanelLeftOpen, LucidePawPrint,
  LucideStethoscope
} from '@lucide/angular';
import { AuthService } from '../core/auth.service';
import { AvisoClinicoService } from '../core/aviso-clinico.service';
import { httpErrorMessage } from '../core/http-error-message';
import { ToastOutletComponent } from '../shared/toast-outlet/toast-outlet.component';
import { EMPTY, catchError, startWith, switchMap } from 'rxjs';

/** Rol que se muestra si el usuario tiene varios, de más a menos relevante en clínica. */
const ROLE_ORDER: string[] = ['ROLE_CLINIC_ADMIN', 'ROLE_VETERINARIAN', 'ROLE_FARM_MANAGER'];
const ROLE_LABELS: Record<string, string> = {
  ROLE_CLINIC_ADMIN: 'Administrador de clínica',
  ROLE_VETERINARIAN: 'Veterinario',
  ROLE_FARM_MANAGER: 'Gestor de explotación'
};

/** Marco de navegación aislado para las pantallas de clínica veterinaria. */
@Component({
  selector: 'app-clinica-shell',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink, RouterLinkActive, RouterOutlet,
    ToastOutletComponent,
    LucideBell, LucideCalendarDays, LucideChevronDown, LucideDownload, LucidePackage,
    LucidePanelLeftClose, LucidePanelLeftOpen, LucidePawPrint,
    LucideStethoscope
  ],
  templateUrl: './clinica-shell.component.html',
  styleUrl: './clinica-shell.component.scss'
})
export class ClinicaShellComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly avisos = inject(AvisoClinicoService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly document = inject(DOCUMENT);

  readonly sidebarCollapsed = signal(false);
  readonly mobileDrawerOpen = signal(false);
  readonly userMenuOpen = signal(false);
  readonly pendingToday = signal<number | null>(null);
  readonly dailyCountError = signal('');
  /** Nombre, inicial y rol del usuario conectado para el menú de usuario. */
  readonly userName = computed<string>(() => this.auth.user()?.username ?? 'Usuario');
  readonly userInitial = computed<string>(() => this.userName().charAt(0).toUpperCase());
  readonly userRole = computed<string>(() => {
    const roles: string[] = this.auth.user()?.roles ?? [];
    const known: string | undefined = ROLE_ORDER.find((role: string) => roles.includes(role));
    return known ? ROLE_LABELS[known] : 'Sin rol';
  });
  readonly isAdmin = computed<boolean>(() => this.auth.user()?.roles.includes('ROLE_CLINIC_ADMIN') ?? false);
  readonly todayLabel = new Intl.DateTimeFormat('es-ES', {
    weekday: 'long', day: 'numeric', month: 'long', year: 'numeric'
  }).format(new Date()).replace(/^./u, letter => letter.toLocaleUpperCase('es-ES'));

  constructor() {
    this.useVetoraFavicon();
    this.avisos.changes.pipe(
      startWith(undefined),
      switchMap(() => this.avisos.countPendingToday().pipe(catchError(error => {
        this.dailyCountError.set(httpErrorMessage(error, 'No se pudo cargar el contador de avisos.'));
        return EMPTY;
      }))),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: result => {
        this.pendingToday.set(result.pendingToday);
        this.dailyCountError.set('');
      },
      error: error => {
        this.dailyCountError.set(httpErrorMessage(error, 'No se pudo cargar el contador de avisos.'));
      }
    });
  }

  toggleSidebar(): void {
    if (window.matchMedia('(max-width: 760px)').matches) {
      this.mobileDrawerOpen.update(open => !open);
      return;
    }
    this.sidebarCollapsed.update(collapsed => !collapsed);
  }

  /** La pestaña del navegador muestra el icono de Vetora solo dentro de la clínica; al salir se restaura el original. */
  private useVetoraFavicon(): void {
    const link = this.document.querySelector<HTMLLinkElement>('link[rel~="icon"]');
    if (!link) return;
    const href = link.getAttribute('href') ?? '';
    const type = link.getAttribute('type');
    link.setAttribute('href', 'brand/vetora-icon.png');
    link.setAttribute('type', 'image/png');
    this.destroyRef.onDestroy(() => {
      link.setAttribute('href', href);
      if (type) link.setAttribute('type', type); else link.removeAttribute('type');
    });
  }

  closeDrawer(): void {
    this.mobileDrawerOpen.set(false);
  }

  toggleUserMenu(): void {
    this.userMenuOpen.update(open => !open);
  }

  logout(): void {
    this.auth.logout();
    void this.router.navigate(['/login']);
  }

  @HostListener('document:keydown.escape')
  closeTransientMenus(): void {
    this.mobileDrawerOpen.set(false);
    this.userMenuOpen.set(false);
  }
}
