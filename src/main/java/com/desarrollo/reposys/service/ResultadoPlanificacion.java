package com.desarrollo.reposys.service;

import com.desarrollo.reposys.model.TareaProduccion;

import java.time.LocalDateTime;
import java.util.List;

/** Sin tareas, devuelve horarios alternativos si los hay. */
public record ResultadoPlanificacion(List<TareaProduccion> tareas, List<LocalDateTime> alternativas, String mensaje) {

    public boolean tieneHorario() {
        return !tareas.isEmpty();
    }
}
