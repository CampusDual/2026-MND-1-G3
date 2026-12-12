package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.AltaPacienteRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.AltaPropietarioRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.ImportResultDto;
import com.campusdual.cd2026mnd1g3.api.enums.EspecieMascota;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoEsterilizacion;
import com.campusdual.cd2026mnd1g3.api.enums.SexoMascota;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaPacienteService;
import com.campusdual.cd2026mnd1g3.api.service.PatientCsvService;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PropietarioClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PropietarioClinicaRepository;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** CSV de tutores y mascotas. La importación pasa por el mismo alta que el formulario. */
@Service
public class PatientCsvServiceImpl implements PatientCsvService {
    private static final List<String> COLUMNS = List.of("tutor_nombre", "tutor_apellidos", "telefono", "email",
            "mascota", "especie", "raza", "sexo", "nacimiento", "edad_anos", "microchip", "dni", "peso",
            "esterilizado", "alergias", "manejo_especial", "patologia_cronica", "nota");
    private static final DateTimeFormatter SPANISH = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    private final ClinicaPacienteService patientService;
    private final PacienteClinicaRepository patients;
    private final PropietarioClinicaRepository owners;
    private final Validator validator;

    public PatientCsvServiceImpl(ClinicaPacienteService patientService, PacienteClinicaRepository patients,
            PropietarioClinicaRepository owners, Validator validator) {
        this.patientService = patientService;
        this.patients = patients;
        this.owners = owners;
        this.validator = validator;
    }

    @Override
    @Transactional(readOnly = true)
    public String exportPatients(Long clinicId) {
        StringBuilder csv = new StringBuilder("\uFEFF").append(Csv.line(COLUMNS));
        for (PacienteClinicaEntity pet : patients.findByClinicaIdAndActivoTrueAndDeletedFalseOrderByNombreAsc(clinicId)) {
            PropietarioClinicaEntity owner = pet.getPropietario();
            csv.append(Csv.line(Arrays.asList(owner.getNombre(), owner.getApellidos(), owner.getTelefono(),
                    owner.getEmail(), pet.getNombre(), speciesLabel(pet.getEspecie()), pet.getRaza(),
                    pet.getSexo() == SexoMascota.MACHO ? "M" : pet.getSexo() == SexoMascota.HEMBRA ? "H" : "",
                    pet.getFechaNacimiento() == null ? "" : SPANISH.format(pet.getFechaNacimiento()),
                    pet.getEdadAproxAnos() == null ? "" : pet.getEdadAproxAnos().toString(),
                    pet.getMicrochip(), owner.getDniNif(),
                    pet.getPesoInicial() == null ? "" : pet.getPesoInicial().toString(),
                    pet.getEsterilizado() == EstadoEsterilizacion.SI ? "si"
                            : pet.getEsterilizado() == EstadoEsterilizacion.NO ? "no" : "",
                    yes(pet.isAlergias()), yes(pet.isManejoNervioso()), yes(pet.isPatologiaCronica()),
                    pet.getNotaBanderas())));
        }
        return csv.toString();
    }

