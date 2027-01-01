package Colcones_Persinas.proyecto_express.config.inicializadores;

import Colcones_Persinas.proyecto_express.modelo.usuarios.Usuario;
import Colcones_Persinas.proyecto_express.repository.usuarios.UsuarioRepository;

import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Garantiza que ciertos usuarios existan en la base de datos.
 *
 * Revisa CADA usuario individualmente con findByUsernameIgnoreCase(...):
 *  - Si el usuario YA existe, no se toca (ni contraseña, ni rol, ni nada).
 *  - Si el usuario NO existe, se crea con los datos indicados aquí.
 *
 * Para agregar un usuario nuevo sin afectar los que ya tienes: agrega una
 * línea "crearSiNoExiste(...)" más abajo con sus datos, y en el próximo
 * arranque de la app se creará solo si no existía ya.
 *
 * asegurarRol(...)           → cambia SOLO el rol de un usuario que ya existe.
 * renombrarUsuario(...)      → cambia el usuario (para iniciar sesión) y el nombre visible
 *                              de un usuario que ya existe. Conserva su contraseña y su rol.
 * marcarTambienInstalador(...) → el usuario conserva su rol y además aparece como instalador.
 * restablecerContrasena(...) → le pone una contraseña nueva a un usuario que la olvidó.
 *                              OJO: se aplica en CADA arranque mientras la línea exista;
 *                              después de usarla una vez, hay que borrar la línea.
 * quitarUsuario(...)         → elimina un usuario que ya no trabaja aquí. Si tiene historial
 *                              (tareas del calendario), no se puede borrar: se DESACTIVA (no entra
 *                              y no sale en las listas, pero su historial queda).
 * cambiarNombreVisible(...)  → cambia solo el nombre que se ve, si todavía tiene el nombre viejo.
 *                              No toca el usuario para iniciar sesión ni la contraseña.
 *
 * OJO: un usuario que se quiera eliminar NO debe tener su línea crearSiNoExiste(...), porque
 * en el siguiente arranque se volvería a crear.
 */
@Component
public class UsuarioInicializador implements CommandLineRunner {

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;

    public UsuarioInicializador(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        // ── Usuarios originales (se respetan tal cual, no se tocan) ──
        crearSiNoExiste("jefe", "123456", "FABRICA", "Jefe de Fábrica");
        crearSiNoExiste("Fabian", "123456", Usuario.SUPERUSUARIO, "Fabian - Jefe General");
        crearSiNoExiste("Tienda", "123456", "TIENDA_ADMIN", "Administrador de Tienda");
        crearSiNoExiste("admin", "123456", "ADMIN", "Administrador General");

        // ── Usuarios nuevos ──
        crearSiNoExiste("Mono", "123456", "ADMIN", "Andrés");

        // ── Cuentas que ya no se usan: se eliminan (o se desactivan si tienen historial) ──
        quitarUsuario("admin2");
        quitarUsuario("jefe2");
        quitarUsuario("tiendaadmin2");
        quitarUsuario("juanpablo");
        quitarUsuario("brayan");
        quitarUsuario("yuli");      // (borra también UsuarioRecepcionInicializador.java, que la creaba)

        // ── El Mono se llama Andrés (el usuario para entrar sigue siendo "Mono") ──
        cambiarNombreVisible("Mono", "Andrés", "Mono", "Mono Vendedor");

        // ── "admin" es el SUPER USUARIO: ve todo y es el único que maneja los usuarios ──
        // (se asegura en cada arranque, así nunca se queda el sistema sin quien maneje los usuarios)
        asegurarRol("admin", Usuario.SUPERUSUARIO);

        // ── Fabian es SUPER USUARIO (ve y maneja todo, todas las sedes) ──
        asegurarRol("Fabian", Usuario.SUPERUSUARIO);
        // ── Mono es ADMIN de Armenia (todo lo de Armenia, menos Usuarios y Sabana) ──
        asegurarRol("Mono", "ADMIN");

        // ── Mono además instala: sale en la lista de instaladores y tiene "Mi agenda" ──
        marcarTambienInstalador("Mono");

        // ── Instaladores ──
        // 1) Los que ya estaban creados como instalador1 / instalador2 se renombran.
        renombrarUsuario("instalador1", "arbey", "Arbey");
        renombrarUsuario("instalador2", "fabianlopez", "Fabián López");

        // 2) Se crean si no existen (por ejemplo, en una base de datos nueva).
        crearSiNoExiste("arbey", "123456", "INSTALADOR", "Arbey");
        crearSiNoExiste("fabianlopez", "123456", "INSTALADOR", "Fabián López");

    }

    private void crearSiNoExiste(String username, String password, String rol, String nombreCompleto) {
        if (usuarioRepository.findByUsernameIgnoreCase(username).isPresent()) {
            return; // ya existe: no se toca
        }
        Usuario usuario = new Usuario();
        usuario.setUsername(username);
        usuario.setPassword(passwordEncoder.encode(password));
        usuario.setRol(rol);
        usuario.setNombreCompleto(nombreCompleto);
        usuario.setActivo(true);
        usuarioRepository.save(usuario);
    }

