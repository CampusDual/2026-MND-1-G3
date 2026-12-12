import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Attachment, ClinicaFilesService } from '../../core/clinica-files.service';
import { httpErrorMessage } from '../../core/http-error-message';
import { ToastService } from '../../core/toast.service';

const MAX_BYTES = 10 * 1024 * 1024;

/** Imágenes y PDF de la ficha clínica, con miniatura y apertura en otra pestaña. */
@Component({
  selector: 'app-patient-attachments',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe],
  templateUrl: './patient-attachments.component.html',
  styleUrl: './patient-attachments.component.scss'
})
export class PatientAttachmentsComponent implements OnInit {
  readonly patientId = input.required<number>();

  private readonly service = inject(ClinicaFilesService);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);

  readonly attachments = signal<Attachment[]>([]);
  readonly urls = signal<Record<number, string>>({});
  readonly uploading = signal(false);
  readonly error = signal('');

  constructor() {
    this.destroyRef.onDestroy(() => Object.values(this.urls()).forEach(url => URL.revokeObjectURL(url)));
  }

  ngOnInit(): void {
    this.service.attachments(this.patientId()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: items => {
        this.attachments.set(items);
        // shortcut: descarga todos los archivos al abrir; generar miniaturas si una ficha acumula muchos.
        items.forEach(item => this.fetch(item));
      },
      error: error => this.error.set(httpErrorMessage(error, 'No se pudieron cargar los archivos.'))
    });
  }

  upload(event: Event, file: HTMLInputElement, name: HTMLInputElement): void {
    event.preventDefault();
    const selected = file.files?.[0];
    if (!selected) {
      this.error.set('Elige un archivo.');
      return;
    }
    if (selected.size > MAX_BYTES) {
      this.error.set('Máximo 10 MB.');
      return;
    }
    this.error.set('');
    this.uploading.set(true);
    this.service.upload(this.patientId(), selected, name.value.trim()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: added => {
        this.uploading.set(false);
        this.attachments.update(items => [added, ...items]);
        this.fetch(added);
        file.value = '';
        name.value = '';
        this.toast.success('Archivo adjuntado.');
      },
      error: error => {
        this.uploading.set(false);
        this.error.set(httpErrorMessage(error, 'No se pudo subir el archivo.'));
      }
    });
  }

  remove(item: Attachment): void {
    if (!window.confirm(`¿Quitar «${item.name}» de la ficha?`)) return;
    this.service.remove(this.patientId(), item.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.attachments.update(items => items.filter(other => other.id !== item.id));
        this.toast.success('Archivo quitado.');
      },
      error: error => this.error.set(httpErrorMessage(error, 'No se pudo quitar el archivo.'))
    });
  }

  private fetch(item: Attachment): void {
    this.service.content(this.patientId(), item.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => this.urls.update(urls => ({ ...urls, [item.id]: URL.createObjectURL(blob) })),
      error: error => this.error.set(httpErrorMessage(error, `No se pudo abrir «${item.name}».`))
    });
  }
}
