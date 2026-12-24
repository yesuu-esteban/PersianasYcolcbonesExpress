package Colcones_Persinas.proyecto_express.modelo.usuarios;

import jakarta.persistence.*;
import lombok.*;

/**
 * Usuario del sistema, guardado en base de datos (reemplaza a los usuarios
 * que antes vivían hardcodeados en SecurityConfig con InMemoryUserDetailsManager).
 *
 * Esto permite: crear usuarios nuevos desde /usuarios (solo el SUPER USUARIO), que cada
 * usuario cambie su propia contraseña e información desde /mi-cuenta, y que
 * el super usuario resetee contraseñas o desactive cuentas sin tocar código ni redeployar.
 *
 * Los roles NO se auto-gestionan: solo se agregan/quitan a mano en
 * ROLES_DISPONIBLES (UsuarioControlador) y en SecurityConfig si hiciera falta.
 */
@Entity
@Table(name = "usuario")
@Getter @Setter @NoArgsConstructor
public class Usuario {

    /**
     * El administrador general. Al iniciar sesión recibe ROLE_SUPERUSUARIO y además ROLE_ADMIN
     * (UsuarioDetailsService): entra a todo lo de ADMIN, a Recibos Sabana, a Cotizaciones y a los
     * chats, y es el ÚNICO que maneja los usuarios.
     */
    public static final String SUPERUSUARIO = "SUPERUSUARIO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;

    @Column(nullable = false, unique = true)
    private String username;

    /** Hash BCrypt de la contraseña. Nunca se guarda en texto plano. */
    @Column(nullable = false)
    private String password;

    @Column(name = "nombre_completo")
    private String nombreCompleto = "";

    /**
     * Un solo rol por usuario: "TIENDA", "TIENDA_ADMIN", "FABRICA", "INSTALADOR", "ADMIN" o "SUPERUSUARIO"
     * (sin el prefijo ROLE_, Spring Security se lo agrega automáticamente).
     */
    @Column(nullable = false)
    private String rol;

    /** Si es false, el usuario no puede iniciar sesión aunque la contraseña sea correcta. */
    @Column(nullable = false)
    private boolean activo = true;

    /**
     * Para jefes que además salen a instalar (ej: Mono es ADMIN y también instala).
     * Si es true, el usuario conserva su rol principal y ADEMÁS:
     *  - aparece en la lista de instaladores del módulo Instalaciones,
     *  - recibe el permiso de instalador (ve "Mi agenda" en /mi-calendario).
     */
    @Column(name = "tambien_instalador", nullable = false, columnDefinition = "BOOLEAN DEFAULT false")
    private boolean tambienInstalador = false;

    /**
     * INSTALADOR CON PERMISOS: además de ver su agenda, terminar trabajos y ponerlos en garantía,
     * puede CREAR, editar y borrar sus propias tareas en "Mi agenda".
     * Un instalador sin este permiso solo ve lo que le agendan, lo marca como terminado o lo pone
     * en garantía (con la razón). (Columna nueva: Railway la crea sola, en false.)
     */
    @Column(name = "instalador_con_permisos", nullable = false, columnDefinition = "BOOLEAN DEFAULT false")
    private boolean instaladorConPermisos = false;

    /** true si el rol es INSTALADOR o si está marcado como "también instalador". */
    @Transient
    public boolean isPuedeInstalar() {
        return "INSTALADOR".equals(rol) || tambienInstalador;
    }

    /**
     * ¿Puede crear sus propias tareas en "Mi agenda"? Los instaladores con permisos, y los jefes
     * (ADMIN, SUPERUSUARIO, TIENDA_ADMIN) que además instalan.
     */
    @Transient
    public boolean isPuedeCrearTareas() {
        return instaladorConPermisos || "ADMIN".equals(rol) || SUPERUSUARIO.equals(rol) || "TIENDA_ADMIN".equals(rol);
    }

    /** true si es el super usuario (administrador general). */
    @Transient
    public boolean isSuperUsuario() {
        return SUPERUSUARIO.equals(rol);
    }
}