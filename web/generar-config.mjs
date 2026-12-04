// Vercel genera config.js con la URL y la clave pública de Supabase.
import { copyFileSync, mkdirSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const env = (nombre, porDefecto) => (process.env[nombre] ?? porDefecto ?? "").trim();

const url = env("REPOSYS_SUPABASE_URL");
const clave = env("REPOSYS_SUPABASE_ANON_KEY");

const faltan = [];
if (!/^https:\/\/[a-z0-9-]+\.supabase\.co\/?$/i.test(url)) faltan.push("REPOSYS_SUPABASE_URL (https://xxxx.supabase.co)");
if (!clave) faltan.push("REPOSYS_SUPABASE_ANON_KEY");
// Nunca publicar la clave de servicio: daría acceso total a la base desde el navegador
if (/service_role|sb_secret_/i.test(clave) || clave.includes("\"role\":\"service_role\"")) {
  faltan.push("REPOSYS_SUPABASE_ANON_KEY parece ser la clave de SERVICIO: use la publishable/anon");
}
if (faltan.length) {
  console.error("No se puede generar config.js. Revise:\n  - " + faltan.join("\n  - "));
  process.exit(1);
}

const config = {
  supabaseUrl: url.replace(/\/+$/, ""),
  supabaseAnonKey: clave,
  negocio: env("REPOSYS_NEGOCIO", "RepoSys Repostería"),
  telefonoNegocio: env("REPOSYS_TELEFONO_NEGOCIO"),
  horaApertura: env("REPOSYS_HORA_APERTURA", "07:00"),
  horaCierre: env("REPOSYS_HORA_CIERRE", "18:00"),
};

// Solo se publican los archivos del sitio (no este script, vercel.json ni config.example.js)
const carpeta = dirname(fileURLToPath(import.meta.url));
const salida = join(carpeta, "publico");
mkdirSync(salida, { recursive: true });
for (const archivo of ["index.html", "app.js", "estilos.css"]) {
  copyFileSync(join(carpeta, archivo), join(salida, archivo));
}
const destino = join(salida, "config.js");
writeFileSync(destino,
  "// Generado por generar-config.mjs al publicar. No editar a mano.\n" +
  "window.REPOSYS_CONFIG = " + JSON.stringify(config, null, 2) + ";\n");
console.log("config.js generado para " + config.supabaseUrl);
