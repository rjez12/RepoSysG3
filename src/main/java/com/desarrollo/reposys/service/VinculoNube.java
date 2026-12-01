package com.desarrollo.reposys.service;

import com.desarrollo.reposys.api.SupabaseApiClient;
import com.desarrollo.reposys.api.SupabaseException;
import com.desarrollo.reposys.database.JPAUtil;

import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Candado que asegura que un proyecto de Supabase sincroniza con UNA sola base del negocio.
 *
 * <p>La primera vez reclama el vínculo con el código de la base local (tabla instalacion).
 * Si Supabase ya está vinculado a otra base, lanza SupabaseException y no deja importar,
 * publicar ni sincronizar: así dos bases distintas nunca se pisan el catálogo ni los pedidos.
 * Las computadoras conectadas a la misma base comparten el código y funcionan juntas.</p>
 *
 * <p>Una vez comprobado, el resultado se recuerda (no consulta la red en cada vuelta).</p>
 */
public class VinculoNube {

    private final Supplier<String> baseLocal;
    private final Supplier<Optional<String>> baseEnLaNube;
    private final Consumer<String> vincular;
    private volatile boolean verificado;

    public VinculoNube(SupabaseApiClient supabase) {
        this(VinculoNube::leerBaseLocal, supabase::baseVinculada, supabase::vincularBase);
    }

    VinculoNube(Supplier<String> baseLocal, Supplier<Optional<String>> baseEnLaNube, Consumer<String> vincular) {
        this.baseLocal = baseLocal;
        this.baseEnLaNube = baseEnLaNube;
        this.vincular = vincular;
    }

    /** Lanza SupabaseException si este proyecto de Supabase pertenece a otra base. */
    public synchronized void asegurar() {
        if (verificado) {
            return;
        }
        String local = baseLocal.get();
        Optional<String> enLaNube = baseEnLaNube.get();
        if (enLaNube.isEmpty()) {
            vincular.accept(local);
            enLaNube = baseEnLaNube.get(); // otra computadora pudo ganar el vínculo en ese instante
        }
        String vinculada = enLaNube.orElseThrow(() ->
                new SupabaseException("No se pudo registrar el vínculo con Supabase.", -1));
        if (!vinculada.equalsIgnoreCase(local)) {
            throw new SupabaseException("Este proyecto de Supabase está vinculado a otra base de datos "
                    + "(" + corto(vinculada) + "; esta es " + corto(local) + "). La sincronización queda "
                    + "desactivada para no mezclar datos. Conéctese a la base del equipo o quite las "
                    + "variables REPOSYS_SUPABASE_*.", 409);
        }
        verificado = true;
    }

    private static String corto(String uuid) {
        return uuid.length() > 8 ? uuid.substring(0, 8) + "…" : uuid;
    }

    /** {h-schema} es reemplazado por Hibernate con el esquema configurado (public o reposys). */
    private static String leerBaseLocal() {
        return JPAUtil.consulta(em -> em.createNativeQuery("SELECT CAST(id AS TEXT) FROM {h-schema}instalacion")
                .getSingleResult().toString());
    }
}
