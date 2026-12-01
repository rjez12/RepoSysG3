package com.desarrollo.reposys.service;

import com.desarrollo.reposys.api.PedidoEnLinea;
import com.desarrollo.reposys.model.Cliente;
import com.desarrollo.reposys.model.EstadoPedido;
import com.desarrollo.reposys.model.Pedido;
import com.desarrollo.reposys.model.Producto;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Reglas de conversión de un pedido web a un pedido local (sin base de datos ni red). */
class ImportacionServiceTest {

    private static Producto producto(String nombre, String precio) {
        Producto p = new Producto();
        p.setNombre(nombre);
        p.setPrecioVenta(new BigDecimal(precio));
        p.setUnidadesPorHorneada(1);
        return p;
    }

    private static PedidoEnLinea web(String producto, String correo, String direccion, String notas) {
        return new PedidoEnLinea(5, "AB12CD34", "Ana López", "8888-1234", correo, direccion, producto, 2,
                "Feliz cumpleaños", OffsetDateTime.parse("2026-12-05T16:30:00Z"), notas, "RECIBIDO",
                null, OffsetDateTime.parse("2026-12-01T10:00:00Z"));
    }

    @Test
    void encuentraElProductoSinImportarTildesNiMayusculas() {
        List<Producto> catalogo = List.of(producto("Queque de vainilla", "480"), producto("Pastel de Limón", "600"));

        assertEquals("Pastel de Limón",
                ImportacionService.buscarProducto(catalogo, "  pastel   de limon ").orElseThrow().getNombre());
        assertTrue(ImportacionService.buscarProducto(catalogo, "Pastel de fresa").isEmpty());
        assertTrue(ImportacionService.buscarProducto(catalogo, null).isEmpty());
    }

    @Test
    void construyeElPedidoConElCodigoWebYLaHoraLocal() {
        Cliente ana = new Cliente("Ana López", "8888-1234");
        Pedido p = ImportacionService.construirPedido(web("Pastel", "ana@correo.com", " Barrio San José ", " Sin nueces "),
                ana, producto("Pastel", "800"));

        assertEquals("AB12CD34", p.getCodigoWeb());
        assertSame(ana, p.getCliente());
        assertEquals(OffsetDateTime.parse("2026-12-05T16:30:00Z")
                .atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime(), p.getFechaEntrega());
        assertEquals(1, p.getDetalles().size());
        assertEquals(2, p.getDetalles().get(0).getCantidad());
        assertEquals("Feliz cumpleaños", p.getDetalles().get(0).getPersonalizacion());
        assertEquals(0, new BigDecimal("1600").compareTo(p.getTotal()));
        assertEquals("Pedido web AB12CD34 · ana@correo.com\nDirección indicada: Barrio San José\nSin nueces", p.getNotas());
    }

    @Test
    void notasSinCorreoNiComentarios() {
        Pedido p = ImportacionService.construirPedido(web("Pastel", null, null, "  "),
                new Cliente("Ana", "8888-1234"), producto("Pastel", "800"));
        assertEquals("Pedido web AB12CD34", p.getNotas());
    }

    @Test
    void pendienteLocalSeMuestraComoImportadoEnLaWeb() {
        assertEquals("IMPORTADO", ImportacionService.estadoWeb(EstadoPedido.PENDIENTE));
        assertEquals("EN_PRODUCCION", ImportacionService.estadoWeb(EstadoPedido.EN_PRODUCCION));
        assertEquals("LISTO", ImportacionService.estadoWeb(EstadoPedido.LISTO));
    }
}
