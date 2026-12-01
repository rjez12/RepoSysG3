package com.desarrollo.reposys.database;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Elección del esquema de la base y candado contra exponer datos en Supabase. */
class EsquemaTest {

    private static final String LOCAL = "jdbc:postgresql://localhost:5432/reposys";
    private static final String SUPABASE =
            "jdbc:postgresql://aws-0-us-east-1.pooler.supabase.com:5432/postgres?sslmode=require";

    @Test
    void sinVariableUsaPublicEnLaBaseLocal() {
        assertEquals("public", JPAUtil.esquemaPara(LOCAL, null));
        assertEquals("public", JPAUtil.esquemaPara(LOCAL, "  "));
    }

    @Test
    void usaElEsquemaIndicado() {
        assertEquals("reposys", JPAUtil.esquemaPara(SUPABASE, "reposys"));
        assertEquals("reposys", JPAUtil.esquemaPara(LOCAL, " RepoSys "));
    }

    @Test
    void enSupabaseNuncaPermitePublic() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> JPAUtil.esquemaPara(SUPABASE, null));
        assertTrue(e.getMessage().contains("REPOSYS_DB_SCHEMA=reposys"));
        assertThrows(IllegalStateException.class, () -> JPAUtil.esquemaPara(SUPABASE, "public"));
    }

    @Test
    void rechazaNombresDeEsquemaInvalidos() {
        assertThrows(IllegalStateException.class, () -> JPAUtil.esquemaPara(LOCAL, "repo; drop table x"));
        assertThrows(IllegalStateException.class, () -> JPAUtil.esquemaPara(LOCAL, "1reposys"));
    }
}