    // Sin @Transactional a propósito: cada alta se confirma o se descarta por separado.
    @Override
    public ImportResultDto importPatients(Long clinicId, byte[] file) {
        List<List<String>> rows = Csv.parse(Csv.decode(file));
        if (rows.size() < 2) throw new IllegalArgumentException("El archivo no tiene filas");
        List<String> header = rows.get(0).stream().map(String::toLowerCase).toList();
        if (!header.containsAll(List.of("tutor_nombre", "tutor_apellidos", "telefono", "mascota"))) {
            throw new IllegalArgumentException("Faltan columnas: tutor_nombre, tutor_apellidos, telefono, mascota");
        }
        int pets = 0;
        int newOwners = 0;
        List<String> errors = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> cells = rows.get(i);
            if (cells.stream().allMatch(String::isEmpty)) continue;
            Map<String, String> row = new HashMap<>();
            for (int c = 0; c < Math.min(header.size(), cells.size()); c++) row.put(header.get(c), cells.get(c));
            try {
                if (importRow(clinicId, row)) newOwners++;
                pets++;
            } catch (IllegalArgumentException exception) {
                errors.add("fila " + (i + 1) + ": " + exception.getMessage());
            } catch (RuntimeException exception) {
                errors.add("fila " + (i + 1) + ": no se pudo guardar");
            }
        }
        return new ImportResultDto(pets, newOwners, errors);
    }

    /** Da de alta una fila; devuelve true si además creó el tutor. */
    private boolean importRow(Long clinicId, Map<String, String> row) {
        String name = row.getOrDefault("mascota", "");
        String phone = row.getOrDefault("telefono", "").replaceAll("[\\s-]", "");
        if (phone.matches("[6-9]\\d{8}")) phone = "+34" + phone;
        Optional<PropietarioClinicaEntity> existing = owners.findByClinicaIdAndTelefonoAndActivoTrue(clinicId, phone);
        String microchip = row.getOrDefault("microchip", "").replaceAll("\\s", "");
        if (!microchip.isEmpty() && !microchip.matches("\\d{15}")) {
            throw new IllegalArgumentException("el microchip debe tener 15 dígitos");
        }
        LocalDate birthDate = date(row.getOrDefault("nacimiento", ""));
        String years = row.getOrDefault("edad_anos", "");
        Integer age = birthDate == null && years.matches("\\d{1,2}") ? Integer.valueOf(years) : null;
        AltaPropietarioRequestDto newOwner = existing.isPresent() ? null : new AltaPropietarioRequestDto(
                row.get("tutor_nombre"), row.get("tutor_apellidos"), blankToNull(row.get("dni")), phone, blankToNull(row.get("email")));
        AltaPacienteRequestDto request = new AltaPacienteRequestDto(
                existing.map(PropietarioClinicaEntity::getId).orElse(null), newOwner, name,
                species(row.getOrDefault("especie", "")), blankToNull(row.get("raza")), blankToNull(microchip),
                microchip.isEmpty(), birthDate, age != null, age, null, sex(row.getOrDefault("sexo", "")),
                sterilization(row.getOrDefault("esterilizado", "")), weight(row.getOrDefault("peso", "")),
                isYes(row.get("alergias")), isYes(row.get("manejo_especial")), isYes(row.get("patologia_cronica")),
                blankToNull(row.get("nota")));
        Set<ConstraintViolation<AltaPacienteRequestDto>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.iterator().next().getPropertyPath() + " no válido");
        }
        patientService.altaPaciente(clinicId, request);
        return existing.isEmpty();
    }

    private static LocalDate date(String value) {
        if (value.isEmpty()) return null;
        try {
            LocalDate date = value.contains("/") ? LocalDate.parse(value, SPANISH) : LocalDate.parse(value);
            if (date.isAfter(LocalDate.now())) throw new IllegalArgumentException("la fecha de nacimiento es futura");
            return date;
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("fecha no válida: " + value);
        }
    }

    private static SexoMascota sex(String value) {
        return switch (value.toUpperCase()) {
            case "M", "MACHO" -> SexoMascota.MACHO;
            case "H", "F", "HEMBRA" -> SexoMascota.HEMBRA;
            case "" -> SexoMascota.DESCONOCIDO;
            default -> throw new IllegalArgumentException("sexo no válido: " + value);
        };
    }

    private static EspecieMascota species(String value) {
        return switch (value.toLowerCase()) {
            case "perro" -> EspecieMascota.PERRO;
            case "gato" -> EspecieMascota.GATO;
            case "pájaro", "pajaro" -> EspecieMascota.PAJARO;
            default -> EspecieMascota.OTRO;
        };
    }

    private static String speciesLabel(EspecieMascota species) {
        return switch (species) {
            case PERRO -> "Perro";
            case GATO -> "Gato";
            case PAJARO -> "Pájaro";
            case OTRO -> "Otro";
        };
    }

    private static String yes(boolean value) {
        return value ? "si" : "";
    }

    private static boolean isYes(String value) {
        return value != null && (value.equalsIgnoreCase("si") || value.equalsIgnoreCase("sí"));
    }

    private static EstadoEsterilizacion sterilization(String value) {
        if (value.isEmpty()) return EstadoEsterilizacion.DESCONOCIDO;
        return isYes(value) ? EstadoEsterilizacion.SI : EstadoEsterilizacion.NO;
    }

    private static Double weight(String value) {
        if (value.isEmpty()) return null;
        try {
            return Double.valueOf(value.replace(',', '.'));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("peso no válido: " + value);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
