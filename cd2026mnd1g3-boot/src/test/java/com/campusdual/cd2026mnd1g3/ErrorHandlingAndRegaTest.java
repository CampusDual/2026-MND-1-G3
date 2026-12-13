package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.dto.AltaExplotacionRequestDto;
import com.campusdual.cd2026mnd1g3.api.enums.Species;
import com.campusdual.cd2026mnd1g3.ws.controller.RestExceptionHandler;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Errores 4xx correctos (no 500) y formato del código REGA. */
class ErrorHandlingAndRegaTest {
    @RestController
    static class Dummy {
        @GetMapping("/dummy")
        String required(@RequestParam String type) {
            return type;
        }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Dummy())
            .setControllerAdvice(new RestExceptionHandler()).build();

    @Test
    void missingRequiredParameterIsBadRequestNotServerError() throws Exception {
        mvc.perform(get("/dummy"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Falta el parámetro obligatorio 'type'"));
    }

    @Test
    void unknownPathIsNotFoundNotServerError() throws Exception {
        mvc.perform(get("/no-existe")).andExpect(status().isNotFound());
    }

    @Test
    void regaMustBeEsFollowedByTenToTwelveDigits() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        for (String valid : new String[] {"ES2700100045", "ES280010000123"}) {
            assertEquals(0, violations(validator, valid), valid);
        }
        for (String invalid : new String[] {"???", "es27", "ES12345", "XX2700100045", ""}) {
            assertTrue(violations(validator, invalid) > 0, invalid);
        }
    }

    private static int violations(Validator validator, String rega) {
        return validator.validateProperty(new AltaExplotacionRequestDto(
                "Granja", rega, Species.OVINO, null, null, null, null), "regaCode").size();
    }
}
