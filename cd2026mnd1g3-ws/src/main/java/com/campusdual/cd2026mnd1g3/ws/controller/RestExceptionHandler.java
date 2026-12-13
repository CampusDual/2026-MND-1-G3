package com.campusdual.cd2026mnd1g3.ws.controller;

import com.campusdual.cd2026mnd1g3.model.exception.UserNotFoundException;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.model.exception.ExplotacionValidationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class RestExceptionHandler {

    private static final ZoneId ERROR_TIMESTAMP_ZONE = ZoneOffset.UTC;

    /**
     * Mapea errores de negocio de recursos no encontrados.
     *
     * @param exception excepcion de negocio
     * @return respuesta HTTP 404
     */
    @ExceptionHandler({UserNotFoundException.class, ResourceNotFoundException.class})
    public ResponseEntity<Map<String, Object>> handleUserNotFound(RuntimeException exception) {
        return buildErrorResponse(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    /**
     * Mapea errores de permisos insuficientes.
     *
     * @param exception excepcion de acceso denegado
     * @return respuesta HTTP 403
     */
    @ExceptionHandler(ExplotacionValidationException.class)
    public ResponseEntity<Map<String, String>> handleFarmValidation(
            ExplotacionValidationException exception) {
        return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleAccessDenied(AccessDeniedException exception) {
        return buildErrorResponse(HttpStatus.FORBIDDEN, "No tienes permisos para realizar esta operacion");
    }

    /**
     * Mapea errores de validacion de parametros o payload.
     *
     * @param exception excepcion de validacion
     * @return respuesta HTTP 400
     */
    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentNotValidException.class})
    public ResponseEntity<Map<String, Object>> handleBadRequest(Exception exception) {
        String message = exception.getMessage();
        if (exception instanceof MethodArgumentNotValidException methodArgumentNotValidException) {
            FieldError fieldError = methodArgumentNotValidException.getBindingResult().getFieldError();
            if (fieldError != null && fieldError.getDefaultMessage() != null) {
                message = fieldError.getDefaultMessage();
            }
        }
        return buildErrorResponse(HttpStatus.BAD_REQUEST, message);
    }

    /**
     * Mapea archivos que superan el límite de subida.
     *
     * @param exception excepcion de tamaño
     * @return respuesta HTTP 413
     */
    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.dao.DataIntegrityViolationException.class})
    public ResponseEntity<Map<String, Object>> handleInvalidData(Exception exception) {
        return handleBadRequest(new IllegalArgumentException("Hay un dato con un formato o tamaño no válido"));
    }

    @ExceptionHandler({org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class})
    public ResponseEntity<Map<String, Object>> handleMissingParameter(Exception exception) {
        String name = exception instanceof org.springframework.web.bind.MissingServletRequestParameterException parameter
                ? parameter.getParameterName()
                : ((org.springframework.web.multipart.support.MissingServletRequestPartException) exception).getRequestPartName();
        return buildErrorResponse(HttpStatus.BAD_REQUEST, "Falta el parámetro obligatorio '" + name + "'");
    }

    @ExceptionHandler({org.springframework.web.servlet.resource.NoResourceFoundException.class,
            org.springframework.web.servlet.NoHandlerFoundException.class})
    public ResponseEntity<Map<String, Object>> handleNoResource(Exception exception) {
        return buildErrorResponse(HttpStatus.NOT_FOUND, "Recurso no encontrado");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleTooLarge(MaxUploadSizeExceededException exception) {
        return buildErrorResponse(HttpStatus.PAYLOAD_TOO_LARGE, "El archivo es demasiado grande (máximo 10 MB)");
    }

    /**
     * Mapea errores inesperados no controlados.
     *
     * @param exception excepcion no controlada
     * @return respuesta HTTP 500
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGenericException(Exception exception) {
        return buildErrorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "Error interno no controlado");
    }

    private ResponseEntity<Map<String, Object>> buildErrorResponse(HttpStatus status, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", OffsetDateTime.now(ERROR_TIMESTAMP_ZONE).toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        return ResponseEntity.status(status).body(body);
    }
}
