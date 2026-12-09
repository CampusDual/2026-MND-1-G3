package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.ws.controller.ClinicaConsultaController;
import com.campusdual.cd2026mnd1g3.ws.controller.ClinicaPacienteController;
import com.campusdual.cd2026mnd1g3.model.exception.ResourceNotFoundException;
import com.campusdual.cd2026mnd1g3.ws.controller.RestExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClinicaConsultaControllerTest {
    @Test
    void historialSoapExponeLecturaCreacionYBorradoLogico() {
        List<Method> endpoints = Arrays.stream(ClinicaConsultaController.class.getDeclaredMethods())
                .filter(method -> hasSoapCollectionPath(method))
                .toList();

        assertEquals(2, endpoints.size());
        assertTrue(endpoints.stream().allMatch(method ->
                method.isAnnotationPresent(GetMapping.class)
                        || method.isAnnotationPresent(PostMapping.class)));
        assertTrue(Arrays.stream(ClinicaConsultaController.class.getDeclaredMethods())
                .anyMatch(method -> hasPath(
                        method.getAnnotation(DeleteMapping.class),
                        "/pacientes/{patientId}/consultas/{consultationId}")));
        assertTrue(Arrays.stream(ClinicaPacienteController.class.getDeclaredMethods())
                .anyMatch(method -> hasPath(
                        method.getAnnotation(DeleteMapping.class), "/{patientId}")));
        assertTrue(Arrays.stream(ClinicaConsultaController.class.getDeclaredMethods())
                .filter(method -> hasPath(method.getAnnotation(DeleteMapping.class),
                        "/pacientes/{patientId}/consultas/{consultationId}"))
                .allMatch(method -> method.getAnnotation(PreAuthorize.class).value()
                        .equals("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")));
        assertTrue(Arrays.stream(ClinicaPacienteController.class.getDeclaredMethods())
                .filter(method -> hasPath(method.getAnnotation(DeleteMapping.class), "/{patientId}"))
                .allMatch(method -> method.getAnnotation(PreAuthorize.class).value()
                        .equals("hasAnyAuthority('ROLE_CLINIC_ADMIN','ROLE_VETERINARIAN')")));
    }

    private boolean hasSoapCollectionPath(Method method) {
        String path = "/pacientes/{patientId}/consultas";
        return hasPath(method.getAnnotation(GetMapping.class), path)
                || hasPath(method.getAnnotation(PostMapping.class), path);
    }

    private boolean hasPath(GetMapping mapping, String expected) {
        return mapping != null && Arrays.asList(mapping.value()).contains(expected);
    }

    private boolean hasPath(PostMapping mapping, String expected) {
        return mapping != null && Arrays.asList(mapping.value()).contains(expected);
    }

    private boolean hasPath(DeleteMapping mapping, String expected) {
        return mapping != null && Arrays.asList(mapping.value()).contains(expected);
    }

    @Test
    void gestionaLosRecursosClinicosNoEncontradosComoNotFound() {
        var response = new RestExceptionHandler()
                .handleUserNotFound(new ResourceNotFoundException("Paciente", 12L));

        assertTrue(response.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND));
        assertTrue(response.getBody() != null
                && response.getBody().get("message").equals("Paciente no encontrado: 12"));
    }
}
