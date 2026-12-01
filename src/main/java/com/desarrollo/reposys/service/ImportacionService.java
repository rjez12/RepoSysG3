package com.desarrollo.reposys.service;

import com.desarrollo.reposys.api.PedidoEnLinea;
import com.desarrollo.reposys.api.SupabaseApiClient;
import com.desarrollo.reposys.dao.ClienteDAO;
import com.desarrollo.reposys.dao.PedidoDAO;
import com.desarrollo.reposys.database.JPAUtil;
import com.desarrollo.reposys.model.Cliente;
import com.desarrollo.reposys.model.EstadoPedido;
import com.desarrollo.reposys.model.Pedido;
import com.desarrollo.reposys.model.Producto;
import jakarta.persistence.PersistenceException;

import java.text.Normalizer;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Trae los pedidos enviados desde la web (Supabase) y los registra como pedidos locales.
 *
 * <p>Cada pedido web termina en uno de tres resultados:</p>
 * <ul>
 *   <li><b>importado</b>: se registró por {@link PedidoService#registrar} (mismas validaciones
 *       que en el mostrador) y en la web queda IMPORTADO con el número local;</li>
 *   <li><b>rechazado</b>: no se puede atender (producto inexistente, fecha inválida…) y en la
 *       web queda RECHAZADO con el motivo, que el cliente ve al consultar su código;</li>
 *   <li><b>pendiente</b>: falló la red o la base local; sigue RECIBIDO y se reintenta después.</li>
 * </ul>
 * La columna única pedidos.codigo_web impide duplicados aunque la red falle a la mitad.
 */
public class ImportacionService {

    public record PedidoImportado(String codigo, Long pedidoLocalId, String cliente) {
    }

    public record PedidoRechazado(String codigo, String motivo) {
    }

    public record Resultado(List<PedidoImportado> importados, List<PedidoRechazado> rechazados,
                            List<String> errores) {
        public boolean sinNovedades() {
            return importados.isEmpty() && rechazados.isEmpty() && errores.isEmpty();
        }
    }

    private final SupabaseApiClient supabase;
    private final PedidoService pedidoService = new PedidoService();
    private final ProductoService productoService = new ProductoService();
    private final ClienteService clienteService = new ClienteService();
    private final ClienteDAO clienteDAO = new ClienteDAO();
    private final PedidoDAO pedidoDAO = new PedidoDAO();

    private final VinculoNube vinculo;

    public ImportacionService(SupabaseApiClient supabase) {
        this(supabase, new VinculoNube(supabase));
    }

    public ImportacionService(SupabaseApiClient supabase, VinculoNube vinculo) {
        this.supabase = supabase;
        this.vinculo = vinculo;
    }

    /**
     * Importa todos los pedidos RECIBIDOS. Es synchronized para que la importación manual
     * y el monitor en segundo plano nunca procesen la misma lista al mismo tiempo.
     */
    public synchronized Resultado importarRecibidos() {
        List<PedidoImportado> importados = new ArrayList<>();
        List<PedidoRechazado> rechazados = new ArrayList<>();
        List<String> errores = new ArrayList<>();

        vinculo.asegurar(); // nunca importar a una base distinta de la vinculada
        List<PedidoEnLinea> recibidos = supabase.listarRecibidos();
        if (recibidos.isEmpty()) {
            return new Resultado(importados, rechazados, errores);
        }
        List<Producto> catalogo = productoService.listarActivos();

        for (PedidoEnLinea web : recibidos) {
            try {
                Optional<Long> yaImportado = JPAUtil.consulta(em ->
                        pedidoDAO.buscarPorCodigoWeb(em, web.codigo()).map(Pedido::getId));
                if (yaImportado.isPresent()) {
                    // Se registró en un intento anterior pero no llegó a marcarse en la web
                    supabase.marcarImportado(web.id(), yaImportado.get());
                    continue;
                }
                Optional<Producto> producto = buscarProducto(catalogo, web.producto());
                if (producto.isEmpty()) {
                    rechazar(web, "El producto «" + web.producto() + "» no está disponible en el catálogo.",
                            rechazados);
                    continue;
                }
                Pedido pedido;
                Long idLocal;
                try {
                    pedido = construirPedido(web, clienteDe(web), producto.get());
                    idLocal = pedidoService.registrar(pedido).getId();
                } catch (ReglaNegocioException e) {
                    // Las mismas reglas del mostrador: fecha pasada, teléfono inválido, etc.
                    rechazar(web, e.getMessage(), rechazados);
                    continue;
                } catch (PersistenceException e) {
                    boolean duplicado = JPAUtil.consulta(em ->
                            pedidoDAO.buscarPorCodigoWeb(em, web.codigo()).isPresent());
                    if (!duplicado) {
                        throw e; // error real de la base: se informa y se reintenta después
                    }
                    continue; // otro equipo lo importó en este mismo instante
                }
                supabase.marcarImportado(web.id(), idLocal);
                importados.add(new PedidoImportado(web.codigo(), idLocal, pedido.getCliente().getNombre()));
            } catch (RuntimeException e) {
                // Sin red o base caída: el pedido sigue RECIBIDO y se reintenta en la próxima vuelta
                errores.add(web.codigo() + ": " + e.getMessage());
            }
        }
        return new Resultado(importados, rechazados, errores);
    }

