package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.model.entity.AvisoClinicoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.CitaClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.repository.AvisoClinicoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.CitaClinicaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** La actividad de demostración de «Mi día» (perfil v) tiene que ser coherente consigo misma. */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:hsqldb:mem:clinic-activity-seed;sql.syntax_pgs=true"})
@ActiveProfiles("v")
class ClinicActivitySeedTest {
    @Autowired private CitaClinicaRepository appointmentRepository;
    @Autowired private AvisoClinicoRepository noticeRepository;
    @Autowired private ClinicActivitySeedInitializer seed;

    @Test
    void losAvisosEnlazadosAUnaCitaReflejanElEstadoDeSuCita() {
        List<CitaClinicaEntity> linked = appointmentRepository.findAll().stream()
                .filter(appointment -> appointment.getAvisoId() != null).toList();
        assertFalse(linked.isEmpty());
        for (CitaClinicaEntity appointment : linked) {
            AvisoClinicoEntity notice = noticeRepository.findById(appointment.getAvisoId()).orElseThrow();
            EstadoAvisoClinico expected = "COMPLETED".equals(appointment.getStatus())
                    ? EstadoAvisoClinico.COMPLETADO : EstadoAvisoClinico.CITA_AGENDADA;
            assertEquals(expected, notice.getEstado(), appointment.getTitle());
        }
    }

    @Test
    void haySuficienteTrabajoParaProbarLaListaConScroll() {
        LocalDate today = LocalDate.now();
        long toAttend = noticeRepository.findAll().stream()
                .filter(notice -> notice.isAbierto() && notice.getEstado() != EstadoAvisoClinico.CITA_AGENDADA
                        && notice.getEstado() != EstadoAvisoClinico.POSPUESTA
                        && !notice.getFechaObjetivo().isAfter(today))
                .count();
        assertTrue(toAttend >= 10, "avisos vencidos y de hoy: " + toAttend);
    }

    @Test
    void sembrarDeNuevoNoDuplicaNada() {
        long appointments = appointmentRepository.count();
        long notices = noticeRepository.count();
        seed.seedActivity();
        assertEquals(appointments, appointmentRepository.count());
        assertEquals(notices, noticeRepository.count());
    }
}
