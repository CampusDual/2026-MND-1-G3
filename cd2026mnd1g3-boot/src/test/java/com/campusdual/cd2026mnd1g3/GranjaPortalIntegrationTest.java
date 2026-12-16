package com.campusdual.cd2026mnd1g3;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
class GranjaPortalIntegrationTest {
    private final RequestPostProcessor farmer = httpBasic("ganadero", "ganadero1234");
    private final RequestPostProcessor vet = httpBasic("admin", "admin1234");

    private static RequestPostProcessor httpBasic(String user, String password) {
        return request -> {
            request.addHeader("Authorization", "Basic "
                    + java.util.Base64.getEncoder().encodeToString((user + ":" + password).getBytes()));
            return request;
        };
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private com.campusdual.cd2026mnd1g3.model.service.ProtocoloCiclicoService protocols;
    @Autowired
    private com.campusdual.cd2026mnd1g3.model.repository.AnimalRepository animals;
    @Autowired
    private com.campusdual.cd2026mnd1g3.model.repository.UserRepository users;

    @Test
    @org.springframework.transaction.annotation.Transactional
    void withdrawalFollowsDateAndLotsLoseOnlyTheHeadsSent() throws Exception {
        Long farmId = users.findByUsername("ganadero").orElseThrow().getFarmId();
        var animal = animals.findByClinicaIdAndFarmIdAndFechaBajaIsNullOrderByEarTag(1L, farmId).get(0);
        var fin = java.time.LocalDate.now().plusDays(5);
        protocols.cambiarEstado(animal, EstadoSanitario.EN_RETIRADA_MEDICAMENTO, fin);
        protocols.cambiarEstado(animal, EstadoSanitario.ENFERMO, null);
        animal.setCantidadCabezas(50);

        String venta = "{\"tipo\":\"BAJA\",\"motivo\":\"VENTA\",\"cabezas\":1,\"crotal\":\"" + animal.getEarTag() + "\"}";
        mvc.perform(post("/api/granja/partes").with(farmer).contentType(MediaType.APPLICATION_JSON).content(venta))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/granja/partes").with(farmer).contentType(MediaType.APPLICATION_JSON)
                        .content(venta.replace("VENTA", "MUERTE").replace("\"cabezas\":1,", "")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/granja/partes").with(farmer).contentType(MediaType.APPLICATION_JSON)
                        .content(venta.replace("VENTA", "MUERTE")))
                .andExpect(status().isCreated());
        assertEquals(49, animal.getCantidadCabezas());

        mvc.perform(post("/api/granja/partes").with(farmer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"NACIMIENTO\",\"crotal\":\"NACIDO-1\",\"fechaNacimiento\":\"2026-01-02\"}"))
                .andExpect(status().isCreated());
        assertEquals(java.time.LocalDate.of(2026, 1, 2), animals.findByClinicaIdAndFarmIdAndFechaBajaIsNullOrderByEarTag(1L, farmId)
                .stream().filter(a -> a.getEarTag().equals("NACIDO-1")).findFirst().orElseThrow().getBirthDate());
        // La urgencia que genera el veterinario no es un aviso del ganadero.
        mvc.perform(get("/api/granja").with(farmer))
                .andExpect(jsonPath("$.avisos[?(@.tipoAlerta == 'URGENCIA_ANIMAL_ENFERMO')]").isEmpty());
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void intakeKeepsGoodTagsInQuarantineAndReturnsTheRest() throws Exception {
        Long farmId = users.findByUsername("ganadero").orElseThrow().getFarmId();
        String propio = animals.findByClinicaIdAndFarmIdAndFechaBajaIsNullOrderByEarTag(1L, farmId).get(0).getEarTag();
        String body = "{\"crotales\":[\"compra 1\",\"COMPRA1\",\"" + propio + "\",\"mal*\"],\"enfermos\":[\"COMPRA1\"]}";
        mvc.perform(post("/api/granja/entradas").with(farmer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.registrados.length()").value(1))
                .andExpect(jsonPath("$.rechazados.length()").value(2));
        var nuevo = animals.findByEarTagIgnoreCase("COMPRA1").orElseThrow();
        assertEquals(EstadoSanitario.CUARENTENA, nuevo.getEstadoSanitario());

        // Un animal vendido vuelve con su misma ficha.
        nuevo.setFechaBaja(java.time.LocalDate.now());
        nuevo.setMotivoBaja(com.campusdual.cd2026mnd1g3.api.enums.MotivoBaja.VENTA);
        mvc.perform(post("/api/granja/entradas").with(farmer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"crotales\":[\"COMPRA1\"]}"))
                .andExpect(jsonPath("$.registrados.length()").value(1));
        assertEquals(nuevo.getId(), animals.findByEarTagIgnoreCase("COMPRA1").orElseThrow().getId());
        org.junit.jupiter.api.Assertions.assertNull(nuevo.getFechaBaja());
    }

    @Test
    void farmerOnlyReachesOwnFarm() throws Exception {
        mvc.perform(get("/api/granja").with(farmer)).andExpect(status().isOk());
        mvc.perform(get("/api/alertas").with(farmer)).andExpect(status().isForbidden());
        mvc.perform(get("/api/explotaciones").with(farmer)).andExpect(status().isForbidden());
        mvc.perform(get("/api/users/1").with(farmer)).andExpect(status().isForbidden());
        mvc.perform(get("/api/users").with(farmer)).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/granja").with(vet)).andExpect(status().isForbidden());
    }

    @Test
    void reportReachesVetAndUnknownTagIsRejected() throws Exception {
        mvc.perform(post("/api/granja/partes").with(farmer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"CONSULTA\",\"detalle\":\"parte-de-prueba\"}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/alertas").with(vet))
                .andExpect(jsonPath("$[?(@.mensaje == 'parte-de-prueba')]").isNotEmpty());
        mvc.perform(post("/api/granja/partes").with(farmer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"ENFERMO\",\"crotal\":\"NO-EXISTE\"}"))
                .andExpect(status().isBadRequest());
    }
}