    /**
     * Refleja en la web el estado actual de un pedido local que vino de la web.
     * No hace nada si el pedido se registró en el mostrador.
     */
    public void sincronizarEstado(Long pedidoLocalId) {
        vinculo.asegurar();
        Optional<Pedido> pedido = JPAUtil.consulta(em -> pedidoDAO.buscarPorId(em, pedidoLocalId));
        pedido.filter(p -> p.getCodigoWeb() != null)
                .ifPresent(p -> supabase.actualizarEstado(pedidoLocalId, estadoWeb(p.getEstado())));
    }

    /**
     * Corrige en la web los pedidos cuyo estado no coincide con el local (por ejemplo, si se
     * confirmó sin internet). La base local manda: es la que registra el trabajo real.
     *
     * @return cuántos pedidos se corrigieron
     */
    public synchronized int conciliarEstados() {
        vinculo.asegurar();
        java.util.Map<Long, String> enLaWeb = supabase.estadosWebAbiertos();
        java.util.Map<Long, EstadoPedido> locales = JPAUtil.consulta(em ->
                pedidoDAO.estadosPorIds(em, enLaWeb.keySet()));
        int corregidos = 0;
        for (var local : locales.entrySet()) {
            String esperado = estadoWeb(local.getValue());
            if (!esperado.equals(enLaWeb.get(local.getKey()))) {
                supabase.actualizarEstado(local.getKey(), esperado);
                corregidos++;
            }
        }
        return corregidos;
    }

    // ------------------------------------------------------------------ Reglas de conversión

    /** El cliente se reconoce por su teléfono; si es nuevo se registra con los datos del formulario. */
    private Cliente clienteDe(PedidoEnLinea web) {
        String direccion = vacioANulo(web.direccion());
        Cliente existente = JPAUtil.transaccion(em -> {
            Cliente cliente = clienteDAO.buscarPorTelefono(em, web.telefono()).orElse(null);
            if (cliente != null && direccion != null) {
                clienteDAO.completarDireccion(em, cliente.getId(), direccion);
                em.refresh(cliente);
            }
            return cliente;
        });
        if (existente != null) {
            return existente;
        }
        Cliente nuevo = new Cliente(web.nombreCliente(), web.telefono());
        nuevo.setDireccion(direccion);
        nuevo.setNotas(web.correo() == null ? "Registrado desde la web"
                : "Registrado desde la web · " + web.correo());
        return clienteService.guardar(nuevo);
    }

    static Pedido construirPedido(PedidoEnLinea web, Cliente cliente, Producto producto) {
        Pedido pedido = new Pedido();
        pedido.setCliente(cliente);
        pedido.setCodigoWeb(web.codigo());
        pedido.setFechaEntrega(web.fechaEntrega().atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime());
        pedido.agregarDetalle(producto, web.cantidad(), vacioANulo(web.personalizacion()));
        StringBuilder notas = new StringBuilder("Pedido web ").append(web.codigo());
        if (web.correo() != null && !web.correo().isBlank()) {
            notas.append(" · ").append(web.correo());
        }
        String direccion = vacioANulo(web.direccion());
        if (direccion != null) {
            notas.append("\nDirección indicada: ").append(direccion);
        }
        if (web.notas() != null && !web.notas().isBlank()) {
            notas.append("\n").append(web.notas().trim());
        }
        pedido.setNotas(notas.toString());
        return pedido;
    }

    /** Coincidencia sin distinguir mayúsculas, tildes ni espacios repetidos. */
    static Optional<Producto> buscarProducto(List<Producto> catalogo, String nombre) {
        String buscado = normalizar(nombre);
        return catalogo.stream().filter(p -> normalizar(p.getNombre()).equals(buscado)).findFirst();
    }

    static String normalizar(String texto) {
        if (texto == null) {
            return "";
        }
        String sinTildes = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sinTildes.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
    }

    /** PENDIENTE local equivale a IMPORTADO en la web: llegó, pero aún no se confirma. */
    static String estadoWeb(EstadoPedido estado) {
        return estado == EstadoPedido.PENDIENTE ? "IMPORTADO" : estado.name();
    }

    private void rechazar(PedidoEnLinea web, String motivo, List<PedidoRechazado> rechazados) {
        supabase.marcarRechazado(web.id(), motivo);
        rechazados.add(new PedidoRechazado(web.codigo(), motivo));
    }

    private static String vacioANulo(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
