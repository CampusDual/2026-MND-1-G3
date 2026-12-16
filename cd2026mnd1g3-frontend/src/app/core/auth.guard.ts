import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

/**
 * Guard mínimo para impedir acceso directo sin autenticación.
 */
export const authGuard: CanActivateFn = route => {
  const authService: AuthService = inject(AuthService);
  const router: Router = inject(Router);

  if (!authService.isAuthenticated()) {
    return router.createUrlTree(['/login']);
  }

  // El ganadero solo tiene su portal; el personal de la clínica no entra en él.
  const farmer = authService.user()?.roles.includes('ROLE_FARM_MANAGER') ?? false;
  if (farmer !== (route.routeConfig?.path === 'granja')) {
    return router.createUrlTree([farmer ? '/granja' : '/portal']);
  }
  return true;
};