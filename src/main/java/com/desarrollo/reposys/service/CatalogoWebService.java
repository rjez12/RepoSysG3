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

    public CatalogoWebService(SupabaseApiClient supabase) {
        this.supabase = supabase;
    }

    /** @return cuántos productos quedaron publicados como activos */
    public synchronized int publicar() {
        List<ProductoPublico> publicos = productoService.listarActivos().stream()
                .map(CatalogoWebService::aPublico)
                .toList();
        supabase.publicarCatalogo(publicos);
        return publicos.size();
    }

    static ProductoPublico aPublico(Producto p) {
        String descripcion = p.getDescripcion() == null || p.getDescripcion().isBlank()
                ? null : p.getDescripcion().trim();
        return new ProductoPublico(p.getId(), p.getNombre().trim(), descripcion, p.getPrecioVenta());
    }
}
