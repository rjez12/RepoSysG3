package com.desarrollo.reposys.service;

import com.desarrollo.reposys.api.ProductoPublico;
import com.desarrollo.reposys.api.SupabaseApiClient;
import com.desarrollo.reposys.model.Producto;

import java.util.List;

/**
 * Publica en Supabase los productos activos para que el formulario web los ofrezca.
 * Es synchronized: publicar al guardar un producto y en el monitor nunca se pisan.
 */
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

    /** Lo último que se publicó con éxito; evita reenviar el catálogo si nada cambió. */
    private List<ProductoPublico> ultimoPublicado;

    /** @return cuántos productos quedaron publicados como activos */
    public synchronized int publicar() {
        vinculo.asegurar(); // nunca publicar el catálogo de una base distinta de la vinculada
        List<ProductoPublico> publicos = catalogoActual();
        supabase.publicarCatalogo(publicos);
        ultimoPublicado = publicos;
        return publicos.size();
    }

    /**
     * Publica sólo si el catálogo cambió desde la última publicación (lo usa el monitor).
     *
     * @return true si hubo que publicar
     */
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
        // Siempre 2 decimales: 560 y 560.00 son el mismo precio al comparar catálogos
        return new ProductoPublico(p.getId(), p.getNombre().trim(), descripcion,
                p.getPrecioVenta() == null ? null
                        : p.getPrecioVenta().setScale(2, java.math.RoundingMode.HALF_UP));
    }
}
