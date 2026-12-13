package com.campusdual.cd2026mnd1g3.model.specification;

import com.campusdual.cd2026mnd1g3.api.enums.CategoriaAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoAvisoClinico;
import com.campusdual.cd2026mnd1g3.api.enums.VistaAviso;
import com.campusdual.cd2026mnd1g3.model.entity.AvisoClinicoEntity;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class AvisoClinicoSpecifications {
    private AvisoClinicoSpecifications() {
    }

    /**
     * Avisos de una vista de la cola de trabajo. Los vencidos, de hoy y próximos no incluyen los que ya
     * tienen cita: esos están atendidos y esperan a la visita.
     */
    public static Specification<AvisoClinicoEntity> vista(Long clinicaId, VistaAviso vista) {
        LocalDate hoy = LocalDate.now();
        return (root, query, builder) -> {
            List<Predicate> all = new ArrayList<>();
            all.add(builder.equal(root.get("clinicaId"), clinicaId));
            all.add(builder.isTrue(root.get("activo")));
            all.add(builder.isFalse(root.get("deleted")));
            all.add(builder.isFalse(root.join("paciente").get("deleted")));
            var fecha = root.<LocalDate>get("fechaObjetivo");
            var estado = root.<EstadoAvisoClinico>get("estado");
            var alertStatus = root.<String>get("alertStatus");
            if (vista == VistaAviso.ARCHIVO) {
                all.add(builder.notEqual(alertStatus, "ACTIVE"));
                return builder.and(all.toArray(Predicate[]::new));
            }
            all.add(builder.equal(alertStatus, "ACTIVE"));
            if (vista == VistaAviso.ABIERTOS) {
                return builder.and(all.toArray(Predicate[]::new));
            }
            if (vista == VistaAviso.CON_CITA) {
                all.add(builder.equal(estado, EstadoAvisoClinico.CITA_AGENDADA));
                return builder.and(all.toArray(Predicate[]::new));
            }
            all.add(builder.notEqual(estado, EstadoAvisoClinico.CITA_AGENDADA));
            switch (vista) {
                case VENCIDOS -> all.add(builder.lessThan(fecha, hoy));
                case HOY -> all.add(builder.equal(fecha, hoy));
                case SEMANA -> {
                    all.add(builder.greaterThan(fecha, hoy));
                    all.add(builder.lessThanOrEqualTo(fecha, hoy.plusDays(7)));
                }
                default -> all.add(builder.greaterThan(fecha, hoy.plusDays(7)));
            }
            return builder.and(all.toArray(Predicate[]::new));
        };
    }

    public static Specification<AvisoClinicoEntity> paciente(Long pacienteId) {
        if (pacienteId == null) {
            return Specification.unrestricted();
        }
        return (root, query, builder) -> builder.equal(root.get("paciente").get("id"), pacienteId);
    }

    public static Specification<AvisoClinicoEntity> categoria(CategoriaAvisoClinico categoria) {
        if (categoria == null) {
            return Specification.unrestricted();
        }
        return (root, query, builder) -> builder.equal(root.get("categoria"), categoria);
    }

    /** Mascota, tutor, teléfono o título del aviso. */
    public static Specification<AvisoClinicoEntity> search(String value) {
        if (value == null || value.isBlank()) {
            return Specification.unrestricted();
        }
        String text = "%" + PacienteClinicaSpecifications.escapeLike(
                PacienteClinicaSpecifications.normalize(value)) + "%";
        String phone = "%" + PacienteClinicaSpecifications.escapeLike(value.trim()) + "%";
        String title = "%" + PacienteClinicaSpecifications.escapeLike(
                value.trim().toLowerCase(Locale.ROOT)) + "%";
        return (root, query, builder) -> {
            Join<?, ?> patient = root.join("paciente");
            Join<?, ?> owner = root.join("propietario");
            return builder.or(
                    builder.like(patient.get("nombreNormalizado"), text, '\\'),
                    builder.like(owner.get("nombreNormalizado"), text, '\\'),
                    builder.like(owner.get("telefono"), phone, '\\'),
                    builder.like(builder.lower(root.get("titulo")), title, '\\'));
        };
    }

    /** Trae mascota y tutor en la misma consulta para no lanzar dos por aviso al montar la lista. */
    public static Specification<AvisoClinicoEntity> fetchPatientAndOwner() {
        return (root, query, builder) -> {
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class) {
                root.fetch("paciente");
                root.fetch("propietario");
            }
            return builder.conjunction();
        };
    }
}
