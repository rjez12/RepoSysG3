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
    // Nicaragua: 8 dígitos; fijos empiezan con 2, celulares con 5, 7 u 8
    // Barrios, residenciales y colonias conocidos de Managua (para sugerir y reconocer)
    const BARRIOS = [
        "Altamira", "Altamira d'Este", "Bello Horizonte", "Bolonia", "Batahola Norte", "Batahola Sur",
        "Ciudad Jardín", "Colonia Centroamérica", "Colonia Los Robles", "Colonia Máximo Jerez",
        "Colonia Nicarao", "Colonia Primero de Mayo", "Colonia Tenderí", "Linda Vista", "Los Robles",
        "Las Colinas", "Las Palmas", "Las Brisas", "Monseñor Lezcano", "Reparto San Juan",
        "Villa Fontana", "Villa Libertad", "Villa Venezuela", "Villa Flor", "Villa Reconciliación",
        "Ciudad Sandino", "Ciudad Belén", "Jardines de Veracruz", "Las Mercedes", "Larreynaga",
        "Barrio Riguero", "Barrio San Judas", "Barrio Santa Ana", "Barrio Martha Quezada",
        "Barrio Campo Bruce", "Barrio Hialeah", "Barrio Jorge Dimitrov", "Barrio Acahualinca",
        "Barrio Open Tres", "Barrio Américas", "Américas Uno", "Américas Dos", "Américas Tres",
        "Américas Cuatro", "Residencial Los Robles", "Residencial Lomas de Monserrat",
        "Residencial Santo Domingo", "Residencial Las Colinas", "Residencial Bolonia",
        "Residencial Pancasán", "Residencial Planes de Altamira", "Residencial Villa Fontana",
        "Carretera a Masaya", "Carretera Norte", "Carretera Sur", "Pista Suburbana",
        "Km 8 Carretera Sur", "Sabana Grande", "Waspán", "Santo Domingo", "Lomas de Guadalupe",
        "Reparto Schick", "Rubenia", "Memorial Sandino", "Cristo Rey", "Barrio Monseñor Lezcano",
        "Los Laureles", "Camino de Oriente", "Altos de Santo Domingo", "Bosques de Altamira",
        "Barrio La Fuente", "Barrio Ducualí", "Barrio Domitila Lugo", "Colonia Miguel Bonilla",
        "Colonia 14 de Septiembre", "Colonia Independencia", "Mercado Oriental", "Mercado Huembes",
        "Mercado Roberto Huembes", "Mercado Israel Lewites", "Mercado Iván Montenegro",
        "Metrocentro", "Galerías Santo Domingo", "Plaza Inter", "Rotonda El Güegüense",
        "Rotonda Rubén Darío", "Rotonda Jean Paul Genie", "Rotonda Bello Horizonte",
        "Rotonda Cristo Rey", "Rotonda Santo Domingo", "UCA", "UNI", "UNAN Managua"
    ];

    const TELEFONO = /^[2578]\d{3}-\d{4}$/;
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

    // Arranque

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
        $("telefono").addEventListener("input", formatearTelefono);
        $("direccion").addEventListener("input", reconocerDireccion);
        $("barrios-managua").innerHTML = BARRIOS.map(b => "<option value=\"" + b + ", \">").join("");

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

    // Catálogo

    async function cargarCatalogo() {
        const select = $("producto");
        try {
            const base = cfg.supabaseUrl + "/rest/v1/catalogo_publico?order=nombre.asc&select=nombre,descripcion,precio";
            let resp = await fetch(base + ",imagen_ruta", { headers: encabezados() });
            if (resp.status === 400) {
                // Supabase sin la migración 008: el catálogo funciona igual, sin fotos.
                resp = await fetch(base, { headers: encabezados() });
            }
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
        mostrarGaleria();
    }

    // Galería: foto (o inicial) de cada producto; al tocarla se elige en la lista.

    function urlFoto(p) {
        return p.imagen_ruta && /^[0-9]+\/[0-9a-f-]+\.(png|jpg)$/.test(p.imagen_ruta)
            ? cfg.supabaseUrl + "/storage/v1/object/public/productos/" + p.imagen_ruta
            : null;
    }

    function portada(p) {
        const caja = document.createElement("span");
        caja.className = "galeria-foto";
        const inicial = () => {
            caja.innerHTML = ilustracion(p.nombre);
            caja.classList.add("sin-foto");
        };
        const url = urlFoto(p);
        if (url) {
            const img = document.createElement("img");
            img.src = url;
            img.alt = "";
            img.loading = "lazy";
            img.addEventListener("error", () => { img.remove(); inicial(); });
            caja.appendChild(img);
        } else {
            inicial();
        }
        return caja;
    }

    // Las mismas ilustraciones que la app de escritorio usa para productos sin foto.
    function ilustracion(nombre) {
        const n = nombre.normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase();
        const r = (x, y, w, h, c) => `<rect x="${x}" y="${y}" width="${w}" height="${h}" fill="${c}"/>`;
        const e = (x, y, rx, ry, c) => `<ellipse cx="${x}" cy="${y}" rx="${rx}" ry="${ry}" fill="${c}"/>`;
        let dibujo;
        if (n.includes("cheesecake")) {
            dibujo = `<polygon points="50,150 200,150 200,138 50,138" fill="#C98C55"/>`
                + `<polygon points="50,138 200,138 200,80 50,108" fill="#FFF3D6"/>`
                + `<polygon points="50,108 200,80 200,70 50,98" fill="#B83A3A"/>`
                + e(150, 72, 9, 9, "#D9534F") + e(172, 68, 7, 7, "#D9534F");
        } else if (n.includes("brownie")) {
            dibujo = [[50, 95], [130, 95], [90, 60]].map(([x, y]) => r(x, y, 70, 55, "#4A2A1E")
                + r(x, y, 70, 12, "#6B3B28") + e(x + 20, y + 30, 4, 4, "#2B1C17") + e(x + 48, y + 38, 4, 4, "#2B1C17")).join("");
        } else if (n.includes("galleta")) {
            dibujo = [[80, 120], [170, 120], [125, 100]].map(([x, y]) => e(x, y, 38, 38, "#D9A066") + e(x, y, 32, 32, "#E9B57A")
                + [0, 1, 2, 3, 4].map(i => e(x + Math.cos(i * 1.3) * 16, y + Math.sin(i * 1.3) * 14, 4, 4, "#4E2A1D")).join("")).join("");
        } else if (n.includes("tarta") || n.includes("pie")) {
            dibujo = e(125, 125, 95, 32, "#C98C55") + e(125, 118, 82, 25, "#FAF6EF")
                + [[90, 112], [115, 105], [140, 108], [162, 116], [102, 126], [128, 128], [152, 128]]
                    .map(([x, y]) => e(x, y, 11, 9, "#C7372F") + e(x, y - 8, 5, 2.5, "#4E8A3E")).join("");
        } else if (n.includes("queque") || n.includes("pastel") || n.includes("torta")) {
            const [masa, capa, cubierta] = n.includes("chocolate")
                ? ["#6B3B28", "#4E2A1D", "#3A1F16"] : ["#F3D9A4", "#E3BD7C", "#FAF6EF"];
            dibujo = r(55, 75, 140, 80, masa) + e(125, 155, 70, 12, masa) + r(55, 108, 140, 8, capa)
                + e(125, 75, 70, 16, cubierta) + r(55, 75, 140, 14, cubierta) + e(125, 62, 9, 9, "#A84B2A")
                + [70, 92, 114, 136, 158, 180].map(x => e(x, 90, 6, 6, cubierta)).join("");
        } else {
            dibujo = e(125, 110, 85, 45, "#C98C55") + e(125, 104, 78, 36, "#E3A867")
                + [85, 111, 137, 163].map(x => `<line x1="${x - 8}" y1="92" x2="${x + 8}" y2="116" stroke="#A84B2A" stroke-width="5" stroke-linecap="round"/>`).join("");
        }
        return `<svg viewBox="0 0 250 192" width="100%" height="100%" aria-hidden="true">`
            + r(0, 0, 250, 192, "#F1E7DA") + e(125, 160, 95, 14, "rgba(43,28,23,.12)") + dibujo + `</svg>`;
    }

    function mostrarGaleria() {
        const galeria = $("galeria");
        galeria.textContent = "";
        catalogo.forEach((p, i) => {
            const boton = document.createElement("button");
            boton.type = "button";
            boton.className = "galeria-item";
            boton.dataset.indice = String(i);
            boton.setAttribute("aria-label", "Elegir " + p.nombre);
            const nombre = document.createElement("span");
            nombre.className = "galeria-nombre";
            nombre.textContent = p.nombre;
            const precio = document.createElement("span");
            precio.className = "galeria-precio";
            precio.textContent = "C$ " + dinero.format(Number(p.precio));
            boton.append(portada(p), nombre, precio);
            boton.addEventListener("click", () => {
                $("producto").value = String(i);
                actualizarTotal();
            });
            galeria.appendChild(boton);
        });
    }

    function marcarEnGaleria() {
        const elegido = $("producto").value;
        document.querySelectorAll(".galeria-item").forEach(b =>
            b.setAttribute("aria-pressed", String(b.dataset.indice === elegido)));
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
        marcarEnGaleria();
        $("total").textContent = p && cantidad > 0
            ? "C$ " + dinero.format(Number(p.precio) * cantidad)
            : "—";
    }

    // Fecha y hora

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
        // Aplicar la anticipación mínima a la última hora disponible.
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

    // Validación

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
            error("telefono", "Escriba un número de Nicaragua de 8 dígitos que empiece con 2, 5, 7 u 8.");
        }
        const correo = $("correo").value.trim();
        if (correo && !CORREO.test(correo)) {
            error("correo", "Revise el correo o déjelo en blanco.");
        }
        const direccion = $("direccion").value.trim();
        if (direccion.length < 8) {
            error("direccion", "Escriba el barrio o residencial y las señas para llegar.");
        }
        return ok;
    }

    // Deja solo dígitos (quita un +505 inicial) y los muestra como 8888-8888
    function formatearTelefono() {
        const campo = $("telefono");
        let d = campo.value.replace(/\D/g, "");
        if (d.length > 8 && d.startsWith("505")) {
            d = d.slice(3);
        }
        d = d.slice(0, 8);
        campo.value = d.length > 4 ? d.slice(0, 4) + "-" + d.slice(4) : d;
    }

    // Reconoce el barrio o residencial escrito y lo muestra debajo del campo
    function normalizar(t) {
        return t.normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase();
    }

    function barrioReconocido(texto) {
        const t = normalizar(texto);
        // El nombre más largo gana (p. ej. "Altamira d'Este" antes que "Altamira")
        return BARRIOS.filter(b => t.includes(normalizar(b)))
                      .sort((x, y) => y.length - x.length)[0] || null;
    }

    function reconocerDireccion() {
        const texto = $("direccion").value.trim();
        const barrio = barrioReconocido(texto);
        $("ayuda-direccion").textContent = barrio
            ? "✓ Reconocido: " + barrio + ", Managua."
            : texto.length >= 3
                ? "No reconocimos el barrio; puede seguir, lo confirmaremos por teléfono."
                : "Escriba el barrio o residencial y las señas. Solo entregamos dentro de Managua.";
    }

    // Agrega ", Managua" si el cliente no lo escribió (columna direccion, máx. 200)
    function direccionCompleta() {
        const texto = $("direccion").value.trim();
        return (/managua/i.test(texto) ? texto : texto + ", Managua").slice(0, 200);
    }

    function limpiarError(id) {
        const e = $("error-" + id);
        if (e) {
            e.textContent = "";
        }
        $(id).removeAttribute("aria-invalid");
    }

    // Envío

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
            direccion: direccionCompleta(),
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
        if (m.includes("limite_pedidos")) {
            return "Recibimos varios pedidos seguidos con estos datos. Espere un rato o llámenos para confirmar.";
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

    // Confirmación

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
        reconocerDireccion();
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

    // Consulta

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

    // Recordar el último código

    function guardarUltimoCodigo(codigo) {
        try { localStorage.setItem("reposys.ultimoCodigo", codigo); } catch (e) { /* modo privado */ }
    }

    function leerUltimoCodigo() {
        try { return localStorage.getItem("reposys.ultimoCodigo"); } catch (e) { return null; }
    }

    iniciar();
})();
