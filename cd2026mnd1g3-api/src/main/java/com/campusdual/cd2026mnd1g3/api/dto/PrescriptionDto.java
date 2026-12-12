package com.campusdual.cd2026mnd1g3.api.dto;

import java.time.LocalDate;

public record PrescriptionDto(Long id, String medication, String instructions, String vetName, LocalDate issuedOn,
        boolean annulled) {}
