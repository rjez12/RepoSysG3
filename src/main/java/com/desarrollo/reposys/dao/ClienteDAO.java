package com.desarrollo.reposys.dao;

import com.desarrollo.reposys.model.Cliente;
import jakarta.persistence.EntityManager;

import java.util.List;

public class ClienteDAO extends GenericDAO<Cliente, Long> {

    public ClienteDAO() {
        super(Cliente.class);
    }

    public List<Cliente> buscar(EntityManager em, String texto) {
        return em.createQuery("""
                        SELECT c FROM Cliente c
                        WHERE LOWER(c.nombre) LIKE :t OR c.telefono LIKE :t
                        ORDER BY c.nombre""", Cliente.class)
                .setParameter("t", "%" + texto.toLowerCase().trim() + "%")
                .getResultList();
    }

    /** Teléfono exacto, ignorando espacios y guiones (8888-1234 = 8888 1234 = 88881234). */
    public java.util.Optional<Cliente> buscarPorTelefono(EntityManager em, String telefono) {
        String digitos = telefono == null ? "" : telefono.replaceAll("[^0-9+]", "");
        return em.createQuery("""
                        SELECT c FROM Cliente c
                        WHERE FUNCTION('regexp_replace', c.telefono, '[^0-9+]', '', 'g') = :t
                        ORDER BY c.id""", Cliente.class)
                .setParameter("t", digitos)
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }

    public void completarDireccion(EntityManager em, Long id, String direccion) {
        em.createQuery("""
                        UPDATE Cliente c SET c.direccion = :direccion
                        WHERE c.id = :id AND (c.direccion IS NULL OR TRIM(c.direccion) = '')
                        """)
                .setParameter("id", id)
                .setParameter("direccion", direccion)
                .executeUpdate();
    }

    public List<Cliente> listarOrdenados(EntityManager em) {
        return em.createQuery("SELECT c FROM Cliente c ORDER BY c.nombre", Cliente.class).getResultList();
    }
}
