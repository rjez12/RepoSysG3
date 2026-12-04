package com.desarrollo.reposys.service;

import com.desarrollo.reposys.dao.ClienteDAO;
import com.desarrollo.reposys.database.JPAUtil;
import com.desarrollo.reposys.model.Cliente;

import java.util.List;

public class ClienteService {

    private final ClienteDAO clienteDAO = new ClienteDAO();

    public List<Cliente> listar() {
        return JPAUtil.consulta(clienteDAO::listarOrdenados);
    }

    public List<Cliente> buscar(String texto) {
        if (texto == null || texto.isBlank()) {
            return listar();
        }
        return JPAUtil.consulta(em -> clienteDAO.buscar(em, texto));
    }

    public Cliente guardar(Cliente cliente) {
        if (cliente.getNombre() == null || cliente.getNombre().isBlank()) {
            throw new ReglaNegocioException("El nombre del cliente es obligatorio.");
        }
        if (cliente.getTelefono() != null && !cliente.getTelefono().isBlank()) {
            cliente.setTelefono(com.desarrollo.reposys.util.Telefono.normalizar(cliente.getTelefono())
                    .orElseThrow(() -> new ReglaNegocioException(
                            "Escriba un teléfono de Nicaragua de 8 dígitos que empiece con 2, 5, 7 u 8.")));
        }
        cliente.setNombre(cliente.getNombre().trim());
        return JPAUtil.transaccion(em -> clienteDAO.guardar(em, cliente, cliente.getId() == null));
    }

    public void eliminar(Long id) {
        JPAUtil.transaccionSinResultado(em -> {
            Long pedidos = em.createQuery("SELECT COUNT(p) FROM Pedido p WHERE p.cliente.id = :id", Long.class)
                    .setParameter("id", id).getSingleResult();
            if (pedidos > 0) {
                throw new ReglaNegocioException("El cliente tiene pedidos registrados y no se puede eliminar.");
            }
            clienteDAO.eliminar(em, id);
        });
    }
}
