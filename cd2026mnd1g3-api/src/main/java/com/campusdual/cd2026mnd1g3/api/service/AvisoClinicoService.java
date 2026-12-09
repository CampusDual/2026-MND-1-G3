package com.campusdual.cd2026mnd1g3.api.service;

import com.campusdual.cd2026mnd1g3.api.dto.AvisoClinicoDto;
import com.campusdual.cd2026mnd1g3.api.dto.AvisoClinicoRequestDto;
import com.campusdual.cd2026mnd1g3.api.dto.CambioEstadoAvisoDto;
import com.campusdual.cd2026mnd1g3.api.dto.ClinicDailyTaskCountDto;
import com.campusdual.cd2026mnd1g3.api.enums.ClinicAlertStatus;
import com.campusdual.cd2026mnd1g3.api.dto.PageResponseDto;
import org.springframework.data.domain.Pageable;

public interface AvisoClinicoService {
    PageResponseDto<AvisoClinicoDto> findAvisos(Long clinicaId, Pageable pageable);
    PageResponseDto<AvisoClinicoDto> findAvisos(Long clinicaId, Pageable pageable, ClinicAlertStatus status);
    ClinicDailyTaskCountDto countPendingToday(Long clinicId);
    AvisoClinicoDto crear(Long clinicaId, AvisoClinicoRequestDto request);
    AvisoClinicoDto actualizar(Long clinicaId, Long avisoId, AvisoClinicoRequestDto request);
    void eliminar(Long clinicaId, Long avisoId);
    AvisoClinicoDto cambiarEstado(Long clinicaId, Long avisoId, CambioEstadoAvisoDto request, String usuario);
    AvisoClinicoDto posponer(Long clinicaId, Long avisoId, java.time.LocalDate nuevaFecha, String usuario);
    AvisoClinicoDto marcarIntentado(Long clinicaId, Long avisoId, String usuario);
}
