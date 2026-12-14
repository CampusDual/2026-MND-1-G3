package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.dto.ProtocolEventDto;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoSanitario;
import com.campusdual.cd2026mnd1g3.api.enums.EventType;
import com.campusdual.cd2026mnd1g3.api.enums.Species;
import com.campusdual.cd2026mnd1g3.api.enums.TipoAlerta;
import com.campusdual.cd2026mnd1g3.model.entity.AlertaSistemaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.AnimalEntity;
import com.campusdual.cd2026mnd1g3.model.entity.FarmEntity;
import com.campusdual.cd2026mnd1g3.model.repository.AlertaSistemaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.AnimalRepository;
import com.campusdual.cd2026mnd1g3.model.repository.FarmRepository;
import com.campusdual.cd2026mnd1g3.model.repository.ProtocolEventRepository;
import com.campusdual.cd2026mnd1g3.model.service.ProtocoloCiclicoService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sin @Transactional a propósito: los avisos salen en AFTER_COMMIT y solo se ven si la
 * transacción termina de verdad (antes se perdían en silencio).
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:hsqldb:mem:ganaderia-alertas;sql.syntax_pgs=true")
class GanaderiaAlertasIntegrationTest {
    private static final long CLINICA = 9921L;

    @Autowired private FarmRepository farmRepository;
    @Autowired private AnimalRepository animalRepository;
    @Autowired private AlertaSistemaRepository alertRepository;
    @Autowired private ProtocolEventRepository eventRepository;
    @Autowired private ProtocoloCiclicoService protocolos;

    @AfterEach
    void limpiar() {
        alertRepository.deleteAll(alertRepository.findByClinicaIdOrderByFechaProgramadaDesc(CLINICA));
        eventRepository.deleteAll(eventRepository.findByClinica(CLINICA, null));
        animalRepository.deleteAll(animalRepository.findAll().stream().filter(a -> a.getClinicaId().equals(CLINICA)).toList());
        farmRepository.deleteAll(farmRepository.findByClinicaId(CLINICA));
    }

    private AnimalEntity animalEnGranjaNueva() {
        FarmEntity farm = new FarmEntity();
        farm.setName("Granja alertas");
        farm.setRegaCode("ES9921000001");
        farm.setMainSpecies(Species.VACUNO_LECHE);
        farm.setClinicaId(CLINICA);
        farm = farmRepository.save(farm);
        AnimalEntity animal = new AnimalEntity();
        animal.setEarTag("GA-0001");
        animal.setSpecies(Species.VACUNO_LECHE);
        animal.setEstadoSanitario(EstadoSanitario.SANO);
        animal.setClinicaId(CLINICA);
        animal.setFarm(farm);
        return animalRepository.save(animal);
    }

    private ProtocolEventDto antibiotico(AnimalEntity animal, LocalDate fecha) {
        ProtocolEventDto dto = new ProtocolEventDto();
        dto.setEventType(EventType.TRATAMIENTO_MEDICO);
        dto.setTitle("Antibiótico");
        dto.setApplicationDate(fecha);
        dto.setWithdrawalDays(6);
        dto.setNextCycleDays(0);
        dto.setFarmId(animal.getFarm().getId());
        dto.setAnimalId(animal.getId());
        return dto;
    }

    @Test
    void aplicarUnProtocoloProgramadoSoloAnadeElAvisoDeFinDeRetiradaSinRepetirElRegistro() {
        AnimalEntity animal = animalEnGranjaNueva();
        ProtocolEventDto creado = protocolos.registrarProtocolo(CLINICA, antibiotico(animal, LocalDate.now().plusDays(3)));
        assertEquals(1, alertRepository.findByClinicaIdOrderByFechaProgramadaDesc(CLINICA).size());

        protocolos.marcarAplicado(CLINICA, creado.getId());

        List<AlertaSistemaEntity> alertas = alertRepository.findByClinicaIdOrderByFechaProgramadaDesc(CLINICA);
        assertEquals(2, alertas.size());
        assertEquals(1, alertas.stream().filter(a -> a.getTipoAlerta() == TipoAlerta.RECORDATORIO_CICLICO).count());
        assertEquals(1, alertas.stream().filter(a -> a.getTipoAlerta() == TipoAlerta.FIN_RETIRADA_MEDICAMENTO).count());
    }

    @Test
    void registrarUnProtocoloConRetiradaGuardaLosAvisosConCrotalYFechaDeFin() {
        AnimalEntity animal = animalEnGranjaNueva();
        protocolos.registrarProtocolo(CLINICA, antibiotico(animal, LocalDate.now()));

        List<AlertaSistemaEntity> alertas = alertRepository.findByClinicaIdOrderByFechaProgramadaDesc(CLINICA);
        assertEquals(2, alertas.size());
        AlertaSistemaEntity retirada = alertas.stream()
                .filter(a -> a.getTipoAlerta() == TipoAlerta.FIN_RETIRADA_MEDICAMENTO).findFirst().orElseThrow();
        assertEquals(LocalDate.now().plusDays(6).atStartOfDay(), retirada.getFechaProgramada());
        assertTrue(retirada.getMensaje().contains("GA-0001"));
    }
}
