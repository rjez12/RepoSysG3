package com.desarrollo.reposys.service;

import com.desarrollo.reposys.model.Cliente;
import com.desarrollo.reposys.model.MetodoPago;
import com.desarrollo.reposys.model.Pedido;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Reglas que los servicios validan ANTES de abrir la conexión: se prueban sin base de datos.
 * (T7: ClienteService, PagoService y validación de pedidos.)
 */
class ValidacionesServiciosTest {

    private final ClienteService clientes = new ClienteService();
    private final PagoService pagos = new PagoService();
    private final PedidoService pedidos = new PedidoService();

    @Test
    void clienteSinNombreSeRechaza() {
        Cliente c = new Cliente("   ", "8888-8888");
        ReglaNegocioException e = assertThrows(ReglaNegocioException.class, () -> clientes.guardar(c));
        assertTrue(e.getMessage().contains("nombre"));
    }

    @Test
    void telefonoConLetrasSeRechaza() {
        Cliente c = new Cliente("María López", "88-ABC-12");
        ReglaNegocioException e = assertThrows(ReglaNegocioException.class, () -> clientes.guardar(c));
        assertTrue(e.getMessage().contains("teléfono"));
    }

    @Test
    void pagoEnCeroONegativoSeRechaza() {
        assertThrows(ReglaNegocioException.class,
                () -> pagos.registrar(1L, BigDecimal.ZERO, MetodoPago.EFECTIVO, null));
        assertThrows(ReglaNegocioException.class,
                () -> pagos.registrar(1L, new BigDecimal("-50"), MetodoPago.EFECTIVO, null));
        assertThrows(ReglaNegocioException.class,
                () -> pagos.registrar(1L, null, MetodoPago.EFECTIVO, null));
    }

    @Test
    void pagoSinMetodoSeRechaza() {
        ReglaNegocioException e = assertThrows(ReglaNegocioException.class,
                () -> pagos.registrar(1L, new BigDecimal("100"), null, null));
        assertTrue(e.getMessage().contains("método"));
    }

    @Test
    void pedidoSinClienteSeRechaza() {
        Pedido p = new Pedido();
        p.setFechaEntrega(LocalDateTime.now().plusDays(1));
        ReglaNegocioException e = assertThrows(ReglaNegocioException.class, () -> pedidos.registrar(p));
        assertTrue(e.getMessage().contains("cliente"));
    }

    @Test
    void pedidoConEntregaPasadaSeRechaza() {
        Pedido p = conCliente();
        p.setFechaEntrega(LocalDateTime.now().minusHours(1));
        assertThrows(ReglaNegocioException.class, () -> pedidos.registrar(p));
    }

    @Test
    void pedidoSinProductosSeRechaza() {
        Pedido p = conCliente();
        p.setFechaEntrega(LocalDateTime.now().plusDays(1));
        ReglaNegocioException e = assertThrows(ReglaNegocioException.class, () -> pedidos.registrar(p));
        assertTrue(e.getMessage().contains("producto"));
    }

    @Test
    void editarPedidoSinRegistrarSeRechaza() {
        Pedido p = conCliente();
        assertThrows(ReglaNegocioException.class, () -> pedidos.actualizar(p));
    }

    private Pedido conCliente() {
        Cliente c = new Cliente("María López", "8888-8888");
        c.setId(1L);
        Pedido p = new Pedido();
        p.setCliente(c);
        return p;
    }
}
