package com.campusdual.cd2026mnd1g3.model.service;

import com.campusdual.cd2026mnd1g3.api.dto.*;
import com.campusdual.cd2026mnd1g3.api.enums.*;
import com.campusdual.cd2026mnd1g3.api.service.GanaderiaHierarchyService;
import com.campusdual.cd2026mnd1g3.model.entity.*;
import com.campusdual.cd2026mnd1g3.model.repository.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Portal del ganadero. La explotación sale siempre del usuario autenticado, nunca de la petición:
 * así un ganadero no puede leer ni tocar una granja ajena.
 */
@Service
@Transactional
public class GranjaService {
    private static final String LLEGO_ENFERMO = " · llegó enfermo";
    private final UserRepository users;
    private final FarmRepository farms;
    private final AnimalRepository animals;
    private final AlertaSistemaRepository alerts;
    private final AlertaSistemaService alertService;
    private final AlertaSistemaListener alertWriter;
    private final GanaderiaHierarchyService hierarchy;
    private final ProtocoloCiclicoService protocols;

    public GranjaService(UserRepository users, FarmRepository farms, AnimalRepository animals,
                         AlertaSistemaRepository alerts, AlertaSistemaService alertService,
                         AlertaSistemaListener alertWriter, GanaderiaHierarchyService hierarchy,
                         ProtocoloCiclicoService protocols) {
        this.users = users;
        this.farms = farms;
        this.animals = animals;
        this.alerts = alerts;
        this.alertService = alertService;
        this.alertWriter = alertWriter;
        this.hierarchy = hierarchy;
        this.protocols = protocols;
    }

    @Transactional(readOnly = true)
    public GranjaResumenDto resumen(String username) {
        FarmEntity farm = farmOf(username);
        Long clinica = farm.getClinicaId();
        LocalDateTime now = LocalDateTime.now();
        var activos = animals.findByClinicaIdAndFarmIdAndFechaBajaIsNullOrderByEarTag(clinica, farm.getId());
        var idsActivos = activos.stream().map(AnimalEntity::getId).collect(java.util.stream.Collectors.toSet());
        return new GranjaResumenDto(farm.getName(), farm.getRegaCode(),
                activos.stream()
                        .map(a -> new GranjaResumenDto.Animal(a.getEarTag(), a.getName(), a.getEstadoSanitario(),
                                a.getFechaFinRetirada(), a.getUbicacion(),
                                a.getCantidadCabezas() == null ? 1 : a.getCantidadCabezas(),
                                a.getSubtipo(), a.getBirthDate()))
                        .toList(),
                hierarchy.findRetiradas(clinica, farm.getId()),
                // Lo ya aplicado es historial; lo pendiente de un animal que ya no está, sobra.
                protocols.findByClinica(clinica, farm.getId()).stream()
                        .filter(p -> p.getStatus() == EventStatus.APLICADO || p.getAnimalId() == null
                                || idsActivos.contains(p.getAnimalId()))
                        .toList(),
                // Solo lo de su explotación y que le atañe: lo que le mandan y sus propios partes.
                alertService.findByClinica(clinica).stream()
                        .filter(a -> farm.getId().equals(a.explotacionId()) && !a.fechaProgramada().isAfter(now))
                        .filter(a -> a.destinatarioRol() == DestinatarioRol.FARM_MANAGER
                                || a.tipoAlerta() == TipoAlerta.PARTE_GANADERO)
                        .limit(30)
                        .toList());
    }

