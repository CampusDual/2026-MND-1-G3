package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.AltaPacienteRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.AltaPropietarioRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.ImportacionPacientesErrorDto;
import com.campusdual.cd2026mnd1g3.api.dto.ImportacionPacientesResultadoDto;
import com.campusdual.cd2026mnd1g3.api.enums.EspecieMascota;
import com.campusdual.cd2026mnd1g3.api.enums.EstadoEsterilizacion;
import com.campusdual.cd2026mnd1g3.api.enums.SexoMascota;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaCsvService;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaPacienteService;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PropietarioClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ImportacionCsvValidationException;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PropietarioClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.specification.PacienteClinicaSpecifications;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class ClinicaCsvServiceImpl implements ClinicaCsvService {
    private static final DateTimeFormatter SPANISH_DATE =
            DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter ISO_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private static final List<String> HEADERS = List.of(
            "tutor_nombre", "tutor_apellidos", "telefono", "email",
            "mascota", "especie", "raza", "sexo", "nacimiento", "microchip");
    private static final Set<String> REQUIRED_HEADERS =
            Set.of("tutor_nombre", "tutor_apellidos", "telefono", "mascota");
    private static final CSVFormat EXPORT_FORMAT = CSVFormat.DEFAULT.builder()
            .setDelimiter(';')
            .setRecordSeparator("\r\n")
            .get();

    private final ClinicaPacienteService patientService;
    private final PacienteClinicaRepository patientRepository;
    private final PropietarioClinicaRepository ownerRepository;
    private final Validator validator;
    private final TransactionTemplate rowTransaction;

    public ClinicaCsvServiceImpl(
            ClinicaPacienteService patientService,
            PacienteClinicaRepository patientRepository,
            PropietarioClinicaRepository ownerRepository,
            Validator validator,
            PlatformTransactionManager transactionManager) {
        this.patientService = patientService;
        this.patientRepository = patientRepository;
        this.ownerRepository = ownerRepository;
        this.validator = validator;
        this.rowTransaction = new TransactionTemplate(transactionManager);
        this.rowTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Importa mascotas con una transacción independiente por fila válida. */
    @Override
    public ImportacionPacientesResultadoDto importarPacientes(Long clinicaId, byte[] csvContent) {
        String csv = decode(csvContent);
        if (csv.isBlank()) {
            throw new ImportacionCsvValidationException("El archivo CSV está vacío.");
        }
        char delimiter = detectDelimiter(csv);
        List<ImportacionPacientesErrorDto> errors = new ArrayList<>();
        int pets = 0;
        int owners = 0;
        int rows = 0;
        try (CSVParser parser = CSVFormat.DEFAULT.builder()
                .setDelimiter(delimiter)
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .get()
                .parse(new StringReader(csv))) {
            Map<String, Integer> columns = normalizeHeaders(parser.getHeaderNames());
            validateHeaders(columns);
            for (CSVRecord record : parser) {
                rows++;
                int line = physicalLineAt(csv, record.getCharacterPosition());
                try {
                    ImportRow row = readRow(record, columns);
                    RowResult result = rowTransaction.execute(
                            status -> importRow(clinicaId, row));
                    if (result == null) {
                        throw new IllegalStateException("La transacción de importación no devolvió resultado.");
                    }
                    if (result.skippedMessage() != null) {
                        errors.add(new ImportacionPacientesErrorDto(line, result.skippedMessage()));
                    } else {
                        pets++;
                        owners += result.ownerCreated() ? 1 : 0;
                    }
                } catch (IllegalArgumentException | ConstraintViolationException
                         | DataIntegrityViolationException exception) {
                    errors.add(new ImportacionPacientesErrorDto(line, validationMessage(exception)));
                }
            }
        } catch (IOException | IllegalArgumentException exception) {
            throw new ImportacionCsvValidationException(
                    "No se pudo leer el CSV. Comprueba el separador, las comillas y las cabeceras.",
                    exception);
        }
        if (rows == 0) {
            throw new ImportacionCsvValidationException("El CSV no contiene filas para importar.");
        }
        return new ImportacionPacientesResultadoDto(pets, owners, List.copyOf(errors));
    }

    /** Exporta los pacientes no borrados de la clínica en formato CSV compatible con Excel. */
    @Override
    public byte[] exportarPacientes(Long clinicaId) {
        try (StringWriter writer = new StringWriter();
             CSVPrinter printer = new CSVPrinter(writer, EXPORT_FORMAT)) {
            printer.printRecord(HEADERS);
            for (PacienteClinicaEntity patient :
                    patientRepository.findByClinicaIdAndDeletedFalseOrderByIdAsc(clinicaId)) {
                PropietarioClinicaEntity owner = patient.getPropietario();
                printer.printRecord(
                        excelSafe(owner.getNombre()),
                        excelSafe(owner.getApellidos()),
                        excelSafe(owner.getTelefono()),
                        excelSafe(owner.getEmail()),
                        excelSafe(patient.getNombre()),
                        excelSafe(speciesLabel(patient.getEspecie())),
                        excelSafe(patient.getRaza()),
                        excelSafe(sexLabel(patient.getSexo())),
                        patient.getFechaNacimiento() == null
                                ? "" : SPANISH_DATE.format(patient.getFechaNacimiento()),
                        excelSafe(patient.getMicrochip()));
            }
            String content = "\uFEFF" + writer;
            return content.getBytes(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("No se pudo generar el CSV de pacientes.", exception);
        }
    }

    private RowResult importRow(Long clinicaId, ImportRow row) {
        validateBean(row.ownerRequest());
        LocalDate birthDate = parseDate(row.birthDate());
        if (birthDate != null && birthDate.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha de nacimiento no puede ser futura.");
        }
        if (row.microchip() != null) {
            if (!row.microchip().matches("[0-9]{15}")) {
                throw new IllegalArgumentException("El microchip debe tener exactamente 15 dígitos.");
            }
            if (patientRepository.findByClinicaIdAndMicrochip(clinicaId, row.microchip()).isPresent()) {
                return RowResult.skipped("microchip ya existe");
            }
        }

        PropietarioClinicaEntity owner = findOwnerByNormalizedPhone(clinicaId, row.phone());
        if (owner != null && row.microchip() == null
                && patientRepository.existsByClinicaIdAndPropietarioIdAndNombreNormalizadoAndDeletedFalse(
                        clinicaId, owner.getId(),
                        PacienteClinicaSpecifications.normalize(row.petName()))) {
            return RowResult.skipped("mascota con ese nombre ya existe para el tutor");
        }

        AltaPacienteRequestDto request = new AltaPacienteRequestDto(
                owner == null ? null : owner.getId(),
                owner == null ? row.ownerRequest() : null,
                row.petName(),
                species(row.species()),
                blankToNull(row.breed()),
                row.microchip(),
                row.microchip() == null,
                birthDate,
                birthDate == null,
                birthDate == null ? 0 : null,
                null,
                sex(row.sex()),
                EstadoEsterilizacion.DESCONOCIDO,
                null,
                false,
                null,
                false,
                false,
                null,
                null);
        validateBean(request);
        patientService.altaPaciente(clinicaId, request);
        return RowResult.imported(owner == null);
    }

    private ImportRow readRow(CSVRecord record, Map<String, Integer> columns) {
        if (record.size() > columns.size()) {
            throw new IllegalArgumentException("la fila contiene más columnas que la cabecera");
        }
        String ownerName = field(record, columns, "tutor_nombre");
        String ownerSurname = field(record, columns, "tutor_apellidos");
        String phone = field(record, columns, "telefono").replaceAll("\\s+", "");
        String petName = field(record, columns, "mascota");
        if (ownerName.isBlank()) throw new IllegalArgumentException("falta tutor_nombre");
        if (ownerSurname.isBlank()) throw new IllegalArgumentException("falta tutor_apellidos");
        if (!phone.matches("\\+?[0-9]{9,15}")) {
            throw new IllegalArgumentException("telefono debe tener entre 9 y 15 dígitos (con + opcional)");
        }
        if (petName.isBlank()) throw new IllegalArgumentException("falta mascota");

        String email = blankToNull(field(record, columns, "email"));
        AltaPropietarioRequestDto ownerRequest = new AltaPropietarioRequestDto(
                ownerName, ownerSurname, null, phone, email);
        return new ImportRow(
                ownerRequest,
                phone,
                petName,
                field(record, columns, "especie"),
                field(record, columns, "raza"),
                field(record, columns, "sexo"),
                field(record, columns, "nacimiento"),
                blankToNull(field(record, columns, "microchip")));
    }

    private PropietarioClinicaEntity findOwnerByNormalizedPhone(Long clinicaId, String phone) {
        String normalizedPhone = normalizePhone(phone);
        return ownerRepository.findByClinicaIdAndActivoTrue(clinicaId).stream()
                .filter(owner -> normalizePhone(owner.getTelefono()).equals(normalizedPhone))
                .findFirst()
                .orElse(null);
    }

    private void validateBean(Object value) {
        Set<ConstraintViolation<Object>> violations = validator.validate(value);
        if (!violations.isEmpty()) {
            String message = violations.iterator().next().getMessage();
            throw new IllegalArgumentException(message);
        }
    }

    private Map<String, Integer> normalizeHeaders(List<String> headers) {
        Map<String, Integer> columns = new HashMap<>();
        for (int index = 0; index < headers.size(); index++) {
            String header = normalizeHeader(headers.get(index));
            if (columns.putIfAbsent(header, index) != null) {
                throw new ImportacionCsvValidationException("Hay cabeceras CSV duplicadas.");
            }
        }
        return columns;
    }

    private void validateHeaders(Map<String, Integer> columns) {
        List<String> missing = REQUIRED_HEADERS.stream()
                .filter(header -> !columns.containsKey(normalizeHeader(header)))
                .sorted()
                .toList();
        if (!missing.isEmpty()) {
            throw new ImportacionCsvValidationException(
                    "Faltan columnas obligatorias: " + String.join(", ", missing) + ".");
        }
    }

    private String field(CSVRecord record, Map<String, Integer> columns, String name) {
        Integer index = columns.get(normalizeHeader(name));
        if (index == null || index >= record.size()) return "";
        return unescapeExcel(record.get(index)).trim();
    }

    private String decode(byte[] content) {
        if (content == null || content.length == 0) {
            throw new ImportacionCsvValidationException("El archivo CSV está vacío.");
        }
        try {
            String decoded = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content))
                    .toString();
            return stripBom(decoded);
        } catch (CharacterCodingException exception) {
            return stripBom(new String(content, java.nio.charset.Charset.forName("windows-1252")));
        }
    }

    private char detectDelimiter(String csv) {
        int firstLineEnd = csv.indexOf('\n');
        String firstLine = firstLineEnd < 0 ? csv : csv.substring(0, firstLineEnd);
        boolean quoted = false;
        int semicolons = 0;
        int commas = 0;
        for (int index = 0; index < firstLine.length(); index++) {
            char current = firstLine.charAt(index);
            if (current == '"') {
                if (quoted && index + 1 < firstLine.length() && firstLine.charAt(index + 1) == '"') {
                    index++;
                } else {
                    quoted = !quoted;
                }
            } else if (!quoted && current == ';') {
                semicolons++;
            } else if (!quoted && current == ',') {
                commas++;
            }
        }
        if (semicolons == 0 && commas == 0) {
            throw new ImportacionCsvValidationException("No se detectó separador CSV ';' o ','.");
        }
        return semicolons >= commas ? ';' : ',';
    }

    private LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) return null;
        for (DateTimeFormatter formatter : List.of(SPANISH_DATE, ISO_DATE)) {
            try {
                return LocalDate.parse(value.trim(), formatter);
            } catch (DateTimeParseException ignored) {
                // Prueba el formato permitido siguiente.
            }
        }
        throw new IllegalArgumentException("nacimiento debe ser una fecha válida dd/MM/yyyy o yyyy-MM-dd");
    }

    private EspecieMascota species(String value) {
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "PERRO" -> EspecieMascota.PERRO;
            case "GATO" -> EspecieMascota.GATO;
            case "PAJARO", "PÁJARO" -> EspecieMascota.PAJARO;
            case "OTRO" -> EspecieMascota.OTRO;
            default -> EspecieMascota.OTRO;
        };
    }

    private SexoMascota sex(String value) {
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "" -> SexoMascota.DESCONOCIDO;
            case "H", "HEMBRA", "F" -> SexoMascota.HEMBRA;
            case "M", "MACHO" -> SexoMascota.MACHO;
            default -> throw new IllegalArgumentException("sexo debe ser H, Hembra, F, M o Macho");
        };
    }

    private String speciesLabel(EspecieMascota value) {
        return switch (value) {
            case PERRO -> "Perro";
            case GATO -> "Gato";
            case PAJARO -> "Pájaro";
            case OTRO -> "Otro";
        };
    }

    private String sexLabel(SexoMascota value) {
        return switch (value) {
            case MACHO -> "M";
            case HEMBRA -> "H";
            case DESCONOCIDO -> "";
        };
    }

    private String excelSafe(String value) {
        if (value == null || value.isEmpty()) return "";
        char first = value.charAt(0);
        return first == '=' || first == '+' || first == '-' || first == '@'
                || first == '\t' || first == '\r' || first == '\n'
                ? "'" + value : value;
    }

    private String unescapeExcel(String value) {
        if (value != null && value.length() > 1 && value.charAt(0) == '\'') {
            char next = value.charAt(1);
            if (next == '=' || next == '+' || next == '-' || next == '@'
                    || next == '\t' || next == '\r' || next == '\n') {
                return value.substring(1);
            }
        }
        return value == null ? "" : value;
    }

    private String normalizeHeader(String value) {
        return value.replaceAll("[\\s_]+", "").toLowerCase(Locale.ROOT);
    }

    private int physicalLineAt(String csv, long characterPosition) {
        int line = 1;
        int end = (int) Math.min(characterPosition, csv.length());
        for (int index = 0; index < end; index++) {
            if (csv.charAt(index) == '\n') line++;
        }
        return line;
    }

    private String normalizePhone(String value) {
        return value == null ? "" : value.replaceAll("\\s+", "");
    }

    private String stripBom(String value) {
        return value.startsWith("\uFEFF") ? value.substring(1) : value;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String validationMessage(RuntimeException exception) {
        if (exception instanceof ConstraintViolationException violations
                && !violations.getConstraintViolations().isEmpty()) {
            return violations.getConstraintViolations().iterator().next().getMessage();
        }
        if (exception instanceof DataIntegrityViolationException) {
            return "La fila contiene datos duplicados o incompatibles.";
        }
        return exception.getMessage() == null || exception.getMessage().isBlank()
                ? "fila no válida" : exception.getMessage();
    }

    private record ImportRow(
            AltaPropietarioRequestDto ownerRequest,
            String phone,
            String petName,
            String species,
            String breed,
            String sex,
            String birthDate,
            String microchip) {}

    private record RowResult(boolean ownerCreated, String skippedMessage) {
        private static RowResult imported(boolean ownerCreated) {
            return new RowResult(ownerCreated, null);
        }

        private static RowResult skipped(String message) {
            return new RowResult(false, message);
        }
    }
}
