package com.desarrollo.reposys.service;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

class TablaJasperTest {
    private final List<TablaJasper.Columna> columnas =
            List.of(new TablaJasper.Columna("Producto", 600), new TablaJasper.Columna("Monto C$", 178));
    private final List<Object[]> filas = List.<Object[]>of(new Object[]{"Azúcar", new BigDecimal("15.75")});

    @Test
    void generaUnPdfValidoParaDatosYReportesVacios() {
        for (var datos : List.of(filas, List.<Object[]>of())) {
            byte[] pdf = TablaJasper.exportar("Reporte", "Detalle", columnas, datos, FormatoReporte.PDF);
            assertTrue(new String(pdf, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF-"));
        }
    }

    @Test
    void excelConservaLosMontosComoNumeros() throws Exception {
        byte[] xlsx = TablaJasper.exportar("Reporte", "Detalle", columnas, filas, FormatoReporte.EXCEL);
        try (var zip = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            String hoja = null;
            for (var entrada = zip.getNextEntry(); entrada != null; entrada = zip.getNextEntry()) {
                if (entrada.getName().equals("xl/worksheets/sheet1.xml")) {
                    hoja = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                    break;
                }
            }
            assertNotNull(hoja);
            assertTrue(hoja.contains("<v>15.75</v>"), hoja);
        }
    }
}
