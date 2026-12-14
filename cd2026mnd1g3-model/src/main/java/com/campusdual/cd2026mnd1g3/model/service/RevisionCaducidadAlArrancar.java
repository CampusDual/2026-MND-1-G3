package com.campusdual.cd2026mnd1g3.model.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Si la aplicación no estaba encendida a las 8:00, la revisión diaria no se pierde: se hace al arrancar. */
@Component
public class RevisionCaducidadAlArrancar {
    private static final Logger log = LoggerFactory.getLogger(RevisionCaducidadAlArrancar.class);
    private final InventarioService inventarioService;

    public RevisionCaducidadAlArrancar(InventarioService inventarioService) {
        this.inventarioService = inventarioService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void revisar() {
        try {
            inventarioService.revisarCaducidades();
        } catch (RuntimeException failure) {
            // Un fallo aquí no debe impedir que la aplicación arranque.
            log.warn("No se pudo revisar la caducidad de los lotes al arrancar", failure);
        }
    }
}
