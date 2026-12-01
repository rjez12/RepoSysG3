package com.desarrollo.reposys.service;

import com.desarrollo.reposys.api.TipoCambioApiClient;
import com.desarrollo.reposys.dao.ReporteDAO;
import com.desarrollo.reposys.database.JPAUtil;
import com.desarrollo.reposys.util.Formato;

import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static com.desarrollo.reposys.service.TablaJasper.Columna;

public final class JasperReporteService implements ReporteService {
    private final PedidoService pedidos = new PedidoService();
    private final ListaComprasService compras = new ListaComprasService();
    private final TipoCambioApiClient cambios = new TipoCambioApiClient();
    private final ReporteDAO dao = new ReporteDAO();

    @Override
    public byte[] comprobantePago(Long pedidoId, FormatoReporte formato) {
        if (pedidoId == null || pedidoId <= 0) throw new ReglaNegocioException("Indique un número de pedido válido.");
        var pedido = pedidos.buscarCompleto(pedidoId);
        if (pedido.getPagos().isEmpty()) throw new ReglaNegocioException("El pedido no tiene pagos registrados.");
        var filas = pedido.getPagos().stream()
                .sorted(Comparator.comparing(com.desarrollo.reposys.model.Pago::getFecha))
                .map(p -> new Object[]{p.getId(), Formato.fechaHora(p.getFecha()), p.getMetodo().name(),
                        p.getReferencia(), p.getMonto()}).toList();
        return TablaJasper.exportar("Comprobante de pago · Pedido #" + pedidoId,
                pedido.getCliente().getNombre() + "  ·  Total " + Formato.cordobas(pedido.getTotal())
                        + "  ·  Pagado " + Formato.cordobas(pedido.getTotalPagado())
                        + "  ·  Saldo " + Formato.cordobas(pedido.getSaldo()),
                List.of(new Columna("Pago", 65), new Columna("Fecha", 148), new Columna("Método", 140),
                        new Columna("Referencia", 295), new Columna("Monto C$", 130)), filas, formato);
    }

    @Override
    public byte[] pedidosPorFechas(LocalDate desde, LocalDate hasta, FormatoReporte formato) {
        validarFechas(desde, hasta);
        var pedidos = JPAUtil.consulta(em -> dao.pedidosPorEntrega(em, desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay()));
        var filas = pedidos.stream().map(f -> new Object[]{f[0], f[1], Formato.fechaHora((java.time.LocalDateTime) f[2]),
                Formato.estado((com.desarrollo.reposys.model.EstadoPedido) f[3]), f[4], f[5]}).toList();
        return TablaJasper.exportar("Pedidos por fechas", "Fechas de entrega · " + periodo(desde, hasta),
                List.of(new Columna("Pedido", 70), new Columna("Cliente", 208), new Columna("Entrega", 140),
                        new Columna("Estado", 120), new Columna("Total C$", 120), new Columna("Pagado C$", 120)),
                filas, formato);
    }

    @Override
    public byte[] listaCompras(FormatoReporte formato) {
        var lista = compras.generar();
        var tasa = cambios.obtener();
        var monto = compras.costoTotal(lista);
        var filas = lista.stream().map(i -> new Object[]{i.ingrediente().getNombre(), i.ingrediente().getUnidad().getSimbolo(),
                i.requeridoPorPedidos(), i.existencia(), i.cantidadAComprar(), i.costoEstimado()}).toList();
        return TablaJasper.exportar("Lista de compras", "Total " + Formato.cordobas(monto)
                        + "  ·  " + Formato.dolares(monto.divide(tasa.cordobasPorDolar(), 2, RoundingMode.HALF_UP))
                        + (tasa.enLinea() ? "" : "  ·  Tasa de respaldo"),
                List.of(new Columna("Ingrediente", 228), new Columna("Unidad", 75), new Columna("Requerido", 115),
                        new Columna("Existencia", 115), new Columna("Comprar", 115), new Columna("Costo C$", 130)),
                filas, formato);
    }

    @Override
    public byte[] ventasPorProducto(LocalDate desde, LocalDate hasta, FormatoReporte formato) {
        validarFechas(desde, hasta);
        var ventas = JPAUtil.consulta(em -> dao.ventasPorProducto(em, desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay()));
        return TablaJasper.exportar("Ventas por producto", "Pedidos entregados · " + periodo(desde, hasta),
                List.of(new Columna("Producto", 388), new Columna("Unidades vendidas", 185), new Columna("Ventas C$", 205)),
                ventas, formato);
    }

    private static void validarFechas(LocalDate desde, LocalDate hasta) {
        if (desde == null || hasta == null || hasta.isBefore(desde)) {
            throw new ReglaNegocioException("Seleccione un rango de fechas válido.");
        }
    }

    private static String periodo(LocalDate desde, LocalDate hasta) {
        var fecha = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT);
        return fecha.format(desde) + " a " + fecha.format(hasta);
    }
}
