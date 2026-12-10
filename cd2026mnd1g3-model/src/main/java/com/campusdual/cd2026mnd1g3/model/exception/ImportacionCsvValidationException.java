package com.campusdual.cd2026mnd1g3.model.exception;

public class ImportacionCsvValidationException extends RuntimeException {
    public ImportacionCsvValidationException(String message) {
        super(message);
    }

    public ImportacionCsvValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
