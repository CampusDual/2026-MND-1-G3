import { DOCUMENT } from '@angular/common';
import { A11yModule } from '@angular/cdk/a11y';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import {
  ChangeDetectionStrategy, Component, DestroyRef, ElementRef, HostListener, inject, signal
} from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable } from 'rxjs';
import { LucideAlertTriangle } from '@lucide/angular';
import { httpErrorMessage } from '../../core/http-error-message';
import { ToastService } from '../../core/toast.service';

export interface ConfirmDialogData {
  title: string;
  description: string;
  confirmLabel: string;
  requireConfirmationText?: string;
  onConfirm: () => Observable<void>;
}

/** Diálogo reutilizable para confirmar operaciones destructivas de clínica. */
@Component({
  selector: 'app-confirm-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [A11yModule, ReactiveFormsModule, LucideAlertTriangle],
  templateUrl: './confirm-dialog.component.html',
  styleUrl: './confirm-dialog.component.scss'
})
export class ConfirmDialogComponent {
  readonly data = inject<ConfirmDialogData>(DIALOG_DATA);
  readonly confirmationText = new FormControl('', { nonNullable: true });
  readonly submitting = signal(false);
  readonly errorMessage = signal('');

  private readonly dialogRef = inject<DialogRef<boolean>>(DialogRef);
  private readonly destroyRef = inject(DestroyRef);
  private readonly elementRef = inject(ElementRef<HTMLElement>);
  private readonly document = inject(DOCUMENT);
  private readonly toastService = inject(ToastService);

  constructor() {
    this.inheritClinicTokens();
    this.dialogRef.backdropClick.pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(() => this.closeIfIdle());
  }

  isConfirmationValid(): boolean {
    return !this.data.requireConfirmationText
      || this.confirmationText.value === this.data.requireConfirmationText;
  }

  confirm(): void {
    if (this.submitting() || !this.isConfirmationValid()) return;
    this.submitting.set(true);
    this.errorMessage.set('');
    this.data.onConfirm().pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: () => {
        this.submitting.set(false);
        this.dialogRef.close(true);
      },
      error: error => {
        const message = httpErrorMessage(error, 'No se pudo completar la eliminación.');
        this.errorMessage.set(message);
        this.toastService.error(message);
        this.submitting.set(false);
      }
    });
  }

  cancel(): void {
    this.closeIfIdle();
  }

  @HostListener('document:keydown.escape', ['$event'])
  onEscape(event: KeyboardEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.closeIfIdle();
  }

  private closeIfIdle(): void {
    if (!this.submitting()) {
      this.dialogRef.close(false);
    }
  }

  private inheritClinicTokens(): void {
    const clinicShell = this.document.querySelector('.clinic-shell, .farm-shell, .vetora-page');
    const computedStyles = this.document.defaultView?.getComputedStyle(clinicShell ?? this.document.documentElement);
    if (!computedStyles) return;
    const overlayContainer = this.document.querySelector('.cdk-overlay-container');
    const tokenTargets: HTMLElement[] = overlayContainer
      ? [this.elementRef.nativeElement, overlayContainer as HTMLElement]
      : [this.elementRef.nativeElement];
    const tokens = [
      '--bg-surface', '--bg-canvas', '--bg-subtle', '--border-subtle',
      '--font-sans', '--brand-primary', '--danger-bg', '--danger-text-on-fill', '--danger-text', '--danger-soft-bg',
      '--text-primary', '--text-secondary', '--text-muted', '--radius-card',
      '--shadow-dialog', '--overlay-backdrop'
    ];
    for (const token of tokens) {
      const value = computedStyles.getPropertyValue(token).trim();
      if (value) {
        for (const target of tokenTargets) {
          // Renderer2.setStyle ignora las variables CSS (--x) si no lleva el flag DashCase: el diálogo salía sin fondo.
          target.style.setProperty(token, value);
        }
      }
    }
  }
}
