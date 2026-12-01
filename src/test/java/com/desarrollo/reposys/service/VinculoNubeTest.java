package com.desarrollo.reposys.service;

import com.desarrollo.reposys.api.SupabaseException;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Candado que impide que dos bases distintas sincronicen con el mismo proyecto de Supabase. */
class VinculoNubeTest {

    private static final String MI_BASE = "11111111-aaaa-4bbb-8ccc-000000000001";
    private static final String OTRA_BASE = "22222222-aaaa-4bbb-8ccc-000000000002";

    @Test
    void laPrimeraBaseReclamaElVinculo() {
        AtomicReference<String> enLaNube = new AtomicReference<>();
        VinculoNube vinculo = new VinculoNube(() -> MI_BASE,
                () -> Optional.ofNullable(enLaNube.get()), enLaNube::set);

        vinculo.asegurar();
        assertEquals(MI_BASE, enLaNube.get());
    }

    @Test
    void laMismaBaseDesdeOtraComputadoraFunciona() {
        VinculoNube vinculo = new VinculoNube(() -> MI_BASE.toUpperCase(),
                () -> Optional.of(MI_BASE), id -> fail("No debe volver a vincular"));
        assertDoesNotThrow(vinculo::asegurar);
    }

    @Test
    void unaBaseDistintaQuedaBloqueada() {
        VinculoNube vinculo = new VinculoNube(() -> OTRA_BASE,
                () -> Optional.of(MI_BASE), id -> fail("No debe sobrescribir el vínculo"));
        SupabaseException e = assertThrows(SupabaseException.class, vinculo::asegurar);
        assertTrue(e.getMessage().contains("vinculado a otra base"));
    }

    @Test
    void siOtraComputadoraGanaElVinculoAlMismoTiempoSeRespeta() {
        // Al leer no había vínculo, pero entre la lectura y el INSERT otra base lo reclamó
        AtomicInteger lecturas = new AtomicInteger();
        VinculoNube vinculo = new VinculoNube(() -> MI_BASE,
                () -> lecturas.getAndIncrement() == 0 ? Optional.empty() : Optional.of(OTRA_BASE),
                id -> { /* conflicto 409: el cliente no falla */ });
        assertThrows(SupabaseException.class, vinculo::asegurar);
    }

    @Test
    void unaVezVerificadoNoVuelveAConsultarLaRed() {
        AtomicInteger consultas = new AtomicInteger();
        VinculoNube vinculo = new VinculoNube(() -> MI_BASE, () -> {
            consultas.incrementAndGet();
            return Optional.of(MI_BASE);
        }, id -> { });
        vinculo.asegurar();
        vinculo.asegurar();
        vinculo.asegurar();
        assertEquals(1, consultas.get());
    }

    @Test
    void siFallaNoQuedaMarcadoComoVerificado() {
        AtomicReference<String> enLaNube = new AtomicReference<>(OTRA_BASE);
        VinculoNube vinculo = new VinculoNube(() -> MI_BASE,
                () -> Optional.ofNullable(enLaNube.get()), id -> { });
        assertThrows(SupabaseException.class, vinculo::asegurar);
        // Un administrador borra el vínculo viejo: en la siguiente vuelta se recupera solo
        enLaNube.set(MI_BASE);
        assertDoesNotThrow(vinculo::asegurar);
    }
}
