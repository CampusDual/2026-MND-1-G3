package com.campusdual.cd2026mnd1g3;

import com.campusdual.cd2026mnd1g3.api.enums.EstadoEsterilizacion;
import com.campusdual.cd2026mnd1g3.api.enums.EspecieMascota;
import com.campusdual.cd2026mnd1g3.model.entity.MedicationCatalogEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PacienteClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.entity.PropietarioClinicaEntity;
import com.campusdual.cd2026mnd1g3.model.repository.ConsultaSoapRepository;
import com.campusdual.cd2026mnd1g3.model.repository.MedicationCatalogRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PacienteClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.repository.PropietarioClinicaRepository;
import com.campusdual.cd2026mnd1g3.model.specification.PacienteClinicaSpecifications;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Reconciliación idempotente de datos de demostración exclusivamente clínicos. */
@Component
public class ClinicSeedDataInitializer {
    private static final String TOBY_MICROCHIP = "941000018876543";
    private static final String JAVIER_SEED_ID = "DEMO-JFL-CLINIC";
    private static final Pattern MARKS = Pattern.compile("\\p{M}");
    private final PacienteClinicaRepository patientRepository;
    private final PropietarioClinicaRepository ownerRepository;
    private final ConsultaSoapRepository soapRepository;
    private final MedicationCatalogRepository medicationRepository;

    public ClinicSeedDataInitializer(
            PacienteClinicaRepository patientRepository,
            PropietarioClinicaRepository ownerRepository,
            ConsultaSoapRepository soapRepository,
            MedicationCatalogRepository medicationRepository) {
        this.patientRepository = patientRepository;
        this.ownerRepository = ownerRepository;
        this.soapRepository = soapRepository;
        this.medicationRepository = medicationRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void reconcileClinicSeed() {
        patientRepository.findAll().stream()
                .filter(patient -> patient.getClinicaId().equals(1L)
                        && patient.isActivo() && !patient.isDeleted()
                        && "Toby".equalsIgnoreCase(patient.getNombre()))
                .sorted((first, second) -> Boolean.compare(
                        !TOBY_MICROCHIP.equals(second.getMicrochip()),
                        !TOBY_MICROCHIP.equals(first.getMicrochip())))
                .findFirst().ifPresent(this::reconcileToby);
        seedMedication("Meloxicam oral", "ml", "12", "5", "18");
        seedMedication("Meloxicam inyectable", "ml", "6", "3", "22");
        seedMedication("Gabapentina", "comprimido", "2", "5", "0.35");
        seedMedication("Clorhexidina", "ml", null, null, "8");
        seedMedication("Diazepam", "ampolla", "0", "2", null);
        seedMedication("Vacuna antirrábica", "ud", "14", "4", "12");
        seedMedication("Vacuna polivalente canina", "ud", "9", "3", "24");
        seedMedication("Nobivac Myxo-RHD Plus", "ud", "4", "2", "15");
        seedMedication("Amoxicilina", "comprimido", "18", "6", "0.5");
        seedMedication("Prednisolona", "comprimido", "10", "4", "0.4");
        seedMedication("Doxiciclina", "comprimido", "7", "3", "0.6");
        seedMedication("Maropitant", "comprimido", "5", "2", "2.5");
        seedMedication("Omeprazol", "comprimido", "16", "5", "0.3");
        seedMedication("Metronidazol", "comprimido", "8", "3", "0.45");
    }

    private void reconcileToby(PacienteClinicaEntity patient) {
        PropietarioClinicaEntity owner = ownerRepository.findAll().stream()
                .filter(candidate -> candidate.getClinicaId().equals(1L)
                        && candidate.isActivo() && JAVIER_SEED_ID.equals(candidate.getDniNif()))
                .findFirst().orElseGet(this::createJavier);
        patient.setPropietario(owner);
        patient.setNombre("Toby");
        patient.setNombreNormalizado("toby");
        patient.setEspecie(EspecieMascota.PERRO);
        patient.setRaza("Beagle");
        patient.setRazaNormalizada(PacienteClinicaSpecifications.normalize("Beagle"));
        patient.setMicrochip(TOBY_MICROCHIP);
        patient.setSexo(com.campusdual.cd2026mnd1g3.api.enums.SexoMascota.MACHO);
        patient.setEsterilizado(EstadoEsterilizacion.SI);
        patient.setUnidadPeso("kg");
        List<java.math.BigDecimal> weights =
                soapRepository.findActiveWeights(1L, patient.getId());
        patient.setPesoInicial(weights.isEmpty() ? 16.2 : weights.getFirst().doubleValue());
        patientRepository.save(patient);
    }

    private PropietarioClinicaEntity createJavier() {
        PropietarioClinicaEntity owner = new PropietarioClinicaEntity();
        owner.setClinicaId(1L);
        owner.setNombre("Javier");
        owner.setApellidos("Fernández López");
        owner.setDniNif(JAVIER_SEED_ID);
        owner.setTelefono("+34910000010");
        owner.setEmail("javier.fernandez@example.test");
        owner.setNombreNormalizado("javier fernandez lopez");
        owner.setNotificacionesInternas(true);
        owner.setActivo(true);
        return ownerRepository.save(owner);
    }

    private void seedMedication(
            String name, String unit, String stock, String minimum, String price) {
        String key = normalize(name);
        if (medicationRepository.findByClinicIdAndNameKey(1L, key).isPresent()) return;
        MedicationCatalogEntity medication = new MedicationCatalogEntity();
        medication.setClinicId(1L);
        medication.setName(name);
        medication.setNameKey(key);
        medication.setUnit(unit);
        medication.setStock(decimal(stock));
        medication.setMinStock(decimal(minimum));
        medication.setPrice(decimal(price));
        medication.setCreatedAt(LocalDateTime.now());
        medicationRepository.save(medication);
    }

    private BigDecimal decimal(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private String normalize(String value) {
        return MARKS.matcher(Normalizer.normalize(value, Normalizer.Form.NFD))
                .replaceAll("").toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }
}
