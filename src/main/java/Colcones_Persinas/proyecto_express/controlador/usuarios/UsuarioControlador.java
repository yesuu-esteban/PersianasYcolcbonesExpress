package Colcones_Persinas.proyecto_express.controlador.usuarios;

import Colcones_Persinas.proyecto_express.modelo.usuarios.Sedes;
import Colcones_Persinas.proyecto_express.modelo.usuarios.Usuario;
import Colcones_Persinas.proyecto_express.repository.instalaciones.TareaCalendarioRepository;
import Colcones_Persinas.proyecto_express.repository.usuarios.UsuarioRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@Controller
public class UsuarioControlador {

    // ── "INSTALADOR": cada instalador tiene su agenda en /mi-calendario ──
    // ── "SUPERUSUARIO": el administrador general. Ve TODO (tiene también el permiso de ADMIN) y es
    //    el ÚNICO que entra aquí a crear, editar o eliminar usuarios. ──
    // ── "INSTALADOR_CON_PERMISOS": en la lista sale como un rol más, pero se guarda como
    //    rol INSTALADOR + la marca "instalador con permisos" (puede crear sus propias tareas).
    //    "INSTALADOR" a secas: solo ve lo que le agendan, lo termina o lo pone en garantía. ──
    public static final String INSTALADOR_CON_PERMISOS = "INSTALADOR_CON_PERMISOS";
    private static final List<String> ROLES_DISPONIBLES =
            Arrays.asList("TIENDA", "TIENDA_ADMIN", Usuario.ASISTENTE_ADMIN, "FABRICA", "TRABAJADOR_FABRICA", "INSTALADOR", INSTALADOR_CON_PERMISOS, "ADMIN", Usuario.SUPERUSUARIO);

    /** Pone el rol elegido en la lista (traduce INSTALADOR_CON_PERMISOS a INSTALADOR + permiso). */
    private static void ponerRol(Usuario usuario, String rolElegido) {
        if (INSTALADOR_CON_PERMISOS.equals(rolElegido)) {
            usuario.setRol("INSTALADOR");
            usuario.setInstaladorConPermisos(true);
        } else {
            usuario.setRol(rolElegido);
            if ("INSTALADOR".equals(rolElegido)) usuario.setInstaladorConPermisos(false);
        }
    }

    /** El nombre que se ve de cada rol (el código se guarda igual en la base de datos). */
    public static String nombreRol(String rol) {
        if (rol == null) return "";
        switch (rol) {
            case Usuario.SUPERUSUARIO: return "Super usuario (ve y maneja todo, todas las sedes)";
            case "ADMIN": return "Administrador de sede (todo lo de su sede)";
            case "TIENDA_ADMIN": return "Operario administrativo (almacén de su sede)";
            case Usuario.ASISTENTE_ADMIN: return "Asistente administrativa (todo el almacén de su sede)";
            case "TIENDA": return "Vendedor del almacén";
            case "FABRICA": return "Fábrica";
            case "TRABAJADOR_FABRICA": return "Trabajador de fábrica (solo Producción)";
            case "INSTALADOR": return "Instalador";
            case INSTALADOR_CON_PERMISOS: return "Instalador con permisos (crea sus tareas)";
            case "SABANA": return "Recibos Sabana";
            default: return rol;
        }
    }

    /** Para las pantallas: código del rol → nombre que se ve. */
    private static java.util.Map<String, String> nombresRoles() {
        java.util.Map<String, String> m = new java.util.LinkedHashMap<>();
        for (String r : ROLES_DISPONIBLES) m.put(r, nombreRol(r));
        m.put("SABANA", nombreRol("SABANA"));
        return m;
    }

    /** Para las pantallas: código de la sede → nombre que se ve. */
    private static java.util.Map<String, String> nombresSedes() {
        java.util.Map<String, String> m = new java.util.LinkedHashMap<>();
        for (String s : Sedes.LISTA) m.put(s, Sedes.nombre(s));
        return m;
    }

