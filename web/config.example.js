// Copie este archivo como config.js en la misma carpeta y complete los dos valores.
// Están en Supabase → Project Settings → API (Project URL y la clave anon / publishable).
//
// La clave anon es PÚBLICA por diseño: cualquiera que abra la página puede verla.
// Lo que protege los datos son las reglas RLS de Supabase: con esta clave sólo se puede
// leer el catálogo activo y crear pedidos nuevos; no se puede leer ni modificar nada más.
// NUNCA ponga aquí la clave service_role ni la contraseña del personal.
window.REPOSYS_CONFIG = {
    supabaseUrl: "https://TU-PROYECTO.supabase.co",
    supabaseAnonKey: "TU_CLAVE_ANON",
    // Datos del negocio que ve el cliente
    negocio: "RepoSys Repostería",
    telefonoNegocio: "",
    horaApertura: "07:00",
    horaCierre: "18:00"
};
