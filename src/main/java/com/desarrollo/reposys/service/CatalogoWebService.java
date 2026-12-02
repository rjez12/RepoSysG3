package com.desarrollo.reposys.service;

import com.desarrollo.reposys.api.ProductoPublico;
import com.desarrollo.reposys.api.SupabaseApiClient;
import com.desarrollo.reposys.model.Producto;

import java.util.List;

public class CatalogoWebService {

    private final SupabaseApiClient supabase;
    private final ProductoService productoService = new ProductoService();

    private final VinculoNube vinculo;

    public CatalogoWebService(SupabaseApiClient supabase) {
        this(supabase, new VinculoNube(supabase));
    }

    public CatalogoWebService(SupabaseApiClient supabase, VinculoNube vinculo) {
        this.supabase = supabase;
        this.vinculo = vinculo;
    }

    private List<ProductoPublico> ultimoPublicado;

    public synchronized int publicar() {
        vinculo.asegurar(); // nunca publicar el catálogo de una base distinta de la vinculada
        List<ProductoPublico> publicos = catalogoActual();
        supabase.publicarCatalogo(publicos);
        ultimoPublicado = publicos;
        return publicos.size();
    }

    public synchronized boolean publicarSiCambio() {
        vinculo.asegurar();
        List<ProductoPublico> publicos = catalogoActual();
        if (publicos.equals(ultimoPublicado)) {
            return false;
        }
        supabase.publicarCatalogo(publicos);
        ultimoPublicado = publicos;
        return true;
    }

    private List<ProductoPublico> catalogoActual() {
        return productoService.listarActivos().stream()
                .map(CatalogoWebService::aPublico)
                .toList();
    }

    static ProductoPublico aPublico(Producto p) {
        String descripcion = p.getDescripcion() == null || p.getDescripcion().isBlank()
                ? null : p.getDescripcion().trim();
        // Normalizar la escala del precio para comparar.
        String ruta = p.getImagenRuta();
        // Sólo rutas generadas por la app (id/uuid.ext); cualquier otra cosa no se publica.
        if (ruta == null || !ruta.matches("[0-9]+/[0-9a-f-]+\\.(png|jpg)")) ruta = null;
        return new ProductoPublico(p.getId(), p.getNombre().trim(), descripcion,
                p.getPrecioVenta() == null ? null
                        : p.getPrecioVenta().setScale(2, java.math.RoundingMode.HALF_UP), ruta);
    }
}
