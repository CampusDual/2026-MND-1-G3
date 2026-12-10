package com.campusdual.cd2026mnd1g3.model.exception;

/** Error de validación al registrar una explotación ganadera. */
public class ExplotacionValidationException extends RuntimeException {
    public ExplotacionValidationException(String message) {
        super(message);
    }
}
