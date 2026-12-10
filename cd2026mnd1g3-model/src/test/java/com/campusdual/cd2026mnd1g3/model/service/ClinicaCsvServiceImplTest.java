package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.AltaPacienteRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.AltaPacienteResponseDto;
import com.campusdual.cd2026mnd1g3.api.dto.ImportacionPacientesResultadoDto;
import com.campusdual.cd2026mnd1g3.api.service.ClinicaPacienteService;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PropietarioClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.exception.ImportacionCsvValidationException;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PropietarioClinicaRepository;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.hibernate.validator.messageinterpolation.ParameterMessageInterpolator;
import org.junit.jupiter.api.AfterEach;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.charset.Charset;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ClinicaCsvServiceImplTest {
    private static final long CLINIC_ID = 17L;
    private final ClinicaPacienteService patientService = mock(ClinicaPacienteService.class);
    private final PacienteClinicaRepository patientRepository = mock(PacienteClinicaRepository.class);
    private final PropietarioClinicaRepository ownerRepository = mock(PropietarioClinicaRepository.class);
    private final List<PropietarioClinicaEntity> owners = new ArrayList<>();
    private final List<PacienteClinicaEntity> patients = new ArrayList<>();
    private final AtomicLong ownerIds = new AtomicLong();
    private final AtomicLong patientIds = new AtomicLong();
    private ValidatorFactory validatorFactory;
    private Validator validator;
    private ClinicaCsvServiceImpl service;

    @BeforeEach
    void setUp() {
        validatorFactory = Validation.byDefaultProvider().configure()
                .messageInterpolator(new ParameterMessageInterpolator())
                .buildValidatorFactory();
        validator = validatorFactory.getValidator();
        service = new ClinicaCsvServiceImpl(
                patientService, patientRepository, ownerRepository, validator, new NoopTransactionManager());
        when(ownerRepository.findByClinicaIdAndActivoTrue(CLINIC_ID))
                .thenAnswer(invocation -> List.copyOf(owners));
        when(patientRepository.findByClinicaIdAndMicrochip(anyLong(), any()))
                .thenAnswer(invocation -> patients.stream()
                        .filter(patient -> patient.getClinicaId().equals(invocation.getArgument(0)))
                        .filter(patient -> patient.getMicrochip() != null
                                && patient.getMicrochip().equals(invocation.getArgument(1)))
                        .findFirst());
        when(patientRepository.existsByClinicaIdAndPropietarioIdAndNombreNormalizadoAndDeletedFalse(
                anyLong(), anyLong(), any()))
                .thenAnswer(invocation -> patients.stream()
                        .anyMatch(patient -> patient.getClinicaId().equals(invocation.getArgument(0))
                                && patient.getPropietario().getId().equals(invocation.getArgument(1))
                                && patient.getNombreNormalizado().equals(invocation.getArgument(2))));
        when(patientRepository.findByClinicaIdAndDeletedFalseOrderByIdAsc(CLINIC_ID))
                .thenAnswer(invocation -> List.copyOf(patients));
        when(patientService.altaPaciente(anyLong(), any(AltaPacienteRequestDto.class)))
                .thenAnswer(invocation -> saveImportedPatient(
                        invocation.getArgument(0), invocation.getArgument(1)));
    }

    @AfterEach
    void closeValidatorFactory() {
        if (validatorFactory != null) validatorFactory.close();
    }

    @Test
    void roundTripConservaAcentosComillasSeparadoresYTelefonoInternacional() throws Exception {
        String source = csv(
                List.of("tutor_nombre", "tutor_apellidos", "telefono", "email",
                        "mascota", "especie", "raza", "sexo", "nacimiento", "microchip"),
                List.of("Ana; Lola", "López \"Gil\"", "+34 600111222", "ana@ejemplo.es",
                        "=Kira; \"Mía\"", "Perro", "Labrador", "H", "12/03/2020", ""));
        ImportacionPacientesResultadoDto imported =
                service.importarPacientes(CLINIC_ID, source.getBytes(StandardCharsets.UTF_8));

        assertEquals(1, imported.pets());
        assertEquals(1, imported.owners());
        assertTrue(imported.errors().isEmpty());

        byte[] exported = service.exportarPacientes(CLINIC_ID);
        String exportedText = new String(exported, StandardCharsets.UTF_8);
        assertTrue(exportedText.startsWith("\uFEFF"));
        assertTrue(exportedText.contains("'=Kira; \"\"Mía\"\""));

        Fixture fresh = new Fixture();
        ImportacionPacientesResultadoDto roundTrip = fresh.service.importarPacientes(CLINIC_ID, exported);
        assertEquals(1, roundTrip.pets());
        assertEquals(1, roundTrip.owners());
        assertEquals("=Kira; \"Mía\"", fresh.patients.getFirst().getNombre());
        assertEquals("+34600111222", fresh.owners.getFirst().getTelefono());
        assertEquals("Ana; Lola", fresh.owners.getFirst().getNombre());
        assertEquals("López \"Gil\"", fresh.owners.getFirst().getApellidos());
        assertEquals(LocalDate.of(2020, 3, 12), fresh.patients.getFirst().getFechaNacimiento());
    }

    @Test
    void agrupaDosMascotasPorTelefonoYNoDuplicaAlReimportar() throws Exception {
        String source = csv(
                List.of("tutor_nombre", "tutor_apellidos", "telefono", "mascota", "especie", "sexo"),
                List.of("Ana", "López", "600 111 222", "Kira", "Perro", "H"),
                List.of("Otro nombre", "Otro apellido", "600111222", "Nube", "Gato", "F"));

        ImportacionPacientesResultadoDto first =
                service.importarPacientes(CLINIC_ID, source.getBytes(StandardCharsets.UTF_8));
        ImportacionPacientesResultadoDto second =
                service.importarPacientes(CLINIC_ID, source.getBytes(StandardCharsets.UTF_8));

        assertEquals(2, first.pets());
        assertEquals(1, first.owners());
        assertEquals(1, owners.size());
        assertEquals(0, second.pets());
        assertEquals(0, second.owners());
        assertEquals(2, second.errors().size());
    }

    @Test
    void erroresDeFechaYMicrochipNoImpidenImportarElResto() throws Exception {
        String source = csv(
                List.of("tutor_nombre", "tutor_apellidos", "telefono", "mascota", "especie", "sexo",
                        "nacimiento", "microchip"),
                List.of("Ana", "López", "600111222", "Fecha", "Perro", "H", "31/02/2020", ""),
                List.of("Ana", "López", "600111222", "Chip", "Perro", "H", "", "12345678901234"),
                List.of("Ana", "López", "600111222", "Correcta", "Perro", "H", "2020-03-12", ""));

        ImportacionPacientesResultadoDto result =
                service.importarPacientes(CLINIC_ID, source.getBytes(StandardCharsets.UTF_8));

        assertEquals(1, result.pets());
        assertEquals(2, result.errors().size());
        assertEquals(2, result.errors().get(0).line());
        assertEquals(3, result.errors().get(1).line());
    }

    @Test
    void admiteCsvDeExcelWindows1252ConComasYCabecerasConEspacios() throws Exception {
        String source = " TUTOR NOMBRE ,tutor_apellidos,telefono,mascota,sexo\r\n"
                + "José,López,600111222,Canela,\r\n";

        ImportacionPacientesResultadoDto result = service.importarPacientes(
                CLINIC_ID, source.getBytes(Charset.forName("windows-1252")));

        assertEquals(1, result.pets());
        assertEquals("José", owners.getFirst().getNombre());
        assertEquals(com.campusdual.cd2026mnd1g3.api.enums.SexoMascota.DESCONOCIDO,
                patients.getFirst().getSexo());
    }

    @Test
    void rechazaCsvSinCabecerasObligatoriasOFilaDeDatos() {
        assertThrows(ImportacionCsvValidationException.class,
                () -> service.importarPacientes(CLINIC_ID,
                        "tutor_nombre;telefono\r\nAna;600111222\r\n".getBytes(StandardCharsets.UTF_8)));
        assertThrows(ImportacionCsvValidationException.class,
                () -> service.importarPacientes(CLINIC_ID,
                        "tutor_nombre;tutor_apellidos;telefono;mascota\r\n"
                                .getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void exportacionSiempreConsultaLaClinicaSolicitada() {
        service.exportarPacientes(CLINIC_ID);

        org.mockito.Mockito.verify(patientRepository)
                .findByClinicaIdAndDeletedFalseOrderByIdAsc(CLINIC_ID);
    }

    private AltaPacienteResponseDto saveImportedPatient(Long clinicId, AltaPacienteRequestDto request) {
        PropietarioClinicaEntity owner = request.clienteExistenteId() == null
                ? owners.stream()
                        .filter(existing -> existing.getTelefono().equals(request.nuevoCliente().telefono()))
                        .findFirst()
                        .orElseGet(() -> createOwner(clinicId, request))
                : owners.stream()
                        .filter(existing -> existing.getId().equals(request.clienteExistenteId()))
                        .findFirst()
                        .orElseThrow();
        PacienteClinicaEntity patient = new PacienteClinicaEntity();
        patient.setId(patientIds.incrementAndGet());
        patient.setClinicaId(clinicId);
        patient.setPropietario(owner);
        patient.setNombre(request.nombre());
        patient.setNombreNormalizado(
                com.campusdual.cd2026mnd1g3.model.specification.PacienteClinicaSpecifications
                        .normalize(request.nombre()));
        patient.setEspecie(request.especie());
        patient.setRaza(request.raza());
        patient.setMicrochip(request.microchip());
        patient.setFechaNacimiento(request.fechaNacimiento());
        patient.setSexo(request.sexo());
        patient.setDeleted(false);
        patients.add(patient);
        return null;
    }

    private PropietarioClinicaEntity createOwner(Long clinicId, AltaPacienteRequestDto request) {
        PropietarioClinicaEntity owner = new PropietarioClinicaEntity();
        owner.setId(ownerIds.incrementAndGet());
        owner.setClinicaId(clinicId);
        owner.setNombre(request.nuevoCliente().nombre());
        owner.setApellidos(request.nuevoCliente().apellidos());
        owner.setTelefono(request.nuevoCliente().telefono());
        owner.setEmail(request.nuevoCliente().email());
        owner.setActivo(true);
        owners.add(owner);
        return owner;
    }

    private String csv(List<String> header, List<String>... rows) throws IOException {
        StringWriter writer = new StringWriter();
        CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(';').setRecordSeparator("\r\n").get();
        try (CSVPrinter printer = new CSVPrinter(writer, format)) {
            printer.printRecord(header);
            for (List<String> row : rows) printer.printRecord(row);
        }
        return writer.toString();
    }

    private final class Fixture {
        private final ClinicaPacienteService localPatientService = mock(ClinicaPacienteService.class);
        private final PacienteClinicaRepository localPatientRepository = mock(PacienteClinicaRepository.class);
        private final PropietarioClinicaRepository localOwnerRepository = mock(PropietarioClinicaRepository.class);
        private final List<PropietarioClinicaEntity> owners = new ArrayList<>();
        private final List<PacienteClinicaEntity> patients = new ArrayList<>();
        private final AtomicLong ownerIds = new AtomicLong();
        private final AtomicLong patientIds = new AtomicLong();
        private final ClinicaCsvServiceImpl service;

        private Fixture() {
            when(localOwnerRepository.findByClinicaIdAndActivoTrue(CLINIC_ID))
                    .thenAnswer(invocation -> List.copyOf(owners));
            when(localPatientRepository.findByClinicaIdAndMicrochip(anyLong(), any()))
                    .thenReturn(Optional.empty());
            when(localPatientRepository.existsByClinicaIdAndPropietarioIdAndNombreNormalizadoAndDeletedFalse(
                    anyLong(), anyLong(), any())).thenReturn(false);
            when(localPatientService.altaPaciente(anyLong(), any(AltaPacienteRequestDto.class)))
                    .thenAnswer(invocation -> {
                        AltaPacienteRequestDto request = invocation.getArgument(1);
                        PropietarioClinicaEntity owner = new PropietarioClinicaEntity();
                        owner.setId(ownerIds.incrementAndGet());
                        owner.setClinicaId(CLINIC_ID);
                        owner.setNombre(request.nuevoCliente().nombre());
                        owner.setApellidos(request.nuevoCliente().apellidos());
                        owner.setTelefono(request.nuevoCliente().telefono());
                        owners.add(owner);
                        PacienteClinicaEntity patient = new PacienteClinicaEntity();
                        patient.setId(patientIds.incrementAndGet());
                        patient.setClinicaId(CLINIC_ID);
                        patient.setPropietario(owner);
                        patient.setNombre(request.nombre());
                        patient.setNombreNormalizado(
                                com.campusdual.cd2026mnd1g3.model.specification.PacienteClinicaSpecifications
                                        .normalize(request.nombre()));
                        patient.setEspecie(request.especie());
                        patient.setMicrochip(request.microchip());
                        patient.setFechaNacimiento(request.fechaNacimiento());
                        patient.setSexo(request.sexo());
                        patients.add(patient);
                        return null;
                    });
            service = new ClinicaCsvServiceImpl(localPatientService, localPatientRepository,
                    localOwnerRepository, validator, new NoopTransactionManager());
        }
    }

    private static final class NoopTransactionManager extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {}

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
    }
}
