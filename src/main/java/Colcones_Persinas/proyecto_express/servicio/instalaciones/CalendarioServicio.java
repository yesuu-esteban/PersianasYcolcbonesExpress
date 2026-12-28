package Colcones_Persinas.proyecto_express.servicio.instalaciones;

import Colcones_Persinas.proyecto_express.modelo.almacen.NovedadPedido;
import Colcones_Persinas.proyecto_express.modelo.almacen.PedidoTienda;
import Colcones_Persinas.proyecto_express.modelo.instalaciones.FormularioTarea;
import Colcones_Persinas.proyecto_express.modelo.instalaciones.TareaCalendario;
import Colcones_Persinas.proyecto_express.modelo.usuarios.Usuario;
import Colcones_Persinas.proyecto_express.repository.almacen.NovedadPedidoRepository;
import Colcones_Persinas.proyecto_express.repository.almacen.PedidoTiendaRepository;
import Colcones_Persinas.proyecto_express.repository.instalaciones.TareaCalendarioRepository;
import Colcones_Persinas.proyecto_express.repository.usuarios.UsuarioRepository;
import Colcones_Persinas.proyecto_express.servicio.chat.ChatAlmacenServicio;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Reglas del módulo de Instalaciones y de la agenda de los instaladores.
 *
 * PERMISOS
 *  - Jefe (TIENDA_ADMIN / ADMIN): asigna los pedidos "En Bodega" a 1 o más instaladores y
 *    pone limpiezas, arreglos, cotizaciones, etc. Edita/elimina SOLO lo que puso él.
 *    Las tareas personales de un instalador las ve, pero NO las puede tocar.
 *  - Instalador: ve su agenda. Agrega tareas PERSONALES (sin pedido de almacén) y edita
 *    o elimina SOLO esas. Lo que le asignó el jefe no lo puede editar ni eliminar.
 *    Puede marcar como COMPLETADOS los trabajos que no son instalaciones (limpieza,
 *    arreglo, cotización, otro), aunque se los haya asignado el jefe. Las instalaciones
 *    del jefe se completan desde la bodega (pedido "Instalado"/"Terminado").
 *    No ve los pedidos que están en bodega.
 *
 * REGLAS
 *  - 1 o más instaladores por tarea (hasta TareaCalendario.MAX_INSTALADORES).
 *  - Un instalador no puede tener dos tareas activas cruzadas en horario.
 *  - Un pedido "En Bodega" solo puede tener una instalación activa a la vez.
 *  - Al terminar una instalación ligada a un pedido, el pedido pasa a "Instalado"
 *    (y vuelve a "En Bodega" si el jefe la des-termina o la elimina).
 *  - GARANTÍA: al poner una instalación en garantía (con su razón) el pedido pasa a "Garantía".
 *    Se puede volver a agendar; cuando esa nueva instalación se termina, el pedido queda "Instalado".
 *  - CANCELADA: al cancelar una instalación (con su razón) el pedido pasa a "Cancelado".
 *    (Para solo cambiar el día de la visita se edita la fecha, no se cancela.)
 *  - Y al revés: si en el almacén ponen el pedido en "Garantía" o "Cancelado", su instalación
 *    se pone igual en el calendario. Cada cambio queda anotado con su razón (NovedadPedido).
 *
 * CHAT DE ALMACÉN
 *  - Todo lo que se programa, reprograma, termina, cancela o borra aquí se avisa en el
 *    chat de almacén (ChatAlmacenServicio). El aviso sale DESPUÉS de guardar: si el
 *    guardado falla no sale nada, y si el chat falla el calendario guarda igual.
 */
@Service
public class CalendarioServicio {

    public static final String ROL_INSTALADOR   = "INSTALADOR";
    public static final String PEDIDO_EN_BODEGA = "En Bodega";
    public static final String PEDIDO_INSTALADO = "Instalado";
    public static final String PEDIDO_GARANTIA  = "Garantía";
    public static final String PEDIDO_CANCELADO = "Cancelado";
    /** Estados del pedido que piden escribir la razón. */
    public static final List<String> PEDIDO_ESTADOS_CON_RAZON = List.of(PEDIDO_GARANTIA, PEDIDO_CANCELADO);

    private static final DateTimeFormatter FMT_ISO  = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final DateTimeFormatter FMT_HORA = DateTimeFormatter.ofPattern("h:mm a", new Locale("es", "CO"));

    private final TareaCalendarioRepository tareaRepository;
    private final PedidoTiendaRepository pedidoTiendaRepository;
    private final UsuarioRepository usuarioRepository;
    private final ChatAlmacenServicio chatAlmacen;
    private final NovedadPedidoRepository novedadRepository;

    public CalendarioServicio(TareaCalendarioRepository tareaRepository,
                              PedidoTiendaRepository pedidoTiendaRepository,
                              UsuarioRepository usuarioRepository,
                              ChatAlmacenServicio chatAlmacen,
                              NovedadPedidoRepository novedadRepository) {
        this.tareaRepository = tareaRepository;
        this.pedidoTiendaRepository = pedidoTiendaRepository;
        this.usuarioRepository = usuarioRepository;
        this.chatAlmacen = chatAlmacen;
        this.novedadRepository = novedadRepository;
    }

    /** ¿El pedido está en este estado? (sin importar mayúsculas ni tildes de "Garantía"). */
    public static boolean pedidoEn(PedidoTienda p, String estado) {
        return p != null && mismoEstado(p.getEstado(), estado);
    }

    public static boolean mismoEstado(String a, String b) {
        if (a == null || b == null) return false;
        return normalizar(a).equals(normalizar(b));
    }

