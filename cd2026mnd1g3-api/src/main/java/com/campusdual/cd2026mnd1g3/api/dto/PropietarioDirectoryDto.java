package com.campusdual.cd2026mnd1g3.api.dto;

import java.util.List;

public record PropietarioDirectoryDto(
        Long ownerId,
        String firstName,
        String lastName,
        String nationalId,
        String phone,
        String email,
        List<PetChipDto> pets
) {
    public record PetChipDto(Long patientId, String name, boolean deceased) {}
}
