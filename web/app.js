/*
 * Formulario web de pedidos de RepoSys.
 * Habla directamente con la API REST de Supabase usando la clave anon (pública):
 *   - lee el catálogo publicado por la app de escritorio (catalogo_publico)
 *   - crea pedidos en pedidos_en_linea (sólo INSERT; RLS no le deja leer pedidos)
 *   - consulta el estado por código mediante la Edge Function consultar-estado
 * Las mismas reglas se validan aquí (para avisar rápido) y en la base (que es la que manda).
 */
(function () {
    "use strict";

    const cfg = window.REPOSYS_CONFIG;
    const $ = (id) => document.getElementById(id);
    const ALFABETO = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // sin 0/O ni 1/I para dictarlo sin confusión
    const TELEFONO = /^[0-9 +\-]{7,20}$/;
    const CORREO = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;
    const ANTICIPACION_MS = 24 * 60 * 60 * 1000 + 10 * 60 * 1000; // un día y 10 min de margen
    const ESTADOS = {
        RECIBIDO: "Recibido, pendiente de revisión",
        IMPORTADO: "En revisión por la repostería",
        CONFIRMADO: "Confirmado",
        EN_PRODUCCION: "En preparación",
        LISTO: "¡Listo para entregar!",
        ENTREGADO: "Entregado",
        CANCELADO: "Cancelado",
        RECHAZADO: "No pudimos aceptarlo"
    };

    let catalogo = [];
    const dinero = new Intl.NumberFormat("es-NI", { minimumFractionDigits: 2, maximumFractionDigits: 2 });

    // ---------------------------------------------------------------- Arranque

    function iniciar() {
        if (!cfg || !cfg.supabaseUrl || cfg.supabaseUrl.includes("TU-PROYECTO")) {
            $("aviso-config").hidden = false;
            $("producto").innerHTML = '<option value="">No disponible</option>';
            return;
        }
        cfg.supabaseUrl = cfg.supabaseUrl.replace(/\/+$/, "");
        if (cfg.negocio) {
            $("marca").textContent = cfg.negocio;
            document.title = "Pedidos en línea · " + cfg.negocio;
        }
        $("pie").textContent = (cfg.negocio || "RepoSys") + " · Horario de entregas "
            + cfg.horaApertura + "–" + cfg.horaCierre
            + (cfg.telefonoNegocio ? " · Tel. " + cfg.telefonoNegocio : "");

        prepararFechaYHora();
        cargarCatalogo();

        $("producto").addEventListener("change", actualizarTotal);
        $("cantidad").addEventListener("input", actualizarTotal);
        $("fecha").addEventListener("change", () => limpiarError("fecha"));
        $("formulario").addEventListener("submit", enviar);
        $("form-consulta").addEventListener("submit", consultar);
        $("otro").addEventListener("click", nuevoPedido);
        $("copiar").addEventListener("click", copiarCodigo);
        ["nombre", "telefono", "correo", "direccion", "cantidad"].forEach(id =>
            $(id).addEventListener("input", () => limpiarError(id)));

        const ultimo = leerUltimoCodigo();
        if (ultimo) {
            $("codigo-consulta").value = ultimo;
        }
    }

    function encabezados(extra) {
        return Object.assign({
            apikey: cfg.supabaseAnonKey,
            Authorization: "Bearer " + cfg.supabaseAnonKey
        }, extra || {});
    }

    // ---------------------------------------------------------------- Catálogo

    async function cargarCatalogo() {
        const select = $("producto");
        try {
            const resp = await fetch(cfg.supabaseUrl
                + "/rest/v1/catalogo_publico?select=nombre,descripcion,precio&order=nombre.asc",
                { headers: encabezados() });
            if (!resp.ok) {
                throw new Error("HTTP " + resp.status);
            }
            catalogo = await resp.json();
        } catch (e) {
            select.innerHTML = '<option value="">No se pudo cargar el catálogo</option>';
            mostrarErrorEnvio("No pudimos cargar los productos. Revise su conexión y recargue la página.");
            return;
        }
        if (catalogo.length === 0) {
            select.innerHTML = '<option value="">No hay productos disponibles por ahora</option>';
            return;
        }
        select.innerHTML = '<option value="">Elija un producto…</option>';
        catalogo.forEach((p, i) => {
            const op = document.createElement("option");
            op.value = String(i);
            op.textContent = p.nombre + " · C$ " + dinero.format(Number(p.precio));
            select.appendChild(op);
        });
        select.disabled = false;
        $("enviar").disabled = false;
    }

    function productoElegido() {
        const i = $("producto").value;
        return i === "" ? null : catalogo[Number(i)];
    }

    function actualizarTotal() {
        const p = productoElegido();
        const cantidad = parseInt($("cantidad").value, 10);
        $("descripcion-producto").textContent = p && p.descripcion ? p.descripcion : "";
        limpiarError("producto");
        $("total").textContent = p && cantidad > 0
            ? "C$ " + dinero.format(Number(p.precio) * cantidad)
            : "—";
    }

    // ---------------------------------------------------------------- Fecha y hora

    function prepararFechaYHora() {
        const hora = $("hora");
        const [ha, ma] = cfg.horaApertura.split(":").map(Number);
        const [hc, mc] = cfg.horaCierre.split(":").map(Number);
        for (let m = ha * 60 + ma; m <= hc * 60 + mc; m += 30) {
            const texto = String(Math.floor(m / 60)).padStart(2, "0") + ":" + String(m % 60).padStart(2, "0");
            const op = document.createElement("option");
            op.value = texto;
            op.textContent = texto;
            if (texto === "10:00") {
                op.selected = true;
            }
            hora.appendChild(op);
        }
        // Primer día posible: mañana, o pasado mañana si ya no alcanza el día de anticipación
        const minimo = new Date(Date.now() + ANTICIPACION_MS);
        const ultimoHorario = new Date(minimo);
        ultimoHorario.setHours(hc, mc, 0, 0);
        if (minimo > ultimoHorario) {
            minimo.setDate(minimo.getDate() + 1);
        }
        $("fecha").min = fechaISO(minimo);
        $("fecha").value = fechaISO(minimo);
        const maximo = new Date();
        maximo.setMonth(maximo.getMonth() + 3);
        $("fecha").max = fechaISO(maximo);
    }

    function fechaISO(d) {
        return d.getFullYear() + "-" + String(d.getMonth() + 1).padStart(2, "0") + "-"
            + String(d.getDate()).padStart(2, "0");
    }

    function entregaElegida() {
        const f = $("fecha").value;
        const h = $("hora").value;
        if (!f || !h) {
            return null;
        }
        const [a, mes, d] = f.split("-").map(Number);
        const [hh, mm] = h.split(":").map(Number);
        return new Date(a, mes - 1, d, hh, mm, 0, 0); // hora local del cliente
    }

    // ---------------------------------------------------------------- Validación

    function validar() {
        let ok = true;
        const error = (id, msg) => {
            $("error-" + id).textContent = msg;
            $(id).setAttribute("aria-invalid", "true");
            if (ok) {
                $(id).focus();
            }
            ok = false;
        };
        if (!productoElegido()) {
            error("producto", "Elija un producto.");
        }
        const cantidad = parseInt($("cantidad").value, 10);
        if (!(cantidad >= 1 && cantidad <= 500)) {
            error("cantidad", "Entre 1 y 500.");
        }
        const entrega = entregaElegida();
        if (!entrega) {
            error("fecha", "Elija la fecha de entrega.");
        } else if (entrega.getTime() < Date.now() + ANTICIPACION_MS) {
            error("fecha", "Necesitamos al menos un día de anticipación. Elija otra fecha u hora.");
        }
        const nombre = $("nombre").value.trim();
        if (nombre.length < 2) {
            error("nombre", "Escriba su nombre.");
        }
        if (!TELEFONO.test($("telefono").value.trim())) {
            error("telefono", "Teléfono de 7 a 20 dígitos (puede usar espacios o guiones).");
        }
        const correo = $("correo").value.trim();
        if (correo && !CORREO.test(correo)) {
            error("correo", "Revise el correo o déjelo en blanco.");
        }
        const direccion = $("direccion").value.trim();
        if (!direccion || direccion.length > 200) {
            error("direccion", "Escriba su dirección (máximo 200 caracteres).");
        }
        return ok;
    }

    function limpiarError(id) {
        const e = $("error-" + id);
        if (e) {
            e.textContent = "";
        }
        $(id).removeAttribute("aria-invalid");
    }

    // ---------------------------------------------------------------- Envío

    async function enviar(evento) {
        evento.preventDefault();
        $("error-envio").hidden = true;
        if (!validar()) {
            return;
        }
        const boton = $("enviar");
        boton.disabled = true;
        boton.textContent = "Enviando…";

        const p = productoElegido();
        const pedido = {
            nombre_cliente: $("nombre").value.trim(),
            telefono: $("telefono").value.trim(),
            correo: $("correo").value.trim() || null,
            direccion: $("direccion").value.trim(),
            producto: p.nombre,
            cantidad: parseInt($("cantidad").value, 10),
            personalizacion: $("personalizacion").value.trim() || null,
            fecha_entrega: entregaElegida().toISOString(),
            notas: $("notas").value.trim() || null
        };

        try {
            // Si por azar el código ya existe (409), se genera otro y se reintenta
            for (let intento = 1; intento <= 3; intento++) {
                pedido.codigo = generarCodigo();
                const resp = await fetch(cfg.supabaseUrl + "/rest/v1/pedidos_en_linea", {
                    method: "POST",
                    headers: encabezados({ "Content-Type": "application/json", Prefer: "return=minimal" }),
                    body: JSON.stringify(pedido)
                });
                if (resp.status === 201 || resp.status === 204) {
                    mostrarConfirmacion(pedido, p);
                    return;
                }
                const cuerpo = await resp.json().catch(() => ({}));
                if (resp.status === 409 && intento < 3) {
                    continue;
                }
                throw new Error(mensajeAmigable(cuerpo));
            }
        } catch (e) {
            mostrarErrorEnvio(e.message && !e.message.startsWith("Failed to fetch")
                ? e.message
                : "No pudimos enviar su pedido. Revise su conexión e inténtelo de nuevo.");
        } finally {
            boton.disabled = false;
            boton.textContent = "Enviar pedido";
        }
    }

    function mensajeAmigable(cuerpo) {
        const m = (cuerpo && (cuerpo.message || cuerpo.details)) || "";
        if (m.includes("no está disponible")) {
            return m + " Recargue la página para ver el catálogo actualizado.";
        }
        if (m.includes("ck_entrega_futura")) {
            return "La entrega debe ser con al menos un día de anticipación.";
        }
        if (m.includes("telefono")) {
            return "Revise el número de teléfono.";
        }
        if (m.includes("correo")) {
            return "Revise el correo electrónico.";
        }
        if (m.includes("ck_pedido_web_direccion")) {
            return "Revise la dirección. Debe tener entre 1 y 200 caracteres.";
        }
        return "No pudimos registrar su pedido. Revise los datos e inténtelo de nuevo.";
    }

    function generarCodigo() {
        const azar = new Uint32Array(8);
        crypto.getRandomValues(azar);
        return Array.from(azar, n => ALFABETO[n % ALFABETO.length]).join("");
    }

    function mostrarErrorEnvio(texto) {
        const a = $("error-envio");
        a.textContent = texto;
        a.hidden = false;
    }

    // ---------------------------------------------------------------- Confirmación

    function mostrarConfirmacion(pedido, producto) {
        guardarUltimoCodigo(pedido.codigo);
        $("conf-nombre").textContent = pedido.nombre_cliente.split(" ")[0];
        $("conf-codigo").textContent = pedido.codigo;
        $("conf-telefono").textContent = pedido.telefono;
        const entrega = new Date(pedido.fecha_entrega);
        const filas = [
            ["Producto", pedido.cantidad + " × " + producto.nombre],
            ["Total estimado", "C$ " + dinero.format(Number(producto.precio) * pedido.cantidad)],
            ["Entrega", entrega.toLocaleDateString("es-NI", { weekday: "long", day: "numeric", month: "long" })
                + ", " + entrega.toLocaleTimeString("es-NI", { hour: "2-digit", minute: "2-digit" })]
        ];
        if (pedido.personalizacion) {
            filas.push(["Personalización", pedido.personalizacion]);
        }
        const dl = $("conf-resumen");
        dl.replaceChildren();
        filas.forEach(([k, v]) => {
            const dt = document.createElement("dt");
            dt.textContent = k;
            const dd = document.createElement("dd");
            dd.textContent = v;
            dl.append(dt, dd);
        });
        $("codigo-consulta").value = pedido.codigo;
        $("seccion-pedido").hidden = true;
        $("seccion-confirmacion").hidden = false;
        $("seccion-confirmacion").scrollIntoView({ behavior: "smooth", block: "start" });
    }

    function nuevoPedido() {
        $("formulario").reset();
        prepararFechaYHoraSinDuplicar();
        actualizarTotal();
        $("seccion-confirmacion").hidden = true;
        $("seccion-pedido").hidden = false;
        $("producto").focus();
    }

    function prepararFechaYHoraSinDuplicar() {
        $("hora").replaceChildren();
        prepararFechaYHora();
    }

    async function copiarCodigo() {
        try {
            await navigator.clipboard.writeText($("conf-codigo").textContent);
            $("copiar").textContent = "¡Copiado!";
            setTimeout(() => { $("copiar").textContent = "Copiar código"; }, 2000);
        } catch (e) {
            $("copiar").textContent = "Selecciónelo y cópielo";
        }
    }

    // ---------------------------------------------------------------- Consulta

    async function consultar(evento) {
        evento.preventDefault();
        const salida = $("resultado-consulta");
        const codigo = $("codigo-consulta").value.trim().toUpperCase();
        if (!/^[A-Z0-9]{8}$/.test(codigo)) {
            salida.innerHTML = '<div class="aviso aviso-error">El código tiene 8 letras o números.</div>';
            return;
        }
        salida.textContent = "Consultando…";
        try {
            const resp = await fetch(cfg.supabaseUrl + "/functions/v1/consultar-estado?codigo="
                + encodeURIComponent(codigo), { headers: encabezados() });
            if (resp.status === 404) {
                const cuerpo = await resp.json().catch(() => null);
                salida.innerHTML = "";
                salida.appendChild(aviso(cuerpo && cuerpo.encontrado === false
                    ? "No encontramos un pedido con el código " + codigo + "."
                    : "La consulta de pedidos todavía no está disponible.", "aviso-error"));
                return;
            }
            if (!resp.ok) {
                throw new Error("HTTP " + resp.status);
            }
            mostrarEstado(await resp.json());
        } catch (e) {
            salida.innerHTML = "";
            salida.appendChild(aviso("No pudimos consultar su pedido. Inténtelo en un momento.", "aviso-error"));
        }
    }

    function mostrarEstado(datos) {
        const salida = $("resultado-consulta");
        salida.replaceChildren();
        const estado = document.createElement("p");
        const pildora = document.createElement("span");
        pildora.className = "estado";
        pildora.textContent = ESTADOS[datos.estado] || datos.estado;
        estado.append("Estado: ", pildora);
        salida.appendChild(estado);
        if (datos.producto) {
            const p = document.createElement("p");
            p.textContent = (datos.cantidad ? datos.cantidad + " × " : "") + datos.producto
                + (datos.fecha_entrega ? " · entrega " + new Date(datos.fecha_entrega)
                    .toLocaleString("es-NI", { dateStyle: "medium", timeStyle: "short" }) : "");
            salida.appendChild(p);
        }
        if (datos.motivo_rechazo) {
            salida.appendChild(aviso(datos.motivo_rechazo, "aviso-error"));
        }
    }

    function aviso(texto, clase) {
        const d = document.createElement("div");
        d.className = "aviso " + clase;
        d.textContent = texto;
        return d;
    }

    // ---------------------------------------------------------------- Recordar el último código

    function guardarUltimoCodigo(codigo) {
        try { localStorage.setItem("reposys.ultimoCodigo", codigo); } catch (e) { /* modo privado */ }
    }

    function leerUltimoCodigo() {
        try { return localStorage.getItem("reposys.ultimoCodigo"); } catch (e) { return null; }
    }

    iniciar();
})();
