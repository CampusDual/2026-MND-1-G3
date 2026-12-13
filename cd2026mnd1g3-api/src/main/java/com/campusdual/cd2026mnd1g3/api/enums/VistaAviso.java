package com.campusdual.cd2026mnd1g3.api.enums;

/** Cola de trabajo de avisos: se decide por la fecha objetivo y el estado, no por filtros sueltos. */
public enum VistaAviso {
    VENCIDOS,
    HOY,
    SEMANA,
    DESPUES,
    CON_CITA,
    ARCHIVO,
    /** Todo lo que sigue abierto, sin mirar la fecha: lo usa la ficha de cada mascota. */
    ABIERTOS
}