    /** Aplica el cambio en la explotación y avisa al veterinario en la misma transacción. */
    public void enviarParte(String username, ParteGanaderoDto parte) {
        FarmEntity farm = farmOf(username);
        Long clinica = farm.getClinicaId();
        String detalle = parte.detalle() == null ? "" : parte.detalle().trim();
        String crotal = parte.crotal() == null ? "" : parte.crotal().trim();
        if (parte.tipo() == ParteGanaderoDto.Tipo.CONSULTA) {
            if (detalle.isEmpty()) throw new IllegalArgumentException("Escribe qué quieres consultar");
            avisar(farm, TipoAlerta.PARTE_GANADERO, "Consulta del ganadero", detalle, null);
            return;
        }
        if (crotal.isEmpty()) throw new IllegalArgumentException("Indica el crotal del animal");

        String titulo;
        Long animalId;
        if (parte.tipo() == ParteGanaderoDto.Tipo.NACIMIENTO) {
            animalId = hierarchy.altaAnimal(clinica, farm.getId(), new AltaGanaderiaAnimalRequestDto(
                    crotal, parte.nombre(), null, null, null, null, null)).getId();
            LocalDate nacido = parte.fechaNacimiento() == null ? LocalDate.now() : parte.fechaNacimiento();
            if (nacido.isAfter(LocalDate.now())) {
                throw new IllegalArgumentException("La fecha de nacimiento no puede ser futura");
            }
            animals.findById(animalId).orElseThrow().setBirthDate(nacido);
            titulo = "Nacimiento";
        } else {
            AnimalEntity animal = animals
                    .findByClinicaIdAndFarmIdAndFechaBajaIsNullOrderByEarTag(clinica, farm.getId()).stream()
                    .filter(a -> a.getEarTag().equalsIgnoreCase(crotal))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Ese crotal no está en tu explotación"));
            animalId = animal.getId();
            if (parte.tipo() == ParteGanaderoDto.Tipo.BAJA) {
                int total = animal.getCantidadCabezas() == null ? 1 : animal.getCantidadCabezas();
                if (total > 1 && parte.cabezas() == null) {
                    throw new IllegalArgumentException("Es un lote de " + total + " cabezas: indica cuántas salen");
                }
                hierarchy.darDeBaja(clinica, farm.getId(), animalId,
                        new BajaAnimalRequestDto(parte.motivo(), LocalDate.now(), parte.cabezas()));
                titulo = "Baja: " + parte.motivo().name().toLowerCase()
                        + (total > 1 ? " (" + parte.cabezas() + " de " + total + " cabezas)" : "");
            } else {
                // La retirada y la cuarentena no se pisan: si se perdieran, el animal podría venderse medicado.
                if (animal.getEstadoSanitario() != EstadoSanitario.EN_RETIRADA_MEDICAMENTO
                        && animal.getEstadoSanitario() != EstadoSanitario.CUARENTENA) {
                    animal.setEstadoSanitario(EstadoSanitario.ENFERMO);
                }
                titulo = "Animal enfermo";
            }
        }
        avisar(farm, TipoAlerta.PARTE_GANADERO, titulo, "Animal " + crotal.toUpperCase() + (detalle.isEmpty() ? "" : " · " + detalle), animalId);
    }

