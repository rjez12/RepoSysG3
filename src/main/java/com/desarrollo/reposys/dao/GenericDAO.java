package com.desarrollo.reposys.dao;

import jakarta.persistence.EntityManager;

import java.util.List;
import java.util.Optional;

/** El servicio controla la transacción. */
public abstract class GenericDAO<T, ID> {

    private final Class<T> clase;

    protected GenericDAO(Class<T> clase) {
        this.clase = clase;
    }

    public Optional<T> buscarPorId(EntityManager em, ID id) {
        return Optional.ofNullable(em.find(clase, id));
    }

    public List<T> listarTodos(EntityManager em) {
        return em.createQuery("SELECT e FROM " + clase.getSimpleName() + " e", clase).getResultList();
    }

    public T guardar(EntityManager em, T entidad, boolean esNuevo) {
        if (esNuevo) {
            em.persist(entidad);
            return entidad;
        }
        return em.merge(entidad);
    }

    public void eliminar(EntityManager em, ID id) {
        T entidad = em.find(clase, id);
        if (entidad != null) {
            em.remove(entidad);
        }
    }
}
