package com.campusdual.cd2026mnd1g3.model.exception;

/** Error de validación de un archivo del historial que debe mostrarse al usuario. */
public class HistorialAdjuntoValidationException extends IllegalArgumentException {
    public HistorialAdjuntoValidationException(String message) {
        super(message);
    }
}
