package Colcones_Persinas.proyecto_express.config.seguridad;

import Colcones_Persinas.proyecto_express.modelo.usuarios.Usuario;
import Colcones_Persinas.proyecto_express.repository.usuarios.UsuarioRepository;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Reemplaza al InMemoryUserDetailsManager que antes tenía los usuarios
 * hardcodeados en SecurityConfig. Ahora el login busca el usuario en la
 * tabla `usuario`, así que crear cuentas, cambiar contraseñas o desactivar
 * usuarios se refleja de inmediato sin tocar código.
 *
 * Nota: como el login sigue siendo por JWT (stateless), un usuario que ya
 * tiene un token activo no pierde la sesión al instante si se le cambia el
 * rol, se le resetea la contraseña o se le desactiva la cuenta — eso solo
 * aplica la próxima vez que inicie sesión, mientras el token viejo no expire
 * (dura 8 horas, ver JwtService.EXPIRACION_MS).
 */
@Service
public class UsuarioDetailsService implements UserDetailsService {

    private final UsuarioRepository usuarioRepository;

    public UsuarioDetailsService(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Usuario usuario = usuarioRepository.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new UsernameNotFoundException("Usuario no encontrado: " + username));

        // Rol principal + permiso de instalador si está marcado como "también instalador"
        // (ej: Mono es ADMIN y además instala → recibe ROLE_ADMIN y ROLE_INSTALADOR).
        List<String> roles = new ArrayList<>();
        roles.add(usuario.getRol());
        // ── El SUPER USUARIO tiene los permisos de TODOS los roles de manejo: entra a todo
        //    (almacén, operario administrativo, fábrica, tienda virtual, Sabana, usuarios). ──
        //    (No recibe TRABAJADOR_FABRICA: ese rol es para bloquear todo lo demás.)
        if (usuario.isSuperUsuario()) {
            roles.add("ADMIN");
            roles.add("TIENDA");
            roles.add("TIENDA_ADMIN");
            roles.add("FABRICA");
        }
        // ── ASISTENTE ADMINISTRATIVA: todo el almacén = vendedor (crear pedidos) + operario administrativo ──
        if (Usuario.ASISTENTE_ADMIN.equals(usuario.getRol())) {
            roles.add("TIENDA");
            roles.add("TIENDA_ADMIN");
        }
        if (usuario.isTambienInstalador() && !"INSTALADOR".equals(usuario.getRol())) {
            roles.add("INSTALADOR");
        }
        // ── Instalador CON PERMISOS: puede crear sus propias tareas en "Mi agenda" ──
        if (usuario.isPuedeInstalar() && usuario.isPuedeCrearTareas()) {
            roles.add("INSTALADOR_PERMISOS");
        }

        return User.builder()
                .username(usuario.getUsername())
                .password(usuario.getPassword())
                .roles(roles.toArray(new String[0]))
                .disabled(!usuario.isActivo())
                .build();
    }
}