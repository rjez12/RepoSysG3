package com.desarrollo.reposys.service;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.base.JRBasePrintText;
import net.sf.jasperreports.engine.export.ooxml.JRXlsxExporter;
import net.sf.jasperreports.engine.type.HorizontalTextAlignEnum;
import net.sf.jasperreports.engine.type.ModeEnum;
import net.sf.jasperreports.engine.type.VerticalTextAlignEnum;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.export.SimpleXlsxReportConfiguration;
import net.sf.jasperreports.pdf.JRPdfExporter;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;

final class TablaJasper {
    private static final int MARGEN = 32;
    private static final int ANCHO = 778;
    private static final int ALTO_FILA = 24;
    private static final int CABECERA = 104;
    private static final int FILAS_PDF = 18;

    private TablaJasper() {}

    static byte[] exportar(String titulo, String subtitulo, List<Columna> columnas, List<Object[]> filas,
                           FormatoReporte formato) {
        try {
            var documento = new JasperPrint();
            documento.setName(titulo);
            documento.setPageWidth(ANCHO + MARGEN * 2);
            boolean excel = formato == FormatoReporte.EXCEL;
            documento.setPageHeight(excel ? Math.max(200, CABECERA + (filas.size() + 1) * ALTO_FILA + MARGEN) : 595);
            documento.setLocaleCode("en_US");
            int capacidad = excel ? Math.max(1, filas.size()) : FILAS_PDF;
            for (int desde = 0; desde < Math.max(1, filas.size()); desde += capacidad) {
                int hasta = Math.min(desde + capacidad, filas.size());
                var pagina = new JRBasePrintPage();
                documento.addPage(pagina);
                texto(pagina, titulo, MARGEN, 25, ANCHO, 30, 18, true, Color.WHITE);
                texto(pagina, subtitulo, MARGEN, 59, ANCHO, 21, 11, false, Color.WHITE);
                int x = MARGEN;
                for (Columna columna : columnas) {
                    texto(pagina, columna.nombre(), x, 80, columna.ancho(), ALTO_FILA, 11, true, new Color(235, 224, 218));
                    x += columna.ancho();
                }
                if (filas.isEmpty()) {
                    texto(pagina, "Sin datos para los criterios seleccionados", MARGEN, CABECERA, ANCHO,
                            ALTO_FILA, 10, false, Color.WHITE);
                }
                for (int i = desde; i < hasta; i++) {
                    x = MARGEN;
                    Object[] valores = filas.get(i);
                    Color fondo = i % 2 == 0 ? Color.WHITE : new Color(249, 245, 241);
                    for (int col = 0; col < columnas.size(); col++) {
                        int ancho = columnas.get(col).ancho();
                        texto(pagina, valores[col], x, CABECERA + (i - desde) * ALTO_FILA,
                                ancho, ALTO_FILA, 10, false, fondo);
                        x += ancho;
                    }
                }
            }

            var salida = new ByteArrayOutputStream();
            var entrada = new SimpleExporterInput(documento);
            var destino = new SimpleOutputStreamExporterOutput(salida);
            if (excel) {
                var exportador = new JRXlsxExporter();
                var opciones = new SimpleXlsxReportConfiguration();
                opciones.setDetectCellType(true);
                opciones.setRemoveEmptySpaceBetweenRows(true);
                opciones.setRemoveEmptySpaceBetweenColumns(true);
                opciones.setWhitePageBackground(false);
                exportador.setConfiguration(opciones);
                exportador.setExporterInput(entrada);
                exportador.setExporterOutput(destino);
                exportador.exportReport();
            } else {
                var exportador = new JRPdfExporter();
                exportador.setExporterInput(entrada);
                exportador.setExporterOutput(destino);
                exportador.exportReport();
            }
            return salida.toByteArray();
        } catch (JRException error) {
            throw new IllegalStateException("No se pudo generar el reporte.", error);
        }
    }

    private static void texto(JRBasePrintPage pagina, Object valor, int x, int y, int ancho,
                              int alto, float tamano, boolean negrita, Color fondo) {
        var celda = new JRBasePrintText(null);
        celda.setX(x);
        celda.setY(y);
        celda.setWidth(ancho);
        celda.setHeight(alto);
        celda.setFontName("SansSerif");
        celda.setFontSize(tamano);
        celda.setBold(negrita);
        celda.setForecolor(new Color(54, 35, 33));
        celda.setBackcolor(fondo);
        celda.setMode(ModeEnum.OPAQUE);
        celda.setVerticalTextAlign(VerticalTextAlignEnum.MIDDLE);
        celda.setTextHeight(tamano + 2);
        celda.setLineSpacingFactor(1f);
        celda.getLineBox().setLeftPadding(5);
        celda.getLineBox().setRightPadding(5);
        if (valor instanceof Number numero) {
            celda.setValue(numero);
            celda.setValueClassName(valor.getClass().getName());
            celda.setPattern(valor instanceof BigDecimal ? "#,##0.00##" : "#,##0");
            celda.setLocaleCode("en_US");
            celda.setHorizontalTextAlign(HorizontalTextAlignEnum.RIGHT);
        }
        celda.setText(valor == null ? "" : valor.toString());
        pagina.addElement(celda);
    }

    record Columna(String nombre, int ancho) {}
}
