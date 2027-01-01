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
     * El SUPER USUARIO: ve y edita TODO, de TODAS las sedes. Al iniciar sesión recibe ROLE_SUPERUSUARIO
     * y además los permisos de todos los demás roles (UsuarioDetailsService): almacén, fábrica,
     * tienda virtual, Recibos Sabana, cotizaciones, instalaciones y los chats. Es el ÚNICO que
     * maneja los usuarios.
     *
     * Los demás roles son POR SEDE (hoy solo Armenia):
     *  - ADMIN: administrador de la sede. Ve todo lo de su sede (almacén, fábrica, tienda virtual),
     *    pero no Sabana ni otras sedes.
     *  - ASISTENTE_ADMIN: asistente administrativa (todo el almacén de su sede, más que el operario).
     *  - TIENDA_ADMIN: operario administrativo (el administrador del almacén de su sede).
     *  - TIENDA: vendedor. · FABRICA / TRABAJADOR_FABRICA: fábrica. · INSTALADOR: instalador.
     */
    public static final String SUPERUSUARIO = "SUPERUSUARIO";

    /**
     * ASISTENTE ADMINISTRATIVA (ej. Luz, la secretaria de Fabián): TODO lo del almacén de su sede
     * (crear, editar y borrar pedidos como un vendedor + lo del operario administrativo en el almacén:
     * cotizaciones, instalaciones, recibos, contabilidad y chats).
     * NO ve la tienda virtual, fábrica, Sabana, Usuarios ni otras sedes. Al iniciar sesión recibe ROLE_ASISTENTE_ADMIN,
     * ROLE_TIENDA y ROLE_TIENDA_ADMIN (UsuarioDetailsService).
     */
    public static final String ASISTENTE_ADMIN = "ASISTENTE_ADMIN";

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

    /**
     * La SEDE del usuario (ver Sedes): solo ve lo de su sede. Los usuarios de antes quedan en ARMENIA.
     * El SUPER USUARIO ve todas las sedes, tenga la que tenga.
     */
    @Column(length = 30)
    private String sede = Sedes.ARMENIA;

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
        return instaladorConPermisos || "ADMIN".equals(rol) || SUPERUSUARIO.equals(rol) || isAdministrativoAlmacen();
    }

    /** Operario administrativo (TIENDA_ADMIN) o asistente administrativa (ASISTENTE_ADMIN). */
    @Transient
    public boolean isAdministrativoAlmacen() {
        return "TIENDA_ADMIN".equals(rol) || ASISTENTE_ADMIN.equals(rol);
    }

    /** La sede (nunca vacía: los de antes son de Armenia). */
    public String getSede() {
        return Sedes.normal(sede);
    }

    /** "Armenia", o "Todas las sedes" para el super usuario. */
    @Transient
    public String getSedeTexto() {
        return isSuperUsuario() ? "Todas las sedes" : Sedes.nombre(getSede());
    }

    /** ¿Puede ver lo de esa sede? El super usuario, todas; los demás, solo la suya. */
    @Transient
    public boolean puedeVerSede(String otraSede) {
        if (isSuperUsuario()) return true;
        String otra = otraSede == null || otraSede.isBlank() ? Sedes.ARMENIA : otraSede.trim().toUpperCase(java.util.Locale.ROOT);
        return getSede().equals(otra);
    }

    /** true si es el super usuario (administrador general). */
    @Transient
    public boolean isSuperUsuario() {
        return SUPERUSUARIO.equals(rol);
    }
}