    /**
     * Si el usuario existe y su rol es distinto al indicado, se lo cambia.
     * No toca la contraseña, el nombre ni nada más. Si el usuario no existe, no hace nada.
     */
    private void asegurarRol(String username, String rol) {
        usuarioRepository.findByUsernameIgnoreCase(username).ifPresent(usuario -> {
            if (!rol.equals(usuario.getRol())) {
                usuario.setRol(rol);
                usuarioRepository.save(usuario);
            }
        });
    }

    /**
     * El usuario conserva su rol principal (ej: ADMIN) y además queda como instalador:
     * aparece en la lista de instaladores y puede entrar a "Mi agenda".
     */
    private void marcarTambienInstalador(String username) {
        usuarioRepository.findByUsernameIgnoreCase(username).ifPresent(usuario -> {
            if (!usuario.isTambienInstalador()) {
                usuario.setTambienInstalador(true);
                usuarioRepository.save(usuario);
                System.out.println("[UsuarioInicializador] \"" + usuario.getUsername() + "\" ahora también es instalador.");
            }
        });
    }

    /**
     * Le pone una contraseña nueva a un usuario que ya existe (para cuando la olvidó),
     * sin importar cuál tenía. No toca el rol, el nombre ni nada más.
     * Si ya tiene justo esa contraseña, no hace nada. Si el usuario no existe, avisa en el registro.
     */
    private void restablecerContrasena(String username, String contrasenaNueva) {
        Usuario usuario = usuarioRepository.findByUsernameIgnoreCase(username).orElse(null);
        if (usuario == null) {
            System.out.println("[UsuarioInicializador] No existe el usuario \"" + username + "\": no se cambió ninguna contraseña.");
            return;
        }
        if (usuario.getPassword() != null && passwordEncoder.matches(contrasenaNueva, usuario.getPassword())) {
            return; // ya tiene esa contraseña
        }
        usuario.setPassword(passwordEncoder.encode(contrasenaNueva));
        usuarioRepository.save(usuario);
        System.out.println("[UsuarioInicializador] Se restableció la contraseña de \"" + usuario.getUsername()
                + "\". Borra la línea restablecerContrasena(...) para que no se vuelva a aplicar.");
    }

    /**
     * Elimina un usuario. Si no se puede (tiene tareas en el calendario u otro historial),
     * lo desactiva: ya no puede entrar y no sale en las listas de instaladores.
     * Si ya está desactivado, no se intenta otra vez (así no sale el mismo error en cada arranque).
     */
    private void quitarUsuario(String username) {
        Usuario usuario = usuarioRepository.findByUsernameIgnoreCase(username).orElse(null);
        if (usuario == null || !usuario.isActivo()) return;
        try {
            usuarioRepository.delete(usuario);
            System.out.println("[UsuarioInicializador] Se eliminó el usuario \"" + username + "\".");
        } catch (Exception e) {
            usuarioRepository.findByUsernameIgnoreCase(username).ifPresent(u -> {
                u.setActivo(false);
                usuarioRepository.save(u);
                System.out.println("[UsuarioInicializador] \"" + username + "\" tiene historial y no se puede borrar: "
                        + "quedó DESACTIVADO (no entra y no sale en las listas).");
            });
        }
    }

    /**
     * Cambia el nombre visible de un usuario, solo si todavía tiene uno de los nombres viejos.
     * Así, si después le cambian el nombre desde la pantalla de Usuarios, aquí no se le vuelve a cambiar.
     */
    private void cambiarNombreVisible(String username, String nombreNuevo, String... nombresViejos) {
        usuarioRepository.findByUsernameIgnoreCase(username).ifPresent(usuario -> {
            String actual = usuario.getNombreCompleto() == null ? "" : usuario.getNombreCompleto().trim();
            for (String viejo : nombresViejos) {
                if (actual.equalsIgnoreCase(viejo)) {
                    usuario.setNombreCompleto(nombreNuevo);
                    usuarioRepository.save(usuario);
                    System.out.println("[UsuarioInicializador] \"" + username + "\" ahora se llama \"" + nombreNuevo + "\".");
                    return;
                }
            }
        });
    }

    /**
     * Cambia el usuario (para iniciar sesión) y el nombre visible de un usuario que ya existe.
     * Conserva su contraseña y su rol.
     *  - Si el usuario viejo no existe, no hace nada (ya se renombró antes o nunca se creó).
     *  - Si el usuario nuevo ya existe, no hace nada (para no duplicar nombres).
     */
    private void renombrarUsuario(String usuarioViejo, String usuarioNuevo, String nombreCompleto) {
        if (usuarioRepository.findByUsernameIgnoreCase(usuarioNuevo).isPresent()) {
            return;
        }
        usuarioRepository.findByUsernameIgnoreCase(usuarioViejo).ifPresent(usuario -> {
            usuario.setUsername(usuarioNuevo);
            usuario.setNombreCompleto(nombreCompleto);
            usuarioRepository.save(usuario);
            System.out.println("[UsuarioInicializador] \"" + usuarioViejo + "\" ahora es \"" + usuarioNuevo + "\".");
        });
    }
}