package com.campusdual.cd2026mnd1g3.model.entity;

import com.campusdual.cd2026mnd1g3.api.enums.DestinatarioRol;
import com.campusdual.cd2026mnd1g3.api.enums.TipoAlerta;
import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "alertas_sistema")
public class AlertaSistemaEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "clinica_id", nullable = false)
    private Long clinicaId;
    @Enumerated(EnumType.STRING)
    @Column(name = "destinatario_rol", nullable = false, length = 30)
    private DestinatarioRol destinatarioRol;
    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_alerta", nullable = false, length = 40)
    private TipoAlerta tipoAlerta;
    @Column(nullable = false, length = 150)
    private String titulo;
    @Column(nullable = false, length = 1000)
    private String mensaje;
    @Column(name = "fecha_programada", nullable = false)
    private LocalDateTime fechaProgramada;
    @Column(nullable = false)
    private boolean leida;
    @Column(name = "confirmada_por_granja", nullable = false)
    private boolean confirmadaPorGranja;
    @Column(name = "explotacion_id")
    private Long explotacionId;
    @Column(name = "animal_id")
    private Long animalId;
    @Column(name = "lote_stock_id")
    private Long loteStockId;

    @Column(nullable = false)
    private boolean anulada;

    public boolean isAnulada() { return anulada; }
    public void setAnulada(boolean anulada) { this.anulada = anulada; }

    /**
     * Solo lo que escribe una persona y no cambió animales de forma irreversible: mensajes del veterinario,
     * consultas y avisos de enfermo del ganadero. Las bajas, nacimientos, entradas y visitas no.
     */
    public boolean esAnulable() {
        if (anulada) return false;
        // shortcut: se distingue por el título; si aparecen más clases de mensaje, guardar la marca en una columna.
        return tipoAlerta == TipoAlerta.MENSAJE_VETERINARIO && titulo.equals("Mensaje del veterinario")
                || tipoAlerta == TipoAlerta.PARTE_GANADERO
                && (titulo.startsWith("Animal enfermo") || titulo.startsWith("Consulta del ganadero"));
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getClinicaId() { return clinicaId; }
    public void setClinicaId(Long clinicaId) { this.clinicaId = clinicaId; }
    public DestinatarioRol getDestinatarioRol() { return destinatarioRol; }
    public void setDestinatarioRol(DestinatarioRol destinatarioRol) { this.destinatarioRol = destinatarioRol; }
    public TipoAlerta getTipoAlerta() { return tipoAlerta; }
    public void setTipoAlerta(TipoAlerta tipoAlerta) { this.tipoAlerta = tipoAlerta; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }
    public String getMensaje() { return mensaje; }
    public void setMensaje(String mensaje) { this.mensaje = mensaje; }
    public LocalDateTime getFechaProgramada() { return fechaProgramada; }
    public void setFechaProgramada(LocalDateTime fechaProgramada) { this.fechaProgramada = fechaProgramada; }
    public boolean isLeida() { return leida; }
    public void setLeida(boolean leida) { this.leida = leida; }
    public boolean isConfirmadaPorGranja() { return confirmadaPorGranja; }
    public void setConfirmadaPorGranja(boolean confirmadaPorGranja) { this.confirmadaPorGranja = confirmadaPorGranja; }
    public Long getExplotacionId() { return explotacionId; }
    public void setExplotacionId(Long explotacionId) { this.explotacionId = explotacionId; }
    public Long getLoteStockId() { return loteStockId; }
    public void setLoteStockId(Long loteStockId) { this.loteStockId = loteStockId; }
    public Long getAnimalId() { return animalId; }
    public void setAnimalId(Long animalId) { this.animalId = animalId; }
}
