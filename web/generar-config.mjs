// Genera web/config.js a partir de variables de entorno. Lo ejecuta Vercel al publicar
// (ver vercel.json), así la URL y la clave no viven en el repositorio.
//
// Variables (Vercel → Project → Settings → Environment Variables):
//   REPOSYS_SUPABASE_URL        obligatoria, p. ej. https://xxxx.supabase.co
//   REPOSYS_SUPABASE_ANON_KEY   obligatoria, la clave publishable / anon (es pública)
//   REPOSYS_NEGOCIO             opcional, nombre visible
//   REPOSYS_TELEFONO_NEGOCIO    opcional
//   REPOSYS_HORA_APERTURA       opcional, "07:00"
//   REPOSYS_HORA_CIERRE         opcional, "18:00"
//
// Uso local:  node web/generar-config.mjs
import { writeFileSync } from "node:fs";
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

const destino = join(dirname(fileURLToPath(import.meta.url)), "config.js");
writeFileSync(destino,
  "// Generado por generar-config.mjs al publicar. No editar a mano.\n" +
  "window.REPOSYS_CONFIG = " + JSON.stringify(config, null, 2) + ";\n");
console.log("config.js generado para " + config.supabaseUrl);