    /** El rol que se ve en la lista para este usuario. */
    public static String rolMostrado(Usuario u) {
        if ("INSTALADOR".equals(u.getRol()) && u.isInstaladorConPermisos()) return INSTALADOR_CON_PERMISOS;
        return u.getRol();
    }

    @Autowired
    private UsuarioRepository usuarioRepository;

    // ── NUEVO ──
    @Autowired
    private TareaCalendarioRepository tareaCalendarioRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    // ═══════════════════════════════════════════════════════════════
    // ADMINISTRACIÓN DE USUARIOS (solo el SUPER USUARIO)
    // ═══════════════════════════════════════════════════════════════

    @PreAuthorize("hasRole('SUPERUSUARIO')")
    @GetMapping("/usuarios")
    public String listarUsuarios(Model model) {
        List<Usuario> usuarios = usuarioRepository.findAllByOrderByUsernameAsc();
        model.addAttribute("usuarios", usuarios);
        java.util.Map<Integer, String> roles = new java.util.HashMap<>();
        for (Usuario u : usuarios) {
            String r = nombreRol(rolMostrado(u));
            roles.put(u.getId(), u.isSuperUsuario() ? r : r + " · " + u.getSedeTexto());
        }
        model.addAttribute("rolMostrado", roles);
        model.addAttribute("usuarioActual", nombreUsuarioActual());
        return "usuarios/listado";
    }

    @PreAuthorize("hasRole('SUPERUSUARIO')")
    @GetMapping("/usuarios/nuevo")
    public String mostrarFormularioNuevo(Model model) {
        model.addAttribute("roles", ROLES_DISPONIBLES);
        model.addAttribute("nombresRoles", nombresRoles());
        model.addAttribute("sedes", nombresSedes());
        return "usuarios/nuevo";
    }

    @PreAuthorize("hasRole('SUPERUSUARIO')")
    @PostMapping("/usuarios/nuevo")
    public String crearUsuario(
            @RequestParam String username,
            @RequestParam String password,
            @RequestParam String confirmarPassword,
            @RequestParam String rol,
            @RequestParam(required = false) String nombreCompleto,
            @RequestParam(required = false) String sede,
            RedirectAttributes redirectAttributes) {

        String usernameLimpio = username == null ? "" : username.trim();

        if (usernameLimpio.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "El usuario debe tener un nombre.");
            return "redirect:/usuarios/nuevo";
        }
        if (usuarioRepository.findByUsernameIgnoreCase(usernameLimpio).isPresent()) {
            redirectAttributes.addFlashAttribute("error", "Ya existe un usuario con ese nombre.");
            return "redirect:/usuarios/nuevo";
        }
        if (password == null || password.length() < 6) {
            redirectAttributes.addFlashAttribute("error", "La contraseña debe tener al menos 6 caracteres.");
            return "redirect:/usuarios/nuevo";
        }
        if (!password.equals(confirmarPassword)) {
            redirectAttributes.addFlashAttribute("error", "Las contraseñas no coinciden.");
            return "redirect:/usuarios/nuevo";
        }
        if (!ROLES_DISPONIBLES.contains(rol)) {
            redirectAttributes.addFlashAttribute("error", "Rol inválido.");
            return "redirect:/usuarios/nuevo";
        }

        Usuario usuario = new Usuario();
        usuario.setUsername(usernameLimpio);
        usuario.setPassword(passwordEncoder.encode(password));
        ponerRol(usuario, rol);
        usuario.setSede(Sedes.normal(sede));
        usuario.setNombreCompleto(nombreCompleto != null ? nombreCompleto.trim() : "");
        usuario.setActivo(true);
        usuarioRepository.save(usuario);