    /**
     * Da de alta en cuarentena los animales válidos y devuelve aparte los que no: ya están en la granja,
     * así que un crotal malo no debe frenar al resto. La cuarentena la levanta el veterinario.
     */
    public EntradaGanadoDto.Resultado registrarEntrada(String username, EntradaGanadoDto entrada) {
        FarmEntity farm = farmOf(username);
        Long clinica = farm.getClinicaId();
        LocalDate fecha = entrada.fecha() == null ? LocalDate.now() : entrada.fecha();
        if (fecha.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha de entrada no puede ser futura");
        }
        if (entrada.cabezas() != null && entrada.crotales().size() != 1) {
            throw new IllegalArgumentException("Un lote se identifica con un solo código");
        }
        var enfermos = entrada.enfermos() == null ? java.util.Set.<String>of()
                : entrada.enfermos().stream().map(GranjaService::limpiar).collect(java.util.stream.Collectors.toSet());
        String procedencia = "Entrada " + fecha + texto(" · origen ", entrada.origen()) + texto(" · guía ", entrada.guia());

        var registrados = new java.util.ArrayList<String>();
        var rechazados = new java.util.ArrayList<EntradaGanadoDto.Rechazado>();
        var urgentes = new java.util.ArrayList<String>();
        for (String crotal : entrada.crotales().stream().map(GranjaService::limpiar).distinct().toList()) {
            if (!crotal.matches("[A-Z0-9][A-Z0-9-]{1,39}")) {
                rechazados.add(new EntradaGanadoDto.Rechazado(crotal, "Formato no válido"));
                continue;
            }
            AnimalEntity animal = animals.findByEarTagIgnoreCase(crotal).orElse(null);
            if (animal == null) {
                Long id = hierarchy.altaAnimal(clinica, farm.getId(), new AltaGanaderiaAnimalRequestDto(
                        crotal, null, null, entrada.subtipo(), entrada.ubicacion(),
                        EstadoSanitario.CUARENTENA, entrada.cabezas())).getId();
                animal = animals.findById(id).orElseThrow();
            } else if (animal.getClinicaId().equals(clinica)
                    && (animal.getMotivoBaja() == MotivoBaja.VENTA || animal.getMotivoBaja() == MotivoBaja.TRASLADO)) {
                // Vuelve un animal que salió de una granja: conserva ficha, historial y retirada.
                animal.setFarm(farm);
                animal.setFechaBaja(null);
                animal.setMotivoBaja(null);
                animal.setEstadoSanitario(EstadoSanitario.CUARENTENA);
                animal.setSubtipo(entrada.subtipo());
                animal.setUbicacion(entrada.ubicacion());
                animal.setCantidadCabezas(entrada.cabezas() == null ? 1 : entrada.cabezas());
            } else {
                boolean propio = animal.getFechaBaja() == null && animal.getFarm().getId().equals(farm.getId());
                rechazados.add(new EntradaGanadoDto.Rechazado(crotal,
                        propio ? "Ya está en tu explotación" : "Ya está registrado; consúltalo con tu veterinario"));
                continue;
            }
            boolean enfermo = enfermos.contains(crotal);
            animal.setNotas(enfermo ? procedencia + LLEGO_ENFERMO : procedencia);
            registrados.add(crotal);
            if (enfermo) urgentes.add(crotal);
        }
        if (registrados.isEmpty()) {
            return new EntradaGanadoDto.Resultado(registrados, rechazados);
        }

        int llegados = entrada.cabezas() != null ? entrada.cabezas() : registrados.size();
        String resumen = llegados + " cabezas en cuarentena · " + procedencia;
        if (entrada.esperados() != null && entrada.esperados() != llegados) {
            resumen += " · La guía indica " + entrada.esperados() + texto(". Motivo: ", entrada.motivoDiferencia());
        }
        if (!rechazados.isEmpty()) resumen += " · " + rechazados.size() + " crotales sin registrar";
        avisar(farm, TipoAlerta.PARTE_GANADERO, "Entrada de ganado", resumen, null);
        if (!urgentes.isEmpty()) {
            String lista = String.join(", ", urgentes);
            avisar(farm, TipoAlerta.URGENCIA_ANIMAL_ENFERMO, "Llegan enfermos",
                    urgentes.size() + " de la entrada: " + (lista.length() > 900 ? lista.substring(0, 900) + "…" : lista), null);
        }
        return new EntradaGanadoDto.Resultado(registrados, rechazados);
    }

    private static String limpiar(String crotal) {
        return crotal == null ? "" : crotal.replaceAll("\\s", "").toUpperCase();
    }

    private static String texto(String prefijo, String valor) {
        return valor == null || valor.isBlank() ? "" : prefijo + valor.trim();
    }

    @Transactional(readOnly = true)
    public java.util.List<EntradaPendienteDto> entradasPendientes(Long clinicaId, Long farmId) {
        return enCuarentenaPorEntrada(farmDeClinica(clinicaId, farmId)).stream()
                .collect(java.util.stream.Collectors.groupingBy(a -> a.getNotas().replace(LLEGO_ENFERMO, ""),
                        java.util.LinkedHashMap::new, java.util.stream.Collectors.toList()))
                .entrySet().stream()
                .map(grupo -> new EntradaPendienteDto(grupo.getKey(), grupo.getValue().stream()
                        .map(a -> new EntradaPendienteDto.Animal(a.getId(), a.getEarTag(),
                                a.getCantidadCabezas() == null ? 1 : a.getCantidadCabezas(),
                                a.getNotas().endsWith(LLEGO_ENFERMO)))
                        .toList()))
                .toList();
    }

