package com.desarrollo.reposys.controller;

import javafx.scene.Group;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Ilustraciones predeterminadas para productos sin foto propia. Se dibujan con la paleta de la
 * app según el nombre del producto (queque, cheesecake, tarta, galletas, brownies) y se guardan
 * en caché. Debe llamarse en el hilo de JavaFX.
 */
final class GaleriaPredeterminada {
    private static final double ANCHO = 250, ALTO = 192;
    private static final Color FONDO = Color.web("#F1E7DA");
    private static final Map<String, Image> CACHE = new HashMap<>();

    private GaleriaPredeterminada() {
    }

    static Image para(String nombreProducto) {
        String tipo = tipo(nombreProducto);
        return CACHE.computeIfAbsent(tipo, GaleriaPredeterminada::dibujar);
    }

    static String tipo(String nombre) {
        String n = nombre == null ? "" : Normalizer.normalize(nombre, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        if (n.contains("cheesecake")) return "cheesecake";
        if (n.contains("brownie")) return "brownies";
        if (n.contains("galleta")) return "galletas";
        if (n.contains("tarta") || n.contains("pie")) return "tarta";
        if (n.contains("queque") || n.contains("pastel") || n.contains("torta")) {
            return n.contains("chocolate") ? "queque-chocolate" : "queque";
        }
        return "pan";
    }

    private static Image dibujar(String tipo) {
        Group g = new Group(new Rectangle(ANCHO, ALTO, FONDO));
        g.getChildren().add(new Ellipse(125, 160, 95, 14) {{ setFill(Color.web("#2B1C17", 0.12)); }});
        switch (tipo) {
            case "queque" -> queque(g, "#F3D9A4", "#E3BD7C", "#FAF6EF");
            case "queque-chocolate" -> queque(g, "#6B3B28", "#4E2A1D", "#3A1F16");
            case "cheesecake" -> cheesecake(g);
            case "tarta" -> tarta(g);
            case "galletas" -> galletas(g);
            case "brownies" -> brownies(g);
            default -> pan(g);
        }
        SnapshotParameters p = new SnapshotParameters();
        p.setFill(FONDO);
        return g.snapshot(p, null);
    }

    private static void queque(Group g, String masa, String capa, String cubierta) {
        g.getChildren().addAll(
                rect(55, 75, 140, 80, masa),
                new Ellipse(125, 155, 70, 12) {{ setFill(Color.web(masa)); }},
                rect(55, 108, 140, 8, capa),
                new Ellipse(125, 75, 70, 16) {{ setFill(Color.web(cubierta)); }},
                rect(55, 75, 140, 14, cubierta),
                new Circle(125, 62, 9, Color.web("#A84B2A")));
        for (int x = 70; x <= 180; x += 22) g.getChildren().add(new Circle(x, 90, 6, Color.web(cubierta)));
    }

    private static void cheesecake(Group g) {
        g.getChildren().addAll(
                poly("#C98C55", 50, 150, 200, 150, 200, 138, 50, 138),
                poly("#FFF3D6", 50, 138, 200, 138, 200, 80, 50, 108),
                poly("#B83A3A", 50, 108, 200, 80, 200, 70, 50, 98),
                new Circle(150, 72, 9, Color.web("#D9534F")),
                new Circle(172, 68, 7, Color.web("#D9534F")));
    }

    private static void tarta(Group g) {
        g.getChildren().addAll(
                new Ellipse(125, 125, 95, 32) {{ setFill(Color.web("#C98C55")); }},
                new Ellipse(125, 118, 82, 25) {{ setFill(Color.web("#FAF6EF")); }});
        double[][] fresas = {{90, 112}, {115, 105}, {140, 108}, {162, 116}, {102, 126}, {128, 128}, {152, 128}};
        for (double[] f : fresas) {
            g.getChildren().addAll(new Ellipse(f[0], f[1], 11, 9) {{ setFill(Color.web("#C7372F")); }},
                    new Ellipse(f[0], f[1] - 8, 5, 2.5) {{ setFill(Color.web("#4E8A3E")); }});
        }
    }

    private static void galletas(Group g) {
        double[][] pos = {{80, 120}, {170, 120}, {125, 100}};
        for (double[] c : pos) {
            g.getChildren().add(new Circle(c[0], c[1], 38, Color.web("#D9A066")));
            g.getChildren().add(new Circle(c[0], c[1], 32, Color.web("#E9B57A")));
            for (int i = 0; i < 5; i++) {
                double a = i * 1.3;
                g.getChildren().add(new Circle(c[0] + Math.cos(a) * 16, c[1] + Math.sin(a) * 14, 4,
                        Color.web("#4E2A1D")));
            }
        }
    }

    private static void brownies(Group g) {
        double[][] pos = {{50, 95}, {130, 95}, {90, 60}};
        for (double[] b : pos) {
            g.getChildren().addAll(rect(b[0], b[1], 70, 55, "#4A2A1E"), rect(b[0], b[1], 70, 12, "#6B3B28"),
                    new Circle(b[0] + 20, b[1] + 30, 4, Color.web("#2B1C17")),
                    new Circle(b[0] + 48, b[1] + 38, 4, Color.web("#2B1C17")));
        }
    }

    private static void pan(Group g) {
        g.getChildren().add(new Ellipse(125, 110, 85, 45) {{ setFill(Color.web("#C98C55")); }});
        g.getChildren().add(new Ellipse(125, 104, 78, 36) {{ setFill(Color.web("#E3A867")); }});
        for (int x = 85; x <= 165; x += 26) {
            Line corte = new Line(x - 8, 92, x + 8, 116);
            corte.setStroke(Color.web("#A84B2A"));
            corte.setStrokeWidth(5);
            corte.setStrokeLineCap(StrokeLineCap.ROUND);
            g.getChildren().add(corte);
        }
    }

    private static Rectangle rect(double x, double y, double w, double h, String color) {
        return new Rectangle(x, y, w, h) {{ setFill(Color.web(color)); }};
    }

    private static Polygon poly(String color, double... puntos) {
        Polygon p = new Polygon(puntos);
        p.setFill(Color.web(color));
        return p;
    }
}
