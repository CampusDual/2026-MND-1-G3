package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.enums.CategoriaAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.model.entity.AvisoClinicoEntity;
import com.campusdual.cd2026mnd1g3.model.entity.CitaClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.repository.AvisoClinicoRepository;
import com.campusdual.cd2026mnd1g3.model.repository.CitaClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.Map;

/**
 * Actividad de demostración para «Mi día»: citas de ayer, hoy y mañana y avisos en todos sus estados,
 * siempre relativos a la fecha de arranque. Solo en el perfil {@code v} (base en memoria) y solo si la
 * clínica no tiene todavía citas ni avisos, así que nunca toca una base persistente con datos reales.
 */
@Component
@Profile("v")
public class ClinicActivitySeedInitializer {
    private static final long CLINIC = 1L;
    private static final String USER = "admin";
    private final PacienteClinicaRepository patientRepository;
    private final CitaClinicaRepository appointmentRepository;
    private final AvisoClinicoRepository noticeRepository;

    public ClinicActivitySeedInitializer(
            PacienteClinicaRepository patientRepository,
            CitaClinicaRepository appointmentRepository,
            AvisoClinicoRepository noticeRepository) {
        this.patientRepository = patientRepository;
        this.appointmentRepository = appointmentRepository;
        this.noticeRepository = noticeRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seedActivity() {
        if (appointmentRepository.count() > 0 || noticeRepository.count() > 0) return;
        Map<String, PacienteClinicaEntity> pets = new HashMap<>();
        patientRepository.findAll().stream()
                .filter(pet -> pet.getClinicaId().equals(CLINIC) && pet.isActivo() && !pet.isDeleted())
                .forEach(pet -> pets.putIfAbsent(pet.getNombre(), pet));
        if (!pets.keySet().containsAll(java.util.List.of("Kira", "Bigotes", "Nube", "Simba", "Rocky", "Thor",
                "Kiko", "Pipo", "Tambor", "Manchas", "Toby", "Canela"))) return;

        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();

        // Avisos atrasados y de hoy: lo que la recepción tiene que llamar. Kira y Bigotes son del mismo tutor.
        notice(pets.get("Bigotes"), CategoriaAvisoClinico.VACUNACION, "Refuerzo antirrábico", today.minusDays(9),
                EstadoAvisoClinico.PENDIENTE, 0, now);
        notice(pets.get("Kira"), CategoriaAvisoClinico.TRATAMIENTO, "Desparasitación interna", today.minusDays(9),
                EstadoAvisoClinico.PENDIENTE, 0, now);
        notice(pets.get("Rocky"), CategoriaAvisoClinico.REVISION, "Revisión de la piel", today.minusDays(7),
                EstadoAvisoClinico.INTENTADO, 1, now);
        notice(pets.get("Thor"), CategoriaAvisoClinico.REVISION, "Revisión de cadera", today.minusDays(6),
                EstadoAvisoClinico.PENDIENTE, 0, now);
        notice(pets.get("Nube"), CategoriaAvisoClinico.VACUNACION, "Refuerzo trivalente felina", today.minusDays(5),
                EstadoAvisoClinico.INTENTADO, 2, now);
        notice(pets.get("Simba"), CategoriaAvisoClinico.REVISION, "Test de leucemia felina", today.minusDays(4),
                EstadoAvisoClinico.CONTACTADO, 1, now);
        notice(pets.get("Toby"), CategoriaAvisoClinico.REVISION, "Control de peso", today.minusDays(3),
                EstadoAvisoClinico.PENDIENTE, 0, now);
        notice(pets.get("Canela"), CategoriaAvisoClinico.REVISION, "Revisión dental", today.minusDays(2),
                EstadoAvisoClinico.PENDIENTE, 0, now);
        notice(pets.get("Tambor"), CategoriaAvisoClinico.REVISION, "Revisión de dientes", today.minusDays(1),
                EstadoAvisoClinico.PENDIENTE, 0, now);
        notice(pets.get("Kiko"), CategoriaAvisoClinico.REVISION, "Revisión de plumaje", today,
                EstadoAvisoClinico.PENDIENTE, 0, now);
        notice(pets.get("Pipo"), CategoriaAvisoClinico.TRATAMIENTO, "Control postoperatorio", today,
                EstadoAvisoClinico.PENDIENTE, 0, now);
        notice(pets.get("Manchas"), CategoriaAvisoClinico.REVISION, "Control de uñas y peso", today,
                EstadoAvisoClinico.PENDIENTE, 0, now);
        notice(pets.get("Kira"), CategoriaAvisoClinico.ESTACIONAL, "Antiparasitario de invierno", today,
                EstadoAvisoClinico.PENDIENTE, 0, now);
        // Otros estados: próximo, pospuesto y ya cerrado (archivo).
        notice(pets.get("Tambor"), CategoriaAvisoClinico.ESTACIONAL, "Revisión anual", today.plusDays(4),
                EstadoAvisoClinico.PENDIENTE, 0, now);
        notice(pets.get("Nube"), CategoriaAvisoClinico.REVISION, "Control de peso", today.plusDays(5),
                EstadoAvisoClinico.POSPUESTA, 1, now);
        notice(pets.get("Rocky"), CategoriaAvisoClinico.VACUNACION, "Vacuna polivalente", today.minusDays(20),
                EstadoAvisoClinico.COMPLETADO, 1, now);

        // Citas de hoy. Las que ya terminaron salen completadas, salvo la primera, que queda sin cerrar.
        appointment(pets.get("Canela"), today, "08:30", "Vacunación polivalente", true, null, now);
        appointment(pets.get("Toby"), today, "09:00", "Revisión de oídos", false, null, now);
        appointment(pets.get("Nube"), today, "09:30", "Analítica de sangre", false, null, now);
        AvisoClinicoEntity dietNotice = notice(pets.get("Bigotes"), CategoriaAvisoClinico.REVISION,
                "Control de la dieta", today.minusDays(3), EstadoAvisoClinico.CITA_AGENDADA, 1, now);
        CitaClinicaEntity diet = appointment(pets.get("Bigotes"), today, "10:15", "Control de la dieta",
                false, dietNotice.getId(), now);
        if ("COMPLETED".equals(diet.getStatus())) { // el aviso se cierra con su cita, como hace el servicio
            dietNotice.aplicarEstado(EstadoAvisoClinico.COMPLETADO, null, null);
            noticeRepository.save(dietNotice);
        }
        appointment(pets.get("Thor"), today, "11:00", "Limpieza dental", false, null, now);
        appointment(pets.get("Kira"), today, "12:30", "Revisión anual", false, null, now);
        appointment(pets.get("Simba"), today, "17:00", "Revisión de pelaje", false, null, now);
        // Mañana.
        appointment(pets.get("Manchas"), today.plusDays(1), "09:30", "Corte de uñas", false, null, now);
        appointment(pets.get("Kiko"), today.plusDays(1), "11:00", "Recorte de uñas y pico", false, null, now);
        // Ayer: una cita que nadie cerró y cuyo aviso espera su resultado.
        AvisoClinicoEntity moultNotice = notice(pets.get("Pipo"), CategoriaAvisoClinico.REVISION,
                "Revisión tras la muda", today.minusDays(2), EstadoAvisoClinico.CITA_AGENDADA, 1, now);
        appointment(pets.get("Pipo"), today.minusDays(1), "18:00", "Revisión tras la muda", true,
                moultNotice.getId(), now);
    }

    private AvisoClinicoEntity notice(PacienteClinicaEntity pet, CategoriaAvisoClinico category, String title,
            LocalDate target, EstadoAvisoClinico state, int attempts, LocalDateTime now) {
        AvisoClinicoEntity notice = new AvisoClinicoEntity();
        notice.setClinicaId(CLINIC);
        notice.setPaciente(pet);
        notice.setPropietario(pet.getPropietario());
        notice.setCategoria(category);
        notice.setTitulo(title);
        notice.setFechaObjetivo(target);
        notice.setIntentos(attempts);
        if (attempts > 0) {
            notice.setUltimoIntento(now.minusDays(1));
            notice.setUltimoUsuario(USER);
        }
        notice.aplicarEstado(state, null, null);
        return noticeRepository.save(notice);
    }

    private CitaClinicaEntity appointment(PacienteClinicaEntity pet, LocalDate day, String time, String title,
            boolean keepOpen, Long noticeId, LocalDateTime now) {
        CitaClinicaEntity appointment = new CitaClinicaEntity();
        appointment.setClinicId(CLINIC);
        appointment.setPatient(pet);
        appointment.setTitle(title);
        LocalDateTime start = day.atTime(LocalTime.parse(time));
        appointment.setStartsAt(start);
        appointment.setEndsAt(start.plusMinutes(30));
        appointment.setStatus(!keepOpen && start.plusMinutes(30).isBefore(now) ? "COMPLETED" : "SCHEDULED");
        appointment.setAvisoId(noticeId);
        return appointmentRepository.save(appointment);
    }
}
