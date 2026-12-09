package com.campusdual.cd2026mnd1g3.api.dto;

public record ClinicPatientCountsDto(
        long all,
        long withAlerts,
        long deceased
) {}