    /** Levanta la cuarentena de los animales revisados y avisa al ganadero. */
    public void validarEntrada(Long clinicaId, Long farmId, java.util.List<Long> animalIds) {
        FarmEntity farm = farmDeClinica(clinicaId, farmId);
        var revisados = enCuarentenaPorEntrada(farm).stream()
                .filter(a -> animalIds != null && animalIds.contains(a.getId())).toList();
        if (revisados.isEmpty()) {
            throw new IllegalArgumentException("No hay animales pendientes en la selección");
        }
        for (AnimalEntity animal : revisados) {
            // Si vuelve con una retirada sin vencer, sale de cuarentena pero sigue sin poder venderse.
            boolean enRetirada = animal.getFechaFinRetirada() != null
                    && animal.getFechaFinRetirada().isAfter(LocalDate.now());
            protocols.cambiarEstado(animal,
                    enRetirada ? EstadoSanitario.EN_RETIRADA_MEDICAMENTO : EstadoSanitario.SANO, null);
        }
        alertWriter.createAviso(clinicaId, DestinatarioRol.FARM_MANAGER, TipoAlerta.MENSAJE_VETERINARIO,
                "Entrada revisada", revisados.size() + " animales salen de cuarentena", farm.getId(), null);
    }

    private java.util.List<AnimalEntity> enCuarentenaPorEntrada(FarmEntity farm) {
        return animals.findByClinicaIdAndFarmIdAndFechaBajaIsNullOrderByEarTag(farm.getClinicaId(), farm.getId())
                .stream()
                .filter(a -> a.getEstadoSanitario() == EstadoSanitario.CUARENTENA
                        && a.getNotas() != null && a.getNotas().startsWith("Entrada "))
                .toList();
    }

    private FarmEntity farmDeClinica(Long clinicaId, Long farmId) {
        return farms.findById(farmId)
                .filter(f -> f.getClinicaId().equals(clinicaId))
                .orElseThrow(() -> new AccessDeniedException("Acceso denegado"));
    }

    /** El ganadero confirma que ha hecho lo que le pidió el veterinario. */
    public void confirmar(String username, Long alertaId) {
        FarmEntity farm = farmOf(username);
        AlertaSistemaEntity alert = alerts.findById(alertaId)
                .filter(a -> farm.getId().equals(a.getExplotacionId())
                        && a.getDestinatarioRol() == DestinatarioRol.FARM_MANAGER && !a.isAnulada())
                .orElseThrow(() -> new AccessDeniedException("Acceso denegado"));
        alert.setConfirmadaPorGranja(true);
    }

    /** El ganadero anula un aviso suyo. */
    public void anularParte(String username, Long alertaId) {
        FarmEntity farm = farmOf(username);
        alertWriter.anular(alerts.findById(alertaId)
                .filter(a -> farm.getId().equals(a.getExplotacionId()) && a.getTipoAlerta() == TipoAlerta.PARTE_GANADERO)
                .orElseThrow(() -> new AccessDeniedException("Acceso denegado")));
    }

    /** El veterinario anula un mensaje suyo. */
    public void anularMensaje(Long clinicaId, Long alertaId) {
        alertWriter.anular(alerts.findById(alertaId)
                .filter(a -> a.getClinicaId().equals(clinicaId) && a.getTipoAlerta() == TipoAlerta.MENSAJE_VETERINARIO)
                .orElseThrow(() -> new AccessDeniedException("Acceso denegado")));
    }

    /** Mensaje del veterinario a una explotación de su clínica. */
    public void mensajeDelVeterinario(Long clinicaId, Long farmId, String texto) {
        FarmEntity farm = farmDeClinica(clinicaId, farmId);
        if (texto == null || texto.isBlank() || texto.length() > 1000) {
            throw new IllegalArgumentException("El mensaje debe tener entre 1 y 1000 caracteres");
        }
        alertWriter.createAviso(clinicaId, DestinatarioRol.FARM_MANAGER, TipoAlerta.MENSAJE_VETERINARIO,
                "Mensaje del veterinario", texto.trim(), farm.getId(), null);
    }

    private void avisar(FarmEntity farm, TipoAlerta tipo, String titulo, String mensaje, Long animalId) {
        alertWriter.createAviso(farm.getClinicaId(), DestinatarioRol.VETERINARIAN, tipo,
                titulo + " · " + farm.getName(), mensaje, farm.getId(), animalId);
    }

    private FarmEntity farmOf(String username) {
        return users.findByUsername(username)
                .map(UserEntity::getFarmId)
                .flatMap(farms::findById)
                .orElseThrow(() -> new AccessDeniedException("Tu usuario no tiene ninguna explotación asignada"));
    }
}
