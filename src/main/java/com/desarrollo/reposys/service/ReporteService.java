package com.desarrollo.reposys.service;

import java.time.LocalDate;

public interface ReporteService {
    byte[] comprobantePago(Long pedidoId, FormatoReporte formato);

    byte[] pedidosPorFechas(LocalDate desde, LocalDate hasta, FormatoReporte formato);

    byte[] listaCompras(FormatoReporte formato);

    byte[] ventasPorProducto(LocalDate desde, LocalDate hasta, FormatoReporte formato);
}