    private static String normalizar(String s) {
        return java.text.Normalizer.normalize(s.trim(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /** Si el pedido pasa a Garantía o Cancelado (y antes no lo estaba), hay que escribir la razón. */
    public static boolean pideRazon(String estadoAntes, String estadoNuevo) {
        return PEDIDO_ESTADOS_CON_RAZON.stream().anyMatch(e -> mismoEstado(e, estadoNuevo))
                && !mismoEstado(estadoAntes, estadoNuevo);
    }

    // ═══════════════════════════════════════════════════════════════
    // CONSULTAS
    // ═══════════════════════════════════════════════════════════════

    public List<Usuario> listarInstaladoresActivos() {
        // Rol INSTALADOR, o jefes marcados como "también instalador" (ej: Mono).
        return usuarioRepository.findAllByOrderByUsernameAsc().stream()
                .filter(u -> u.isPuedeInstalar() && u.isActivo())
                .collect(Collectors.toList());
    }

    /**
     * "Instalaciones pendientes": pedidos de almacén en estado "En Bodega" (o en "Garantía",
     * para volver a instalarlos) que todavía no tienen una instalación activa.
     * Los de entrega más próxima, primero.
     */
    public List<PedidoTienda> instalacionesPendientes() {
        Set<Integer> yaAsignados = tareaRepository
                .findByTipoAndEstadoInAndPedidoTiendaIsNotNull(TareaCalendario.INSTALACION, TareaCalendario.ESTADOS_ACTIVOS)
                .stream().map(t -> t.getPedidoTienda().getId()).collect(Collectors.toSet());

        return pedidoTiendaRepository.findAllByOrderByFechaPedidoDescIdDesc().stream()
                .filter(p -> pedidoEn(p, PEDIDO_EN_BODEGA) || pedidoEn(p, PEDIDO_GARANTIA))
                .filter(p -> !yaAsignados.contains(p.getId()))
                .sorted(Comparator.comparing(PedidoTienda::getFechaEntrega,
                        Comparator.nullsLast(Comparator.<LocalDateTime>naturalOrder())))
                .collect(Collectors.toList());
    }

    public Optional<TareaCalendario> buscar(int id) {
        return tareaRepository.findById(id);
    }

    /** Vista del jefe: un instalador concreto, o todos si instaladorId es null. */
    public List<TareaCalendario> listarParaAdmin(LocalDateTime desde, LocalDateTime hasta, Integer instaladorId) {
        if (instaladorId != null) {
            return tareaRepository.findDistinctByInstaladoresIdAndFechaProgramadaBetweenOrderByFechaProgramadaAsc(
                    instaladorId, desde, hasta);
        }
        return tareaRepository.findByFechaProgramadaBetweenOrderByFechaProgramadaAsc(desde, hasta);
    }

    /** Vista del instalador: tareas donde participa, sin canceladas. */
    public List<TareaCalendario> listarParaInstalador(String username, LocalDateTime desde, LocalDateTime hasta) {
        Usuario yo = usuarioRepository.findByUsernameIgnoreCase(username).orElse(null);
        if (yo == null) return List.of();
        return tareaRepository.findDistinctByInstaladoresIdAndFechaProgramadaBetweenOrderByFechaProgramadaAsc(
                        yo.getId(), desde, hasta).stream()
                .filter(t -> !TareaCalendario.CANCELADA.equals(t.getEstado()))
                .collect(Collectors.toList());
    }

    public List<TareaCalendario> delDiaParaInstalador(String username, LocalDate dia) {
        return listarParaInstalador(username, dia.atStartOfDay(), dia.atTime(23, 59, 59));
    }

    public String nombreVisible(String username) {
        return usuarioRepository.findByUsernameIgnoreCase(username)
                .map(TareaCalendario::nombreVisible).orElse(username);
    }

    // ═══════════════════════════════════════════════════════════════
    // JEFE (TIENDA_ADMIN / ADMIN)
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public TareaCalendario guardarComoAdmin(Integer id, FormularioTarea f, String usuarioActual) {
        final boolean esNueva = (id == null);
        final TareaCalendario t = esNueva ? new TareaCalendario() : tareaRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Esa tarea ya no existe."));
        if (!esNueva) exigirTareaDelJefe(t);
        final ChatAlmacenServicio.Antes antes = ChatAlmacenServicio.antesDe(t);   // para el chat de almacén

        String estadoAnterior = esNueva ? null : t.getEstado();
        PedidoTienda pedidoAnterior = esNueva ? null : t.getPedidoTienda();

        String tipo = validarTipo(f.getTipo());
        String estado = (f.getEstado() != null && TareaCalendario.ESTADOS.contains(f.getEstado()))
                ? f.getEstado() : TareaCalendario.PROGRAMADA;
        LocalDateTime fecha = exigirFecha(f.getFechaProgramada());
        int duracion = validarDuracion(f.getDuracionMinutos());

        List<Usuario> instaladores = resolverInstaladores(f.getInstaladorId(), f.getInstalador2Id(),
                f.getOtrosInstaladoresIds(), esNueva ? List.of() : t.getInstaladores());

        // Garantía o cancelada: hay que escribir la razón (así se lleva el control)
        String motivo = nvl(f.getMotivoEstado()).trim();
        if (TareaCalendario.ESTADOS_CON_RAZON.contains(estado) && motivo.isEmpty()) {
            throw new IllegalArgumentException(TareaCalendario.GARANTIA.equals(estado)
                    ? "Escribe la razón de la garantía."
                    : "Escribe la razón por la que se cancela.");
        }

        // ── Pedido: OBLIGATORIO en instalaciones (sale de los pedidos "En Bodega") ──
        PedidoTienda pedido = TareaCalendario.INSTALACION.equals(tipo)
                ? resolverPedidoEnBodega(f.getPedidoTiendaId(), pedidoAnterior, estado, esNueva ? null : t.getId())
                : null;

        // ── Contenido ──
        if (pedido != null) {
            copiarDatosDelPedido(t, pedido);
        } else {
            copiarContacto(t, tipo, f);
        }
        t.setTitulo(nvl(f.getTitulo()).trim());
        validarContenido(tipo, t);

        if (TareaCalendario.ESTADOS_ACTIVOS.contains(estado)) {
            for (Usuario u : instaladores) {
                validarCruce(u, fecha, duracion, esNueva ? null : t.getId(), false);
            }
        }

        t.setTipo(tipo);
        t.getInstaladores().clear();
        t.getInstaladores().addAll(instaladores);
        t.setPedidoTienda(pedido);
        t.setFechaProgramada(fecha);
        t.setDuracionMinutos(duracion);
        t.setNotas(nvl(f.getNotas()).trim());
        t.setMotivoEstado(TareaCalendario.ESTADOS_CON_RAZON.contains(estado)
                ? (motivo.length() > 500 ? motivo.substring(0, 500) : motivo) : "");
        if (esNueva) {
            t.setOrigen(TareaCalendario.ORIGEN_ADMIN);
            t.setCreadoPor(nvl(usuarioActual));
        }
        aplicarCambioDeEstado(t, estadoAnterior, estado, pedidoAnterior, null, usuarioActual, false);
        TareaCalendario guardada = tareaRepository.save(t);
        chatAlmacen.tareaGuardada(guardada, antes);   // aviso en el chat de almacén
        return guardada;
    }

    @Transactional
    public void eliminarComoAdmin(int id) {
        TareaCalendario t = tareaRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Esa tarea ya no existe."));
        exigirTareaDelJefe(t);
        chatAlmacen.tareaEliminada(t);   // se quita del chat de almacén (antes de pasarla a cancelada)
        aplicarCambioDeEstado(t, t.getEstado(), TareaCalendario.CANCELADA, t.getPedidoTienda(), null, null, true);
        tareaRepository.delete(t);
    }

    /** El jefe no puede modificar ni eliminar las tareas personales de un instalador. */
    private void exigirTareaDelJefe(TareaCalendario t) {
        if (!t.isAsignadaPorAdmin()) {
            throw new IllegalArgumentException("Esta tarea es personal de " + t.getNombresInstaladores()
                    + ". Solo esa persona la puede modificar o eliminar.");
        }
    }

    /**
     * Se llama cuando el almacén cambia el estado de un pedido.
     *  - Si pasa a "Instalado" o "Terminado": sus instalaciones activas quedan TERMINADAS (verde).
     *  - Si vuelve a un estado anterior: las que estaban terminadas vuelven a PROGRAMADA.
     */
    @Transactional
    public void sincronizarConPedido(int pedidoId, String nuevoEstadoPedido, String usuario) {
        sincronizarConPedido(pedidoId, null, nuevoEstadoPedido, null, usuario);
    }

    /**
     * Igual, pero sabiendo el estado anterior y la razón (para Garantía y Cancelado):
     *  - pasa a "Garantía": su última instalación (activa o terminada) queda EN GARANTÍA con la razón.
     *  - pasa a "Cancelado": sus instalaciones activas quedan CANCELADAS con la razón.
     *  En los dos casos la razón queda anotada en el pedido aunque no tenga instalación.
     */
    @Transactional
    public void sincronizarConPedido(int pedidoId, String estadoAntes, String nuevoEstadoPedido,
                                     String motivo, String usuario) {
        boolean aGarantia = mismoEstado(nuevoEstadoPedido, PEDIDO_GARANTIA);
        boolean aCancelado = mismoEstado(nuevoEstadoPedido, PEDIDO_CANCELADO);
        if (aGarantia || aCancelado) {
            if (estadoAntes != null && mismoEstado(estadoAntes, nuevoEstadoPedido)) return;   // no cambió
            String m = nvl(motivo).trim();
            anotarNovedad(pedidoId, aGarantia ? PEDIDO_GARANTIA : PEDIDO_CANCELADO, m, usuario, "Almacén");
            List<TareaCalendario> inst = tareaRepository.findByPedidoTiendaIdAndTipo(pedidoId, TareaCalendario.INSTALACION);
            String razon = m.isEmpty() ? (aGarantia ? "Puesto en garantía desde almacén" : "Cancelado desde almacén") : m;
            if (aGarantia) {
                inst.stream()
                        .filter(t -> t.isActiva() || TareaCalendario.COMPLETADA.equals(t.getEstado()))
                        .max(Comparator.comparing(TareaCalendario::getFechaProgramada))
                        .ifPresent(t -> cambiarDesdeAlmacen(t, TareaCalendario.GARANTIA, razon));
            } else {
                inst.stream().filter(TareaCalendario::isActiva)
                        .forEach(t -> cambiarDesdeAlmacen(t, TareaCalendario.CANCELADA, razon));
            }
            return;
        }
        // Cualquier otro cambio de estado también queda anotado (con fecha y quién), para ver en el
        // listado cuándo se cambió por última vez
        if (estadoAntes != null && nuevoEstadoPedido != null && !mismoEstado(estadoAntes, nuevoEstadoPedido)) {
            anotarNovedad(pedidoId, nuevoEstadoPedido, "", usuario, "Almacén");
        }
        sincronizarEstadoTerminado(pedidoId, nuevoEstadoPedido, usuario);
    }

    /** Cambia la tarea sin volver a tocar el pedido (el almacén ya lo cambió) y avisa en el chat. */
    private void cambiarDesdeAlmacen(TareaCalendario t, String estado, String razon) {
        ChatAlmacenServicio.Antes antes = ChatAlmacenServicio.antesDe(t);
        t.setEstado(estado);
        t.setMotivoEstado(razon.length() > 500 ? razon.substring(0, 500) : razon);
        t.setFechaCompletada(null);
        t.setCompletadaPor("");
        TareaCalendario guardada = tareaRepository.save(t);
        chatAlmacen.tareaGuardada(guardada, antes);
    }

    private void sincronizarEstadoTerminado(int pedidoId, String nuevoEstadoPedido, String usuario) {
        boolean pedidoTerminado = nuevoEstadoPedido != null && TareaCalendario.ESTADOS_PEDIDO_TERMINADO.stream()
                .anyMatch(e -> e.equalsIgnoreCase(nuevoEstadoPedido));
        LocalDateTime ahora = LocalDateTime.now(TareaCalendario.ZONA_COLOMBIA);

        for (TareaCalendario t : tareaRepository.findByPedidoTiendaIdAndTipo(pedidoId, TareaCalendario.INSTALACION)) {
            if (pedidoTerminado && t.isActiva()) {
                t.setEstado(TareaCalendario.COMPLETADA);
                t.setFechaCompletada(ahora);
                t.setCompletadaPor(nvl(usuario));
                tareaRepository.save(t);
                chatAlmacen.tareaTerminada(t.getId());   // ✅ en el chat de almacén
            } else if (!pedidoTerminado && TareaCalendario.COMPLETADA.equals(t.getEstado())) {
                t.setEstado(TareaCalendario.PROGRAMADA);
                t.setFechaCompletada(null);
                t.setCompletadaPor("");
                tareaRepository.save(t);
                chatAlmacen.tareaDesterminada(t.getId());
            }
        }
    }

    /** Valida 1 o 2 instaladores distintos, con rol INSTALADOR y activos. */
    private List<Usuario> resolverInstaladores(Integer id1, Integer id2, List<Usuario> anteriores) {
        return resolverInstaladores(id1, id2, null, anteriores);
    }

    /** El principal, el segundo y los de "➕ Más instaladores" (sin repetir a nadie). */
    private List<Usuario> resolverInstaladores(Integer id1, Integer id2, List<Integer> otros, List<Usuario> anteriores) {
        if (id1 == null) throw new IllegalArgumentException("Elige al menos un instalador.");
        if (id2 != null && id2.equals(id1)) {
            throw new IllegalArgumentException("Elegiste el mismo instalador dos veces.");
        }
        List<Integer> ids = new ArrayList<>();
        ids.add(id1);
        if (id2 != null) ids.add(id2);
        if (otros != null) for (Integer o : otros) if (o != null && !ids.contains(o)) ids.add(o);
        List<Usuario> lista = new ArrayList<>();
        for (Integer idInst : ids) {
            Usuario u = usuarioRepository.findById(idInst)
                    .orElseThrow(() -> new IllegalArgumentException("Uno de los instaladores elegidos no existe."));
            if (!u.isPuedeInstalar()) {
                throw new IllegalArgumentException(u.getUsername() + " no es instalador.");
            }
            boolean yaEstaba = anteriores.stream().anyMatch(a -> a.getId() == u.getId());
            if (!u.isActivo() && !yaEstaba) {
                throw new IllegalArgumentException("La cuenta de " + u.getUsername() + " está desactivada.");
            }
            lista.add(u);
        }
        if (lista.size() > TareaCalendario.MAX_INSTALADORES) {
            throw new IllegalArgumentException("Máximo " + TareaCalendario.MAX_INSTALADORES + " instaladores por tarea.");
        }
        return lista;
    }

    // ═══════════════════════════════════════════════════════════════
    // INSTALADOR
    // ═══════════════════════════════════════════════════════════════

    /** Cualquier tarea donde participa (para verla). */
    public TareaCalendario obtenerParaInstalador(int id, String username) {
        TareaCalendario t = tareaRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Esa tarea ya no existe."));
        if (!t.tieneInstalador(username)) {
            throw new IllegalArgumentException("Esa tarea no está en tu agenda.");
        }
        if (TareaCalendario.CANCELADA.equals(t.getEstado())) {
            throw new IllegalArgumentException("Esa tarea fue cancelada por el jefe.");
        }
        return t;
    }

    /**
     * ¿Este instalador puede CREAR sus propias tareas? Solo el "instalador con permisos"
     * (o un jefe que también instala). El instalador a secas solo ve, termina y pone en garantía.
     */
    public boolean puedeCrearTareas(String username) {
        if (username == null) return false;
        return usuarioRepository.findByUsernameIgnoreCase(username)
                .map(u -> u.isPuedeInstalar() && u.isPuedeCrearTareas())
                .orElse(false);
    }

    /** ¿Puede este instalador editar/eliminar la tarea? Solo si él mismo la creó y tiene permisos. */
    public boolean puedeModificar(TareaCalendario t, String username) {
        return !t.isAsignadaPorAdmin() && t.getCreadoPor() != null && t.getCreadoPor().equalsIgnoreCase(username)
                && puedeCrearTareas(username);
    }

    /**
     * ¿Puede este instalador empezar / marcar como terminada la tarea? Sí, cualquier tarea de su
     * agenda que siga activa (también las instalaciones que le asignó el jefe: al terminarla,
     * el pedido queda "Instalado").
     */
    public boolean puedeCompletar(TareaCalendario t, String username) {
        return t.tieneInstalador(username) && t.isActiva();
    }

    /** ¿Puede ponerla en garantía? Las instalaciones de su agenda que no estén canceladas ni ya en garantía. */
    public boolean puedePonerGarantia(TareaCalendario t, String username) {
        return t.tieneInstalador(username) && t.isInstalacion()
                && !TareaCalendario.CANCELADA.equals(t.getEstado())
                && !TareaCalendario.GARANTIA.equals(t.getEstado());
    }

    private TareaCalendario obtenerParaCompletar(int id, String username) {
        TareaCalendario t = obtenerParaInstalador(id, username);
        if (!puedeCompletar(t, username)) {
            throw new IllegalArgumentException("Esta tarea ya está " + t.getEstadoEtiqueta().toLowerCase() + ".");
        }
        return t;
    }

    /**
     * El instalador pone una instalación de su agenda EN GARANTÍA, con la razón.
     * Igual que si lo hiciera el jefe: el pedido queda en "Garantía" en almacén, la razón queda
     * anotada y sale el aviso en el chat de almacén.
     */
    @Transactional
    public TareaCalendario ponerEnGarantiaComoInstalador(int id, String username, String motivo) {
        TareaCalendario t = obtenerParaInstalador(id, username);
        if (!t.isInstalacion()) throw new IllegalArgumentException("Solo una instalación se puede poner en garantía.");
        if (TareaCalendario.GARANTIA.equals(t.getEstado())) throw new IllegalArgumentException("Esta instalación ya está en garantía.");
        String m = nvl(motivo).trim();
        if (m.isEmpty()) throw new IllegalArgumentException("Escribe la razón de la garantía.");
        if (m.length() > 500) m = m.substring(0, 500);
        final ChatAlmacenServicio.Antes antes = ChatAlmacenServicio.antesDe(t);
        t.setMotivoEstado(m);
        aplicarCambioDeEstado(t, t.getEstado(), TareaCalendario.GARANTIA, t.getPedidoTienda(), null, username, false);
        TareaCalendario guardada = tareaRepository.save(t);
        chatAlmacen.tareaGuardada(guardada, antes);
        return guardada;
    }

    public TareaCalendario obtenerPropiaModificable(int id, String username) {
        TareaCalendario t = obtenerParaInstalador(id, username);
        if (!puedeCrearTareas(username)) {
            throw new IllegalArgumentException("No tienes permiso para crear, editar ni borrar tareas: "
                    + "solo ves lo que te agendan. Pídele al jefe si necesitas ese permiso.");
        }
        if (t.isAsignadaPorAdmin()) {
            throw new IllegalArgumentException("Esta tarea te la asignó el jefe: solo él la puede modificar. "
                    + "Si hay algún problema, avísale.");
        }
        if (!puedeModificar(t, username)) {
            throw new IllegalArgumentException("Esta tarea la agregó " + t.getCreadoPor()
                    + "; solo esa persona la puede editar o eliminar.");
        }
        return t;
    }

    @Transactional
    public TareaCalendario guardarComoInstalador(Integer id, FormularioTarea f, String username) {
        Usuario yo = usuarioRepository.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new IllegalArgumentException("No se encontró tu usuario."));
        if (!yo.isPuedeInstalar()) {
            throw new IllegalArgumentException("Solo los instaladores pueden agregar tareas a su agenda.");
        }
        if (!yo.isPuedeCrearTareas()) {
            throw new IllegalArgumentException("No tienes permiso para crear tareas: solo ves lo que te agendan. "
                    + "Pídele al jefe si necesitas ese permiso.");
        }

        final boolean esNueva = (id == null);
        final TareaCalendario t = esNueva ? new TareaCalendario() : obtenerPropiaModificable(id, username);
        if (!esNueva && TareaCalendario.COMPLETADA.equals(t.getEstado())) {
            throw new IllegalArgumentException("Esta tarea ya está terminada; no se puede modificar.");
        }
        final ChatAlmacenServicio.Antes antes = ChatAlmacenServicio.antesDe(t);   // para el chat de almacén

        String tipo = validarTipo(f.getTipo());
        LocalDateTime fecha = exigirFecha(f.getFechaProgramada());
        int duracion = validarDuracion(f.getDuracionMinutos());

        // Las tareas del instalador son PERSONALES: nunca van ligadas a un pedido de almacén.
        copiarContacto(t, tipo, f);
        t.setTitulo(nvl(f.getTitulo()).trim());
        validarContenido(tipo, t);

        validarCruce(yo, fecha, duracion, esNueva ? null : t.getId(), true);

        t.setTipo(tipo);
        t.setPedidoTienda(null);
        t.setFechaProgramada(fecha);
        t.setDuracionMinutos(duracion);
        t.setNotas(nvl(f.getNotas()).trim());
        if (esNueva) {
            t.getInstaladores().add(yo);
            t.setOrigen(TareaCalendario.ORIGEN_INSTALADOR);
            t.setEstado(TareaCalendario.PROGRAMADA);
            t.setCreadoPor(yo.getUsername());
        }
        TareaCalendario guardada = tareaRepository.save(t);
        chatAlmacen.tareaGuardada(guardada, antes);   // aviso en el chat de almacén
        return guardada;
    }

    @Transactional
    public void eliminarComoInstalador(int id, String username) {
        TareaCalendario t = obtenerPropiaModificable(id, username);
        if (TareaCalendario.COMPLETADA.equals(t.getEstado())) {
            throw new IllegalArgumentException("Esta tarea ya está terminada. Si hay que borrarla, pídeselo al jefe.");
        }
        chatAlmacen.tareaEliminada(t);   // se quita del chat de almacén
        tareaRepository.delete(t);
        // Si era una instalación de un pedido, el pedido vuelve solo a "Instalaciones pendientes".
    }

    @Transactional
    public void iniciar(int id, String username) {
        TareaCalendario t = obtenerParaCompletar(id, username);
        if (!TareaCalendario.PROGRAMADA.equals(t.getEstado())) {
            throw new IllegalArgumentException("Solo se puede empezar una tarea que está Programada.");
        }
        aplicarCambioDeEstado(t, t.getEstado(), TareaCalendario.EN_CURSO, t.getPedidoTienda(), username);
        tareaRepository.save(t);
    }

    @Transactional
    public void completar(int id, String username, String observaciones) {
        TareaCalendario t = obtenerParaCompletar(id, username);
        if (!t.isActiva()) {
            throw new IllegalArgumentException("Esta tarea ya estaba marcada como "
                    + t.getEstadoEtiqueta().toLowerCase() + ".");
        }
        t.setObservacionesInstalador(nvl(observaciones).trim());
        aplicarCambioDeEstado(t, t.getEstado(), TareaCalendario.COMPLETADA, t.getPedidoTienda(), username);
        tareaRepository.save(t);
        chatAlmacen.tareaTerminada(t.getId());   // ✅ en el chat de almacén
    }

    // ═══════════════════════════════════════════════════════════════
    // VALIDACIONES Y ESTADOS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Una INSTALACIÓN siempre sale de un pedido de almacén que está "En Bodega".
     * - Si es un pedido nuevo para esta tarea, debe estar En Bodega.
     * - Si la tarea queda activa, el pedido no puede tener otra instalación activa.
     */
    private PedidoTienda resolverPedidoEnBodega(Integer pedidoId, PedidoTienda pedidoAnterior,
                                                String estado, Integer tareaId) {
        if (pedidoId == null) {
            throw new IllegalArgumentException("Para una instalación debes elegir el pedido que está en bodega.");
        }
        PedidoTienda pedido = pedidoTiendaRepository.findById(pedidoId)
                .orElseThrow(() -> new IllegalArgumentException("El pedido elegido no existe."));

        boolean cambioPedido = pedidoAnterior == null || pedidoAnterior.getId() != pedido.getId();
        if (cambioPedido && !pedidoEn(pedido, PEDIDO_EN_BODEGA) && !pedidoEn(pedido, PEDIDO_GARANTIA)) {
            throw new IllegalArgumentException("El pedido de " + pedido.getNombreCliente() + " está en \""
                    + pedido.getEstado() + "\". Solo se pueden instalar pedidos que están En Bodega o en Garantía.");
        }
        if (TareaCalendario.ESTADOS_ACTIVOS.contains(estado)) {
            boolean yaAsignado = tareaRepository.findByPedidoTiendaIdAndTipoAndEstadoIn(
                            pedido.getId(), TareaCalendario.INSTALACION, TareaCalendario.ESTADOS_ACTIVOS).stream()
                    .anyMatch(otra -> tareaId == null || otra.getId() != tareaId);
            if (yaAsignado) {
                throw new IllegalArgumentException("El pedido de " + pedido.getNombreCliente()
                        + " ya tiene una instalación asignada.");
            }
        }
        return pedido;
    }

    /** Copia a la tarea los datos del cliente que están en el pedido de almacén. */
    private void copiarDatosDelPedido(TareaCalendario t, PedidoTienda pedido) {
        t.setCliente(nvl(pedido.getNombreCliente()));
        t.setDireccion(nvl(pedido.getDireccion()));
        t.setTelefono(nvl(pedido.getTelefono()));
    }

    private String validarTipo(String tipo) {
        if (tipo == null || !TareaCalendario.TIPOS.contains(tipo)) {
            throw new IllegalArgumentException("Elige el tipo de tarea.");
        }
        return tipo;
    }

    private LocalDateTime exigirFecha(String texto) {
        LocalDateTime fecha = parsearFechaFormulario(texto);
        if (fecha == null) throw new IllegalArgumentException("Indica la fecha y la hora.");
        return fecha;
    }

    private int validarDuracion(Integer minutos) {
        int m = (minutos != null) ? minutos : 60;
        if (m < 15 || m > 720) throw new IllegalArgumentException("La duración debe estar entre 15 minutos y 12 horas.");
        return m;
    }

    /** "Otro" no lleva cliente ni teléfono; el resto sí. */
    private void copiarContacto(TareaCalendario t, String tipo, FormularioTarea f) {
        boolean esOtro = TareaCalendario.OTRO.equals(tipo);
        t.setCliente(esOtro ? "" : nvl(f.getCliente()).trim());
        t.setTelefono(esOtro ? "" : nvl(f.getTelefono()).trim());
        t.setDireccion(nvl(f.getDireccion()).trim());
    }

    private void validarContenido(String tipo, TareaCalendario t) {
        if (TareaCalendario.OTRO.equals(tipo)) {
            if (t.getTitulo() == null || t.getTitulo().isBlank()) {
                throw new IllegalArgumentException("Escribe de qué se trata (ej: \"Recoger material en la fábrica\").");
            }
        } else if (t.getCliente() == null || t.getCliente().isBlank()) {
            throw new IllegalArgumentException("Escribe el nombre del cliente.");
        }
    }

    private void validarCruce(Usuario instalador, LocalDateTime inicio, int duracion,
                              Integer excluirId, boolean hablaElInstalador) {
        LocalDateTime fin = inicio.plusMinutes(duracion);
        List<TareaCalendario> cercanas = tareaRepository.findDistinctByInstaladoresIdAndEstadoInAndFechaProgramadaBetween(
                instalador.getId(), TareaCalendario.ESTADOS_ACTIVOS, inicio.minusHours(13), fin);

        for (TareaCalendario otra : cercanas) {
            if (excluirId != null && otra.getId() == excluirId) continue;
            if (otra.getFechaProgramada().isBefore(fin) && otra.getFechaFin().isAfter(inicio)) {
                String quien = hablaElInstalador ? "Ya tienes" : TareaCalendario.nombreVisible(instalador) + " ya tiene";
                String extra = (!hablaElInstalador && !otra.isAsignadaPorAdmin())
                        ? " Es una tarea personal suya: solo queda libre si él la elimina."
                        : "";
                throw new IllegalArgumentException(quien + " " + otra.getTipoEtiqueta().toLowerCase()
                        + " \"" + otra.getTituloMostrado() + "\" de " + otra.getHoraRango()
                        + " ese día, y se cruza con este horario." + extra);
            }
        }
    }

    /**
     * Mantiene sincronizado el pedido de almacén: terminar una instalación ligada → "Instalado";
     * des-terminarla, cambiarle el pedido o eliminarla → el pedido vuelve a "En Bodega".
     */
    private void aplicarCambioDeEstado(TareaCalendario t, String anterior, String nuevo,
                                       PedidoTienda pedidoAnterior, String quien) {
        aplicarCambioDeEstado(t, anterior, nuevo, pedidoAnterior, quien, quien, false);
    }

    /**
     * @param usuario   quién hizo el cambio (para anotar la razón en el pedido)
     * @param eliminando true cuando se borra la tarea: el pedido NO pasa a "Cancelado";
     *                   si estaba en Garantía/Cancelado por esta tarea, vuelve a "En Bodega".
     */
    private void aplicarCambioDeEstado(TareaCalendario t, String anterior, String nuevo,
                                       PedidoTienda pedidoAnterior, String quien, String usuario, boolean eliminando) {
        LocalDateTime ahora = LocalDateTime.now(TareaCalendario.ZONA_COLOMBIA);
        PedidoTienda pedidoNuevo = t.getPedidoTienda();
        boolean mismoPedido = pedidoAnterior != null && pedidoNuevo != null
                && pedidoAnterior.getId() == pedidoNuevo.getId();
        boolean eraCompletada = TareaCalendario.COMPLETADA.equals(anterior);
        boolean quedaCompletada = TareaCalendario.COMPLETADA.equals(nuevo);

        t.setEstado(nuevo);
        if (TareaCalendario.EN_CURSO.equals(nuevo) && t.getFechaInicioReal() == null) {
            t.setFechaInicioReal(ahora);
        }

        if (eraCompletada && pedidoAnterior != null && (!quedaCompletada || !mismoPedido)
                && PEDIDO_INSTALADO.equalsIgnoreCase(pedidoAnterior.getEstado())) {
            pedidoAnterior.setEstado(PEDIDO_EN_BODEGA);
            pedidoTiendaRepository.save(pedidoAnterior);
        }

        if (quedaCompletada) {
            if (!eraCompletada) {
                t.setFechaCompletada(ahora);
                t.setCompletadaPor(quien != null ? quien : "");
            }
            if (pedidoNuevo != null && TareaCalendario.INSTALACION.equals(t.getTipo())
                    && (!eraCompletada || !mismoPedido)) {
                pedidoNuevo.setEstado(PEDIDO_INSTALADO);
                pedidoTiendaRepository.save(pedidoNuevo);
            }
        } else {
            t.setFechaCompletada(null);
            t.setCompletadaPor("");
        }

        // ── Garantía / cancelada → el pedido de almacén queda igual (con la razón anotada) ──
        boolean esInstalacion = TareaCalendario.INSTALACION.equals(t.getTipo());
        boolean eraConRazon = anterior != null && TareaCalendario.ESTADOS_CON_RAZON.contains(anterior);
        if (esInstalacion && eliminando) {
            PedidoTienda p = pedidoAnterior;
            if (p != null && eraConRazon && (pedidoEn(p, PEDIDO_GARANTIA) || pedidoEn(p, PEDIDO_CANCELADO))) {
                p.setEstado(PEDIDO_EN_BODEGA);
                pedidoTiendaRepository.save(p);
            }
        } else if (esInstalacion && pedidoNuevo != null) {
            if (TareaCalendario.GARANTIA.equals(nuevo) && !TareaCalendario.GARANTIA.equals(anterior)) {
                marcarPedido(pedidoNuevo, PEDIDO_GARANTIA, t.getMotivoEstado(), usuario, "Calendario");
            } else if (TareaCalendario.CANCELADA.equals(nuevo) && !TareaCalendario.CANCELADA.equals(anterior)) {
                marcarPedido(pedidoNuevo, PEDIDO_CANCELADO, t.getMotivoEstado(), usuario, "Calendario");
            } else if (eraConRazon && TareaCalendario.ESTADOS_ACTIVOS.contains(nuevo)
                    && (pedidoEn(pedidoNuevo, PEDIDO_GARANTIA) || pedidoEn(pedidoNuevo, PEDIDO_CANCELADO))) {
                // Se deshizo la garantía / cancelación: el pedido vuelve a estar listo para instalar
                pedidoNuevo.setEstado(PEDIDO_EN_BODEGA);
                pedidoTiendaRepository.save(pedidoNuevo);
            }
        }
    }

    /** Pone el pedido en Garantía o Cancelado y anota la razón. */
    private void marcarPedido(PedidoTienda p, String estado, String motivo, String usuario, String origen) {
        if (!pedidoEn(p, estado)) {
            p.setEstado(estado);
            pedidoTiendaRepository.save(p);
        }
        anotarNovedad(p.getId(), estado, motivo, usuario, origen);
    }

    private void anotarNovedad(int pedidoId, String estado, String motivo, String usuario, String origen) {
        String m = nvl(motivo).trim();
        if (m.length() > 500) m = m.substring(0, 500);
        novedadRepository.save(new NovedadPedido(pedidoId, estado, m,
                LocalDateTime.now(TareaCalendario.ZONA_COLOMBIA), nvl(usuario), origen));
    }

    /** La última razón anotada de cada pedido (para el listado de almacén y las pestañas). */
    @Transactional(readOnly = true)
    public Map<Integer, NovedadPedido> ultimasNovedades(Collection<Integer> pedidoIds) {
        Map<Integer, NovedadPedido> r = new HashMap<>();
        if (pedidoIds == null || pedidoIds.isEmpty()) return r;
        for (NovedadPedido n : novedadRepository.findByPedidoIdInOrderByIdDesc(pedidoIds)) {
            r.putIfAbsent(n.getPedidoId(), n);
        }
        return r;
    }

    // ═══════════════════════════════════════════════════════════════
    // CAMBIO RÁPIDO DE ESTADO (botones del calendario)
    // ═══════════════════════════════════════════════════════════════

    /**
     * El jefe toca una tarea en el calendario y elige: Terminada / Instalada, En garantía,
     * Cancelada o Volver a programada. Pasa por las mismas reglas que el formulario.
     */
    @Transactional
    public TareaCalendario cambiarEstadoComoAdmin(int id, String estado, String motivo, String usuarioActual) {
        TareaCalendario t = tareaRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Esa tarea ya no existe."));
        exigirTareaDelJefe(t);
        if (estado == null || !TareaCalendario.ESTADOS.contains(estado)) {
            throw new IllegalArgumentException("Estado no válido.");
        }
        FormularioTarea f = FormularioTarea.desde(t);
        f.setEstado(estado);
        f.setMotivoEstado(TareaCalendario.ESTADOS_CON_RAZON.contains(estado) ? nvl(motivo) : "");
        return guardarComoAdmin(id, f, usuarioActual);
    }

    // ═══════════════════════════════════════════════════════════════
    // SEGUIMIENTO (pestañas de arriba del panel)
    // ═══════════════════════════════════════════════════════════════

    private static final DateTimeFormatter FMT_DIA = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", new Locale("es", "CO"));
    private static final DateTimeFormatter FMT_FECHA_CORTA = DateTimeFormatter.ofPattern("dd/MM/yyyy h:mm a", new Locale("es", "CO"));

    /**
     * Lo que se ve en las pestañas de arriba del panel:
     *  - manana:     pedidos En Bodega sin instalación, con entrega MAÑANA (si mañana es domingo, también el lunes).
     *  - pendientes: lo que lleva MÁS DE UNA SEMANA de atraso: pedidos En Bodega sin instalación con la
     *                entrega vencida hace más de 7 días, e instalaciones agendadas que hace más de 7 días
     *                debieron hacerse y no se terminaron.
     *  - garantias:  pedidos en estado "Garantía" (con la razón, la última instalación y si ya se reagendó).
     *  - cancelados: pedidos en estado "Cancelado" (con la razón) y otros trabajos cancelados de los últimos 90 días.
     *  - bodega:     todos los pedidos En Bodega sin instalación (por si se necesita uno de otro día).
     */
    @Transactional(readOnly = true)
    public Map<String, Object> seguimiento() {
        LocalDate hoy = LocalDate.now(TareaCalendario.ZONA_COLOMBIA);
        LocalDate manana = hoy.plusDays(1);
        LocalDate hastaManana = manana.getDayOfWeek() == java.time.DayOfWeek.SUNDAY ? manana.plusDays(1) : manana;
        LocalDate limiteAtraso = hoy.minusDays(7);

        List<Map<String, Object>> paraManana = new ArrayList<>();
        List<Map<String, Object>> pendientes = new ArrayList<>();
        List<Map<String, Object>> bodega = new ArrayList<>();
        for (PedidoTienda p : instalacionesPendientes()) {
            if (!pedidoEn(p, PEDIDO_EN_BODEGA)) continue;          // los de garantía van en su pestaña
            Map<String, Object> m = pedidoVista(p);
            bodega.add(m);
            if (p.getFechaEntrega() == null) continue;
            LocalDate entrega = p.getFechaEntrega().toLocalDate();
            if (!entrega.isBefore(manana) && !entrega.isAfter(hastaManana)) paraManana.add(m);
            if (entrega.isBefore(limiteAtraso)) {
                Map<String, Object> atrasado = new LinkedHashMap<>(m);
                atrasado.put("motivo", "Sin agendar · la entrega era hace "
                        + java.time.temporal.ChronoUnit.DAYS.between(entrega, hoy) + " días");
                pendientes.add(atrasado);
            }
        }

        // Instalaciones agendadas hace más de una semana que no se terminaron
        for (TareaCalendario t : tareaRepository.findByFechaProgramadaBetweenOrderByFechaProgramadaAsc(
                hoy.minusYears(1).atStartOfDay(), limiteAtraso.atStartOfDay())) {
            if (t.isInstalacion() && t.isActiva() && !t.isTerminada()) {
                Map<String, Object> m = tareaVista(t);
                m.put("motivo", "Agendada para el " + t.getFechaProgramada().format(FMT_FECHA_CORTA)
                        + " y no se ha terminado ("
                        + java.time.temporal.ChronoUnit.DAYS.between(t.getFechaProgramada().toLocalDate(), hoy) + " días)");
                pendientes.add(m);
            }
        }

        // Pedidos en Garantía y Cancelados (el estado lo tiene el pedido de almacén)
        List<PedidoTienda> enGarantia = new ArrayList<>();
        List<PedidoTienda> cancelados = new ArrayList<>();
        for (PedidoTienda p : pedidoTiendaRepository.findAllByOrderByFechaPedidoDescIdDesc()) {
            if (pedidoEn(p, PEDIDO_GARANTIA)) enGarantia.add(p);
            else if (pedidoEn(p, PEDIDO_CANCELADO) && cancelados.size() < 60) cancelados.add(p);
        }
        List<Integer> ids = new ArrayList<>();
        enGarantia.forEach(p -> ids.add(p.getId()));
        cancelados.forEach(p -> ids.add(p.getId()));
        Map<Integer, NovedadPedido> novedades = ultimasNovedades(ids);

        List<Map<String, Object>> listaGarantias = new ArrayList<>();
        for (PedidoTienda p : enGarantia) {
            List<TareaCalendario> inst = tareaRepository.findByPedidoTiendaIdAndTipo(p.getId(), TareaCalendario.INSTALACION);
            Map<String, Object> m = vistaConInstalacion(p, inst, novedades.get(p.getId()));
            inst.stream().filter(TareaCalendario::isActiva)
                    .max(Comparator.comparing(TareaCalendario::getFechaProgramada))
                    .ifPresent(o -> m.put("seguimiento", "📅 Reagendado para el " + o.getFechaProgramada().format(FMT_FECHA_CORTA)
                            + " · " + o.getNombresInstaladores()));
            listaGarantias.add(m);
        }

        List<Map<String, Object>> listaCancelados = new ArrayList<>();
        for (PedidoTienda p : cancelados) {
            List<TareaCalendario> inst = tareaRepository.findByPedidoTiendaIdAndTipo(p.getId(), TareaCalendario.INSTALACION);
            listaCancelados.add(vistaConInstalacion(p, inst, novedades.get(p.getId())));
        }
        // Otros trabajos cancelados (limpieza, arreglo, cotización, otro) de los últimos 90 días
        List<TareaCalendario> recientes = tareaRepository.findByFechaProgramadaBetweenOrderByFechaProgramadaAsc(
                hoy.minusDays(90).atStartOfDay(), hoy.plusYears(1).atStartOfDay());
        for (int i = recientes.size() - 1; i >= 0; i--) {
            TareaCalendario t = recientes.get(i);
            if (TareaCalendario.CANCELADA.equals(t.getEstado()) && !t.isInstalacion()) listaCancelados.add(tareaVista(t));
        }

        Map<String, Object> r = new LinkedHashMap<>();
        String dia = manana.format(FMT_DIA);
        r.put("tituloManana", Character.toUpperCase(dia.charAt(0)) + dia.substring(1)
                + (hastaManana.equals(manana) ? "" : " y lunes"));
        r.put("manana", paraManana);
        r.put("pendientes", pendientes);
        r.put("garantias", listaGarantias);
        r.put("cancelados", listaCancelados);
        r.put("bodega", bodega);
        return r;
    }

    /** Tarjeta de un pedido en Garantía o Cancelado: datos del pedido + su última instalación + la razón. */
    private Map<String, Object> vistaConInstalacion(PedidoTienda p, List<TareaCalendario> inst, NovedadPedido nov) {
        Map<String, Object> m = pedidoVista(p);
        TareaCalendario ultima = inst.stream()
                .filter(t -> !t.isActiva())
                .max(Comparator.comparing(TareaCalendario::getFechaProgramada))
                .orElse(null);
        String motivo = nov != null ? nvl(nov.getMotivo()) : "";
        if (ultima != null) {
            m.put("tareaId", ultima.getId());
            m.put("tipo", "Instalación del " + ultima.getFechaProgramada().format(FMT_FECHA_CORTA));
            m.put("instaladores", ultima.getNombresInstaladores());
            if (motivo.isEmpty()) motivo = nvl(ultima.getMotivoEstado());
        }
        m.put("motivo", motivo);
        if (nov != null) {
            m.put("cuando", nov.getFechaTexto() + (nov.getUsuario() != null && !nov.getUsuario().isBlank() ? " · " + nov.getUsuario() : "")
                    + (nov.getOrigen() != null ? " · desde " + nov.getOrigen().toLowerCase() : ""));
        }
        m.put("url", "/instalaciones/nueva?pedidoId=" + p.getId());
        return m;
    }

    /** Un pedido de almacén para las tarjetas del panel. */
    private Map<String, Object> pedidoVista(PedidoTienda p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("pedidoId", p.getId());
        m.put("tareaId", null);
        m.put("cliente", nvl(p.getNombreCliente()));
        m.put("direccion", nvl(p.getDireccion()));
        m.put("telefono", nvl(p.getTelefono()));
        m.put("entrega", p.getFechaEntrega() != null ? p.getFechaEntrega().format(FMT_FECHA_CORTA) : "Sin definir");
        m.put("entregaVencida", p.getFechaEntrega() != null && p.getFechaEntrega().isBefore(LocalDateTime.now(TareaCalendario.ZONA_COLOMBIA)));
        m.put("productos", productosDe(p));
        m.put("url", "/instalaciones/nueva?pedidoId=" + p.getId());
        m.put("boton", "Agendar instalación");
        return m;
    }

    /** Una tarea (garantía, cancelada o atrasada) para las tarjetas del panel. */
    private Map<String, Object> tareaVista(TareaCalendario t) {
        Map<String, Object> m = new LinkedHashMap<>();
        PedidoTienda p = t.getPedidoTienda();
        m.put("pedidoId", p != null ? p.getId() : null);
        m.put("tareaId", t.getId());
        m.put("tipo", t.getTipoEtiqueta());
        m.put("cliente", t.getTituloMostrado());
        m.put("direccion", nvl(t.getDireccion()));
        m.put("telefono", nvl(t.getTelefono()));
        m.put("fecha", t.getFechaProgramada() != null ? t.getFechaProgramada().format(FMT_FECHA_CORTA) : "");
        m.put("instaladores", t.getNombresInstaladores());
        m.put("motivo", nvl(t.getMotivoEstado()));
        m.put("productos", p != null ? productosDe(p) : "");
        m.put("url", "/instalaciones/" + t.getId() + "/editar");
        m.put("boton", "Ver / editar");
        return m;
    }

    private static String productosDe(PedidoTienda p) {
        if (p.getDetalles() == null) return "";
        return p.getDetalles().stream()
                .map(d -> nvl(d.getProducto()) + " ×" + d.getCantidad())
                .collect(Collectors.joining(", "));
    }

    // ═══════════════════════════════════════════════════════════════
    // FORMATO PARA FULLCALENDAR
    // ═══════════════════════════════════════════════════════════════

    public Map<String, Object> aEvento(TareaCalendario t, boolean prefijarInstaladores, String urlDetalle) {
        String titulo = (prefijarInstaladores ? t.getNombresInstaladores() + ": " : "")
                + t.getTipoEtiqueta() + " · " + t.getTituloMostrado();

        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("urlDetalle", urlDetalle);
        extra.put("tipo", t.getTipoEtiqueta());
        extra.put("estado", t.getEstadoEtiqueta());
        extra.put("origen", t.getOrigenEtiqueta());
        extra.put("instaladores", t.getNombresInstaladores());
        extra.put("direccion", t.getDireccion());
        extra.put("horario", t.getFechaProgramada().format(FMT_HORA) + " – " + t.getFechaFin().format(FMT_HORA));
        extra.put("cliente", t.getTituloMostrado());
        extra.put("motivo", nvl(t.getMotivoEstado()));
        extra.put("color", t.getColor());
        extra.put("estadoCodigo", t.getEstado());
        extra.put("tipoCodigo", t.getTipo());
        extra.put("delJefe", t.isAsignadaPorAdmin());
        extra.put("pedidoId", t.getPedidoTienda() != null ? t.getPedidoTienda().getId() : null);

        List<String> clases = new ArrayList<>();
        if (t.isTerminada()) clases.add("evento-terminado");
        // Trabajos que no son instalaciones: al completarse NO cambian de color, solo se aclaran.
        if (t.isTerminada() && !t.isInstalacion()) clases.add("evento-hecho");
        else if (TareaCalendario.CANCELADA.equals(t.getEstado())) clases.add("evento-cancelado");
        else if (TareaCalendario.GARANTIA.equals(t.getEstado())) clases.add("evento-garantia");
        else if (t.isVencida()) clases.add("evento-vencido");
        else if (TareaCalendario.EN_CURSO.equals(t.getEstado())) clases.add("evento-en-curso");
        if (!t.isAsignadaPorAdmin()) clases.add("evento-personal");

        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("id", t.getId());
        ev.put("title", titulo);
        ev.put("start", t.getFechaProgramada().format(FMT_ISO));
        ev.put("end", t.getFechaFin().format(FMT_ISO));
        ev.put("backgroundColor", t.getColor());
        ev.put("borderColor", t.getColor());
        ev.put("textColor", "#ffffff");
        ev.put("classNames", clases);
        ev.put("extendedProps", extra);
        return ev;
    }

    // ═══════════════════════════════════════════════════════════════
    // FECHAS
    // ═══════════════════════════════════════════════════════════════

    /** FullCalendar manda "2026-09-28T00:00:00-05:00"; se usa la parte local. */
    public static LocalDateTime parsearFechaCalendario(String texto) {
        if (texto == null || texto.isBlank()) return null;
        String s = texto.trim();
        try {
            if (s.length() >= 19) return LocalDateTime.parse(s.substring(0, 19));
            if (s.length() >= 16) return LocalDateTime.parse(s.substring(0, 16));
            return LocalDate.parse(s.substring(0, 10)).atStartOfDay();
        } catch (Exception e) {
            return null;
        }
    }

    /** Acepta "2026-10-05" (se asume 8:00 a.m.) o "2026-10-05T09:30". */
    public static LocalDateTime parsearFechaFormulario(String texto) {
        if (texto == null || texto.isBlank()) return null;
        String s = texto.trim();
        try {
            if (s.length() <= 10) return LocalDate.parse(s).atTime(8, 0);
            return LocalDateTime.parse(s.substring(0, 16));
        } catch (Exception e) {
            return null;
        }
    }

    private static String nvl(String s) {
        return s != null ? s : "";
    }
}