package com.campusdual.cd2026mnd1g3.api.dto;

import java.util.List;

/** Entrada de ganado que el veterinario aún no ha revisado. */
public record EntradaPendienteDto(String procedencia, List<Animal> animales) {
    public record Animal(Long id, String crotal, int cabezas, boolean llegoEnfermo) {}
}
