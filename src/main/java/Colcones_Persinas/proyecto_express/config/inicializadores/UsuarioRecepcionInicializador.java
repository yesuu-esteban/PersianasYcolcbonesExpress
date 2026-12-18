package Colcones_Persinas.proyecto_express.config.inicializadores;

import Colcones_Persinas.proyecto_express.modelo.usuarios.Usuario;
import Colcones_Persinas.proyecto_express.repository.usuarios.UsuarioRepository;

import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Crea el usuario de Yuli, la recepcionista.
 *
 *  - Usuario para iniciar sesión: yuli
 *  - Rol: TIENDA → ve el Almacén (crea y edita pedidos) y los Recibos del almacén.
 *  - Además, por su nombre de usuario, entra al Calendario de Cotizaciones y al Chat de Cotizaciones
 *    (eso lo decide CotizacionControlador.USUARIOS_PERMITIDOS, no el rol).
 *
 * Contraseña:
 *  - Se toma de la variable CLAVE_YULI de Railway → Variables. No se escribe en el código.
 *  - Si la variable no está, NO se crea el usuario (sale un aviso en los logs) y se intenta de nuevo
 *    la próxima vez que el programa arranque.
 *  - Yuli puede cambiarla después en Mi cuenta → Cambiar contraseña.
 *
 * Si "yuli" YA existe, no se toca nada (ni contraseña, ni rol).
 */
@Component
public class UsuarioRecepcionInicializador implements CommandLineRunner {

    static final String USUARIO = "yuli";
    static final String ROL = "TIENDA";
    static final String NOMBRE = "Yuli (Recepción)";
    static final String VARIABLE_CLAVE = "CLAVE_YULI";

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;

    public UsuarioRecepcionInicializador(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        if (usuarioRepository.findByUsernameIgnoreCase(USUARIO).isPresent()) {
            return; // ya existe: no se toca
        }
        String clave = System.getenv(VARIABLE_CLAVE);
        if (clave == null || clave.isBlank()) {
            System.out.println("[UsuarioRecepcionInicializador] No se creó \"" + USUARIO
                    + "\": falta la variable " + VARIABLE_CLAVE + " en Railway → Variables.");
            return;
        }
        Usuario usuario = new Usuario();
        usuario.setUsername(USUARIO);
        usuario.setPassword(passwordEncoder.encode(clave.trim()));
        usuario.setRol(ROL);
        usuario.setNombreCompleto(NOMBRE);
        usuario.setActivo(true);
        usuarioRepository.save(usuario);
        System.out.println("[UsuarioRecepcionInicializador] Usuario \"" + USUARIO + "\" creado con rol " + ROL + ".");
    }
}