import { Routes } from '@angular/router';
import { authGuard } from './core/auth.guard';
import { ItWorksComponent } from './main/it-works.component';
import { clinicaPacienteAltaGuard } from './main/guards/clinica-paciente-alta.guard';

// Clínica y ganadería se cargan al entrar en cada módulo: quien solo usa uno no descarga el otro.
export const routes: Routes = [
	{ path: 'login', loadComponent: () => import('./auth/login.component').then(m => m.LoginComponent) },
	{ path: 'it-works', component: ItWorksComponent, canActivate: [authGuard] },
	{ path: 'dashboard', redirectTo: 'ganaderia', pathMatch: 'full' },
	{
		path: 'ganaderia',
		loadComponent: () => import('./main/ganaderia-hud.component').then(m => m.GanaderiaHudComponent),
		canActivate: [authGuard],
		children: [
			{ path: '', loadComponent: () => import('./main/ganaderia-directorio.component').then(m => m.GanaderiaDirectorioComponent), pathMatch: 'full' },
			{ path: 'directorio', redirectTo: '', pathMatch: 'full' },
			{ path: 'centro-control', redirectTo: '', pathMatch: 'full' },
			{ path: 'inventario', loadComponent: () => import('./main/ganaderia-inventario.component').then(m => m.GanaderiaInventarioComponent) },
			{ path: 'explotaciones/:farmId', loadComponent: () => import('./main/ganaderia-explotacion.component').then(m => m.GanaderiaExplotacionComponent) }
		]
	},
	{
		path: 'clinica',
		loadComponent: () => import('./main/clinica-shell.component').then(m => m.ClinicaShellComponent),
		canActivate: [authGuard],
		children: [
			{ path: '', loadComponent: () => import('./main/clinica-inicio.component').then(m => m.ClinicaInicioComponent), pathMatch: 'full' },
			{ path: 'pacientes', loadComponent: () => import('./main/clinica-pacientes.component').then(m => m.ClinicaPacientesComponent) },
			{ path: 'pacientes/nueva', loadComponent: () => import('./main/clinica-paciente-alta.component').then(m => m.ClinicaPacienteAltaComponent), canDeactivate: [clinicaPacienteAltaGuard] },
			{ path: 'pacientes/alta', redirectTo: 'pacientes/nueva', pathMatch: 'full' },
			{ path: 'pacientes/:id', loadComponent: () => import('./main/clinica-paciente-ficha.component').then(m => m.ClinicaPacienteFichaComponent) },
			{ path: 'avisos', loadComponent: () => import('./main/clinica-avisos.component').then(m => m.ClinicaAvisosComponent) },
			{ path: 'agenda', loadComponent: () => import('./main/clinica-agenda.component').then(m => m.ClinicaAgendaComponent) },
			{ path: 'datos', loadComponent: () => import('./main/clinica-datos.component').then(m => m.ClinicaDatosComponent) },
			{ path: 'inventario', loadComponent: () => import('./main/clinica-inventario.component').then(m => m.ClinicaInventarioComponent) }
		]
	},
	{ path: 'granja', loadComponent: () => import('./main/granja-portal.component').then(m => m.GranjaPortalComponent), canActivate: [authGuard] },
	{ path: 'portal', loadComponent: () => import('./main/portal-selector.component').then(m => m.PortalSelectorComponent), canActivate: [authGuard] },
	{ path: '', pathMatch: 'full', redirectTo: 'login' },
	{ path: '**', redirectTo: 'login' }
];