        redirectAttributes.addFlashAttribute("mensaje", "Usuario \"" + usernameLimpio + "\" creado correctamente.");
        return "redirect:/usuarios";
    }

    @PreAuthorize("hasRole('SUPERUSUARIO')")
    @GetMapping("/usuarios/{id}/editar")
    public String mostrarFormularioEditar(@PathVariable("id") int id, Model model) {
        Usuario usuario = usuarioRepository.findById(id).orElseThrow();
        model.addAttribute("usuario", usuario);
        model.addAttribute("roles", ROLES_DISPONIBLES);
        model.addAttribute("nombresRoles", nombresRoles());
        model.addAttribute("sedes", nombresSedes());
        model.addAttribute("rolSeleccionado", rolMostrado(usuario));
        return "usuarios/editar";
    }

    @PreAuthorize("hasRole('SUPERUSUARIO')")
    @PostMapping("/usuarios/{id}/editar")
    public String guardarEdicion(
            @PathVariable("id") int id,
            @RequestParam String rol,
            @RequestParam(required = false) String nombreCompleto,
            @RequestParam(required = false, defaultValue = "false") boolean activo,
            @RequestParam(required = false) String sede,
            RedirectAttributes redirectAttributes) {

        Usuario usuario = usuarioRepository.findById(id).orElseThrow();

        // Giovanny (rol SABANA, lo crea el programa) conserva su rol aunque no esté en la lista
        if ("SABANA".equals(rol) && "SABANA".equals(usuario.getRol())) {
            usuario.setNombreCompleto(nombreCompleto != null ? nombreCompleto.trim() : "");
            usuario.setActivo(activo);
            usuarioRepository.save(usuario);
            redirectAttributes.addFlashAttribute("mensaje", "Usuario \"" + usuario.getUsername() + "\" actualizado.");
            return "redirect:/usuarios";
        }

        if (!ROLES_DISPONIBLES.contains(rol)) {
            redirectAttributes.addFlashAttribute("error", "Rol inválido.");
            return "redirect:/usuarios/" + id + "/editar";
        }

        boolean esUsuarioActual = usuario.getUsername().equalsIgnoreCase(nombreUsuarioActual());

        // Evita que el super usuario se quite a sí mismo ese rol o se desactive,
        // lo que dejaría el sistema sin nadie que pueda manejar los usuarios.
        if (esUsuarioActual && usuario.isSuperUsuario() && !Usuario.SUPERUSUARIO.equals(rol)) {
            redirectAttributes.addFlashAttribute("error", "No puedes quitarte a ti mismo el rol de super usuario.");
            return "redirect:/usuarios/" + id + "/editar";
        }
        if (esUsuarioActual && !activo) {
            redirectAttributes.addFlashAttribute("error", "No puedes desactivar tu propia cuenta.");
            return "redirect:/usuarios/" + id + "/editar";
        }

        ponerRol(usuario, rol);
        if (sede != null) usuario.setSede(Sedes.normal(sede));
        usuario.setNombreCompleto(nombreCompleto != null ? nombreCompleto.trim() : "");
        usuario.setActivo(activo);
        usuarioRepository.save(usuario);

        redirectAttributes.addFlashAttribute("mensaje", "Usuario \"" + usuario.getUsername() + "\" actualizado.");
        return "redirect:/usuarios";
    }

    @PreAuthorize("hasRole('SUPERUSUARIO')")
    @PostMapping("/usuarios/{id}/resetear-password")
    public String resetearPassword(
            @PathVariable("id") int id,
            @RequestParam String nuevaPassword,
            @RequestParam String confirmarPassword,
            RedirectAttributes redirectAttributes) {

        Usuario usuario = usuarioRepository.findById(id).orElseThrow();

        if (nuevaPassword == null || nuevaPassword.length() < 6) {
            redirectAttributes.addFlashAttribute("error", "La nueva contraseña debe tener al menos 6 caracteres.");
            return "redirect:/usuarios/" + id + "/editar";
        }
        if (!nuevaPassword.equals(confirmarPassword)) {
            redirectAttributes.addFlashAttribute("error", "Las contraseñas no coinciden.");
            return "redirect:/usuarios/" + id + "/editar";
        }

        usuario.setPassword(passwordEncoder.encode(nuevaPassword));
        usuarioRepository.save(usuario);

        redirectAttributes.addFlashAttribute("mensaje",
                "Contraseña de \"" + usuario.getUsername() + "\" restablecida correctamente.");
        return "redirect:/usuarios";
    }

    @PreAuthorize("hasRole('SUPERUSUARIO')")
    @PostMapping("/usuarios/{id}/eliminar")
    public String eliminarUsuario(@PathVariable("id") int id, RedirectAttributes redirectAttributes) {
        Usuario usuario = usuarioRepository.findById(id).orElseThrow();

        if (usuario.getUsername().equalsIgnoreCase(nombreUsuarioActual())) {
            redirectAttributes.addFlashAttribute("error", "No puedes eliminar tu propia cuenta.");
            return "redirect:/usuarios";
        }

        // ── NUEVO: un instalador con tareas en su agenda no se borra (se perdería el
        // historial y la base de datos lo impediría por la llave foránea). ──
        if (tareaCalendarioRepository.existsByInstaladoresId(id)) {
            redirectAttributes.addFlashAttribute("error",
                    "\"" + usuario.getUsername() + "\" tiene tareas en su agenda. Desactívalo en vez de eliminarlo.");
            return "redirect:/usuarios";
        }

        usuarioRepository.deleteById(id);
        redirectAttributes.addFlashAttribute("mensaje", "Usuario \"" + usuario.getUsername() + "\" eliminado.");
        return "redirect:/usuarios";
    }

    // ═══════════════════════════════════════════════════════════════
    // CADA USUARIO GESTIONA SU PROPIA CUENTA (cualquier rol logueado)
    // ═══════════════════════════════════════════════════════════════

    @GetMapping("/mi-cuenta")
    public String verMiCuenta(Model model) {
        model.addAttribute("usuario", obtenerUsuarioActual());
        return "usuarios/mi_cuenta";
    }

    @PostMapping("/mi-cuenta/actualizar")
    public String actualizarMiInformacion(
            @RequestParam(required = false) String nombreCompleto,
            RedirectAttributes redirectAttributes) {

        Usuario usuario = obtenerUsuarioActual();
        usuario.setNombreCompleto(nombreCompleto != null ? nombreCompleto.trim() : "");
        usuarioRepository.save(usuario);

        redirectAttributes.addFlashAttribute("mensaje", "Tu información fue actualizada.");
        return "redirect:/mi-cuenta";
    }

    @PostMapping("/mi-cuenta/cambiar-password")
    public String cambiarMiPassword(
            @RequestParam String passwordActual,
            @RequestParam String nuevaPassword,
            @RequestParam String confirmarPassword,
            RedirectAttributes redirectAttributes) {

        Usuario usuario = obtenerUsuarioActual();

        if (!passwordEncoder.matches(passwordActual, usuario.getPassword())) {
            redirectAttributes.addFlashAttribute("error", "La contraseña actual no es correcta.");
            return "redirect:/mi-cuenta";
        }
        if (nuevaPassword == null || nuevaPassword.length() < 6) {
            redirectAttributes.addFlashAttribute("error", "La nueva contraseña debe tener al menos 6 caracteres.");
            return "redirect:/mi-cuenta";
        }
        if (!nuevaPassword.equals(confirmarPassword)) {
            redirectAttributes.addFlashAttribute("error", "Las contraseñas nuevas no coinciden.");
            return "redirect:/mi-cuenta";
        }
        if (passwordEncoder.matches(nuevaPassword, usuario.getPassword())) {
            redirectAttributes.addFlashAttribute("error", "La nueva contraseña debe ser diferente a la actual.");
            return "redirect:/mi-cuenta";
        }

        usuario.setPassword(passwordEncoder.encode(nuevaPassword));
        usuarioRepository.save(usuario);

        redirectAttributes.addFlashAttribute("mensaje",
                "Contraseña actualizada correctamente. La sesión actual sigue activa; la próxima vez que "
                + "inicies sesión deberás usar la nueva contraseña.");
        return "redirect:/mi-cuenta";
    }

    // ─── Helpers ────────────────────────────────────────────────────────
    private String nombreUsuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : null;
    }

    private Usuario obtenerUsuarioActual() {
        String username = nombreUsuarioActual();
        Optional<Usuario> usuario = usuarioRepository.findByUsernameIgnoreCase(username);
        return usuario.orElseThrow(() ->
                new IllegalStateException("No se encontró el usuario autenticado: " + username));
    }
}