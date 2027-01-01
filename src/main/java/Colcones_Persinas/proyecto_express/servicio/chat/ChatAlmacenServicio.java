package Colcones_Persinas.proyecto_express.servicio.chat;

import Colcones_Persinas.proyecto_express.controlador.cotizaciones.CotizacionControlador;
import Colcones_Persinas.proyecto_express.modelo.almacen.DetallePedidoTienda;
import Colcones_Persinas.proyecto_express.modelo.almacen.PedidoTienda;
import Colcones_Persinas.proyecto_express.modelo.chat.IntegranteAlmacen;
import Colcones_Persinas.proyecto_express.modelo.chat.MensajeAlmacen;
import Colcones_Persinas.proyecto_express.modelo.instalaciones.TareaCalendario;
import Colcones_Persinas.proyecto_express.modelo.usuarios.Usuario;
import Colcones_Persinas.proyecto_express.repository.chat.IntegranteAlmacenRepository;
import Colcones_Persinas.proyecto_express.repository.chat.MensajeAlmacenRepository;
import Colcones_Persinas.proyecto_express.repository.instalaciones.TareaCalendarioRepository;
import Colcones_Persinas.proyecto_express.repository.usuarios.UsuarioRepository;
import Colcones_Persinas.proyecto_express.servicio.chat.ChatCotizacionesServicio.Persona;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Chat de ALMACÉN: un grupo como el de WhatsApp, pero dentro del programa, SOLO para lo del almacén
 * (pedidos, garantías, fotos de pedidos y lo que escriban sus integrantes).
 *
 * ⚠ DESDE AHORA lo de las instalaciones (lo programado a las 7 pm y los avisos del calendario) va en el
 *   chat de INSTALADORES (ChatInstaladoresServicio, /chat-instaladores). Los métodos tareaGuardada,
 *   tareaEliminada, tareaTerminada y tareaDesterminada siguen aquí porque los llama CalendarioServicio,
 *   pero solo le pasan el aviso al chat de instaladores. Los instaladores (rol INSTALADOR) ya no entran aquí.
 *
 * Cómo era antes (ahora en el chat de instaladores):
 *
 *  - Todas las noches a las 7:00 pm (hora Colombia) llega lo programado para el día siguiente.
 *    Ese bloque se arma siempre desde el calendario: si algo cambia, se ve al día y en orden.
 *  - Igual que el chat de cotizaciones, al grupo SOLO llega lo de último momento: lo que cambia
 *    en un día que YA se publicó (hoy, o mañana después de las 7 pm):
 *      🆕 se programa algo nuevo · 🕑 lo reprograman · 👷 cambian los instaladores
 *      ✅ lo terminan · ❌ lo cancelan o lo borran (sus avisos se quitan del grupo).
 *    Lo que se programa para días que todavía no se han publicado NO sale en el chat: aparece
 *    solo en el bloque de las 7 pm de la noche anterior.
 *  - Los integrantes pueden escribir. Cada mensaje nuevo manda notificación al celular.
 *  - Integrantes: los que agreguen los administradores. Fabián siempre está.
 *  - Roles: ADMINISTRADOR (agrega y quita gente, borra mensajes de cualquiera, nombra o quita
 *    administradores) y USUARIO (escribe y borra solo lo suyo). Fabián es
 *    administradores siempre; a los demás los nombra un administrador con el botón 👥.
 *
 * Los avisos se publican DESPUÉS de que el calendario guarda de verdad: si el guardado falla,
 * no sale nada en el grupo. Y si el chat falla, el calendario guarda igual.
 */
@Service
public class ChatAlmacenServicio {

    private static final Logger log = LoggerFactory.getLogger(ChatAlmacenServicio.class);

    public static final ZoneId ZONA = TareaCalendario.ZONA_COLOMBIA;
    public static final String URL_CHAT = "/chat-almacen";
    public static final int MAX_TEXTO = 1000;

    /** A esta hora llega "Programado para mañana". */
    static final LocalTime HORA_AGENDA = LocalTime.of(19, 0);

    private static final Locale ES = Locale.of("es", "CO");
    private static final DateTimeFormatter FMT_CORTA = DateTimeFormatter.ofPattern("EEE d/MM", ES);

    private final MensajeAlmacenRepository mensajeRepository;
    private final IntegranteAlmacenRepository integranteRepository;
    private final TareaCalendarioRepository tareaRepository;
    private final UsuarioRepository usuarioRepository;
    private final WebPushServicio webPush;
    private final TransactionTemplate nuevaTransaccion;
    /** Lo de instalaciones va al chat de instaladores. */
    private final ChatInstaladoresServicio chatInstaladores;

    public ChatAlmacenServicio(MensajeAlmacenRepository mensajeRepository,
                               IntegranteAlmacenRepository integranteRepository,
                               TareaCalendarioRepository tareaRepository,
                               UsuarioRepository usuarioRepository,
                               WebPushServicio webPush,
                               PlatformTransactionManager transactionManager,
                               ChatInstaladoresServicio chatInstaladores) {
        this.chatInstaladores = chatInstaladores;
        this.mensajeRepository = mensajeRepository;
        this.integranteRepository = integranteRepository;
        this.tareaRepository = tareaRepository;
        this.usuarioRepository = usuarioRepository;
        this.webPush = webPush;
        if (transactionManager != null) {
            this.nuevaTransaccion = new TransactionTemplate(transactionManager);
            this.nuevaTransaccion.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        } else {
            this.nuevaTransaccion = null;
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // INTEGRANTES
    // ═══════════════════════════════════════════════════════════════

    /** Fabián: siempre está y es administrador; nadie le quita el rol. */
    public boolean esAdminFijo(String usuario) {
        return usuario != null && CotizacionControlador.ADMINISTRADORES_CHAT.contains(normal(usuario));
    }

    /** Administrador del grupo: el fijo, o alguien a quien un administrador nombró. */
    public boolean esAdministrador(String usuario) {
        if (usuario == null || usuario.isBlank()) return false;
        if (esAdminFijo(usuario) || esAdminGeneralConectado(usuario)) return true;
        return integranteRepository.findByUsernameIgnoreCase(usuario.trim())
                .map(i -> Boolean.TRUE.equals(i.getAdministrador())).orElse(false);
    }

    public boolean esIntegrante(String usuario) {
        if (usuario == null || usuario.isBlank()) return false;
        Optional<Usuario> u = usuarioRepository.findByUsernameIgnoreCase(usuario.trim());
        if (u.isPresent() && !u.get().isActivo()) return false;
        // Los instaladores tienen su propio chat (instaladores): aquí ya no entran
        if (u.isPresent() && esSoloInstalador(u.get())) return false;
        if (esAdminGeneralConectado(usuario)) return true;
        return esAdminFijo(usuario) || integranteRepository.findByUsernameIgnoreCase(usuario.trim()).isPresent();
    }
    /** Rol INSTALADOR (con o sin permisos): va al chat de instaladores, no a este. */
    private static boolean esSoloInstalador(Usuario u) {
        return "INSTALADOR".equals(u.getRol());
    }

    /** El SUPER USUARIO (rol SUPERUSUARIO) que está conectado ve y maneja todo, aunque no esté en el chat. */
    private static boolean esAdminGeneralConectado(String usuario) {
        org.springframework.security.core.Authentication auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || usuario == null) return false;
        if (!auth.getName().trim().equalsIgnoreCase(usuario.trim())) return false;
        return auth.getAuthorities().stream().anyMatch(a -> "ROLE_SUPERUSUARIO".equals(a.getAuthority()));
    }


    /** Un administrador nombra (true) o quita (false) a otro integrante como administrador. */
    public void cambiarAdministrador(String usuario, boolean admin, String quien) {
        if (!esAdministrador(quien)) throw new IllegalArgumentException("Solo un administrador puede cambiar los roles.");
        if (!esIntegrante(usuario)) throw new IllegalArgumentException("Esa persona no está en el chat.");
        if (esAdminFijo(usuario)) throw new IllegalArgumentException("A Fabián no se le puede quitar el rol de administrador.");
        IntegranteAlmacen i = filaDe(usuario);
        i.setAdministrador(admin);
        integranteRepository.save(i);
    }

    public List<String> integrantes() {
        Set<String> lista = new LinkedHashSet<>();
        for (String a : new java.util.TreeSet<>(CotizacionControlador.ADMINISTRADORES_CHAT)) {
            if (usuarioRepository.findByUsernameIgnoreCase(a).isPresent()) lista.add(a);
        }
        for (IntegranteAlmacen i : integranteRepository.findAllByOrderByUsernameAsc()) lista.add(normal(i.getUsername()));
        List<String> activos = new ArrayList<>();
        for (String u : lista) {
            Optional<Usuario> us = usuarioRepository.findByUsernameIgnoreCase(u);
            if (us.isPresent() && us.get().isActivo() && !esSoloInstalador(us.get())) activos.add(u);
        }
        return activos;
    }

    public List<Persona> integrantesParaMostrar() {
        List<Persona> r = new ArrayList<>();
        for (String u : integrantes()) {
            boolean fijo = esAdminFijo(u);
            r.add(new Persona(u, nombreDe(u), esAdministrador(u), fijo, fijo, webPush.tieneSuscripcion(u)));
        }
        return r;
    }

    public List<Persona> usuariosParaAgregar() {
        Set<String> ya = new LinkedHashSet<>(integrantes());
        List<Persona> r = new ArrayList<>();
        for (Usuario u : usuarioRepository.findAllByOrderByUsernameAsc()) {
            if (!u.isActivo() || u.getUsername() == null || ya.contains(normal(u.getUsername()))) continue;
            if (esSoloInstalador(u)) continue;   // los instaladores están en su propio chat
            r.add(new Persona(normal(u.getUsername()), nombreDe(u.getUsername()), false, false, false, false));
        }
        return r;
    }

    public void agregar(String usuario, String quien) {
        Optional<Usuario> u = usuarioRepository.findByUsernameIgnoreCase(usuario == null ? "" : usuario.trim());
        if (u.isEmpty()) throw new IllegalArgumentException("Ese usuario no existe.");
        if (integranteRepository.findByUsernameIgnoreCase(u.get().getUsername()).isPresent()) return;
        IntegranteAlmacen i = new IntegranteAlmacen();
        i.setUsername(normal(u.get().getUsername()));
        i.setAgregadoPor(quien);
        i.setFechaAgregado(LocalDateTime.now(ZONA));
        i.setUltimoLeidoId(mensajeRepository.findTopByOrderByIdDesc().map(MensajeAlmacen::getId).orElse(0L));
        integranteRepository.save(i);
    }

    public void quitar(String usuario) {
        if (esAdminFijo(usuario)) throw new IllegalArgumentException("A Fabián no se le puede sacar del chat.");
        integranteRepository.findByUsernameIgnoreCase(usuario == null ? "" : usuario.trim())
                .ifPresent(integranteRepository::delete);
    }

    public String nombreDe(String usuario) {
        if (usuario == null || usuario.isBlank()) return "";
        return usuarioRepository.findByUsernameIgnoreCase(usuario.trim())
                .map(u -> u.getNombreCompleto() != null && !u.getNombreCompleto().isBlank()
                        ? u.getNombreCompleto().trim() : u.getUsername())
                .orElse(usuario);
    }

    // ═══════════════════════════════════════════════════════════════
    // LEÍDOS
    // ═══════════════════════════════════════════════════════════════

    public long noLeidos(String usuario) {
        if (!esIntegrante(usuario)) return 0;
        Long leido = filaDe(usuario).getUltimoLeidoId();
        return mensajeRepository.contarNuevosParaUsuario(leido != null ? leido : 0L, usuario);
    }

    public void marcarLeido(String usuario, long hastaId) {
        if (!esIntegrante(usuario)) return;
        IntegranteAlmacen i = filaDe(usuario);
        if (i.getUltimoLeidoId() == null || hastaId > i.getUltimoLeidoId()) {
            i.setUltimoLeidoId(hastaId);
            integranteRepository.save(i);
        }
    }

    private IntegranteAlmacen filaDe(String usuario) {
        return integranteRepository.findByUsernameIgnoreCase(usuario.trim()).orElseGet(() -> {
            IntegranteAlmacen i = new IntegranteAlmacen();
            i.setUsername(normal(usuario));
            i.setAgregadoPor("programa");
            i.setFechaAgregado(LocalDateTime.now(ZONA));
            i.setUltimoLeidoId(0L);
            return integranteRepository.save(i);
        });
    }

    // ═══════════════════════════════════════════════════════════════
    // MENSAJES
    // ═══════════════════════════════════════════════════════════════

    public MensajeAlmacen escribir(String usuario, String texto) {
        if (!esIntegrante(usuario)) throw new IllegalArgumentException("No estás en el chat de almacén.");
        String t = texto == null ? "" : texto.strip();
        if (t.isEmpty()) throw new IllegalArgumentException("Escribe algo para enviar.");
        if (t.length() > MAX_TEXTO) t = t.substring(0, MAX_TEXTO);

        MensajeAlmacen m = new MensajeAlmacen();
        m.setTipo(MensajeAlmacen.TEXTO);
        m.setAutorUsuario(normal(usuario));
        m.setAutorNombre(nombreDe(usuario));
        m.setTexto(t);
        m.setFechaHora(LocalDateTime.now(ZONA));
        mensajeRepository.save(m);
        marcarLeido(usuario, m.getId());

        notificarATodosMenos(usuario, "💬 " + primerNombre(m.getAutorNombre()) + " · Almacén", t, false);
        return m;
    }

    /**
     * Publica una FOTO o un VIDEO en el chat (lo subido a un pedido, ej. una garantía, o directo en el chat).
     * Un mensaje por archivo: el primero lleva el texto.
     */
    public MensajeAlmacen publicarAdjunto(String usuario, String texto, Long adjuntoId, boolean video, boolean avisar) {
        String t = texto == null ? "" : texto.strip();
        if (t.length() > MAX_TEXTO) t = t.substring(0, MAX_TEXTO);
        MensajeAlmacen m = new MensajeAlmacen();
        m.setTipo(MensajeAlmacen.TEXTO);
        m.setAutorUsuario(normal(usuario));
        m.setAutorNombre(nombreDe(usuario));
        m.setTexto(t);
        m.setAdjuntoId(adjuntoId);
        m.setAdjuntoTipo(video ? "video" : "imagen");
        m.setFechaHora(LocalDateTime.now(ZONA));
        mensajeRepository.save(m);
        if (esIntegrante(usuario)) marcarLeido(usuario, m.getId());
        if (avisar) {
            notificarATodosMenos(usuario, (video ? "🎥 " : "📷 ") + primerNombre(m.getAutorNombre()) + " · Almacén",
                    t.isEmpty() ? (video ? "Envió un video" : "Envió una foto") : t, false);
        }
        return m;
    }

    public void borrarMensaje(long id, String usuario) {
        MensajeAlmacen m = mensajeRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Ese mensaje ya no existe."));
        if (!MensajeAlmacen.TEXTO.equals(m.getTipo())) {
            throw new IllegalArgumentException("Los mensajes del programa se quitan solos al borrar o cancelar la tarea.");
        }
        boolean suyo = m.getAutorUsuario() != null && m.getAutorUsuario().equalsIgnoreCase(usuario);
        if (!suyo && !esAdministrador(usuario)) throw new IllegalArgumentException("Solo puedes borrar tus mensajes.");
        mensajeRepository.delete(m);
    }

    /** Los últimos 200 mensajes, listos para pintar (las tareas tal como están ahora en el calendario). */
    @Transactional(readOnly = true)
    public List<MensajeVista> listar(String usuario) {
        List<MensajeAlmacen> ultimos = new ArrayList<>(mensajeRepository.findTop200ByOrderByIdDesc());
        Collections.reverse(ultimos);
        // Lo de instalaciones (agendas y avisos viejos) ya no se muestra aquí: va en el chat de instaladores
        ultimos.removeIf(m -> !MensajeAlmacen.TEXTO.equals(m.getTipo()));

        Map<LocalDate, List<TareaVista>> agendas = new HashMap<>();
        Set<Integer> idsTareas = new LinkedHashSet<>();
        for (MensajeAlmacen m : ultimos) {
            if (MensajeAlmacen.AGENDA.equals(m.getTipo()) && m.getFechaAgenda() != null) {
                agendas.computeIfAbsent(m.getFechaAgenda(), f -> {
                    List<TareaVista> l = new ArrayList<>();
                    for (TareaCalendario t : tareasDelDia(f)) l.add(TareaVista.de(t, false));
                    return l;
                });
            } else if (MensajeAlmacen.AVISO.equals(m.getTipo()) && m.getTareaId() != null) {
                idsTareas.add(m.getTareaId());
            }
        }
        Map<Integer, TareaVista> tareas = new HashMap<>();
        for (TareaCalendario t : tareaRepository.findAllById(idsTareas)) {
            if (!TareaCalendario.CANCELADA.equals(t.getEstado())) tareas.put(t.getId(), TareaVista.de(t, true));
        }

        boolean admin = esAdministrador(usuario);
        List<MensajeVista> r = new ArrayList<>();
        for (MensajeAlmacen m : ultimos) {
            boolean mio = m.getAutorUsuario() != null && m.getAutorUsuario().equalsIgnoreCase(usuario);
            String fecha = m.getFechaHora() != null ? m.getFechaHora().toLocalDate().toString() : "";
            String hora = m.getFechaHora() != null ? textoHora(m.getFechaHora().toLocalTime()) : "";
            if (MensajeAlmacen.AGENDA.equals(m.getTipo())) {
                r.add(new MensajeVista(m.getId(), m.getTipo(), "", "Programa", false, m.getTexto(), fecha, hora,
                        agendas.getOrDefault(m.getFechaAgenda(), List.of()), null, false, null, null));
            } else if (MensajeAlmacen.AVISO.equals(m.getTipo())) {
                TareaVista t = tareas.get(m.getTareaId());
                if (t == null) continue;   // la tarea ya no existe o se canceló
                r.add(new MensajeVista(m.getId(), m.getTipo(), "", "Programa", false, m.getTexto(), fecha, hora,
                        null, t, false, null, null));
            } else {
                r.add(new MensajeVista(m.getId(), m.getTipo(), m.getAutorUsuario(), m.getAutorNombre(), mio,
                        m.getTexto(), fecha, hora, null, null, mio || admin, m.getAdjuntoId(), m.getAdjuntoTipo()));
            }
        }
        return r;
    }

    // ═══════════════════════════════════════════════════════════════
    // 7 PM: LO PROGRAMADO PARA MAÑANA
    // ═══════════════════════════════════════════════════════════════

    /** Ya no se programa aquí: lo de las 7 pm lo publica el chat de instaladores. */
    public void publicarALas7() {
        chatInstaladores.publicarALas7();
    }

    public void revisarAgendaPendiente() {
        chatInstaladores.revisarAgendaPendiente();
    }

    /** Ahora va al chat de instaladores. */
    public boolean publicarAgendaSiFalta(LocalDate dia) {
        return chatInstaladores.publicarAgendaSiFalta(dia);
    }

    /** (Lo de antes, ya no se usa: quedó por si hay que volver atrás.) */
    synchronized boolean publicarAgendaEnAlmacenViejo(LocalDate dia) {
        try {
            if (mensajeRepository.existsByTipoAndFechaAgenda(MensajeAlmacen.AGENDA, dia)) return false;
            List<TareaCalendario> tareas = tareasDelDia(dia);
            if (dia.getDayOfWeek() == DayOfWeek.SUNDAY && tareas.isEmpty()) return false;

            MensajeAlmacen m = new MensajeAlmacen();
            m.setTipo(MensajeAlmacen.AGENDA);
            m.setTexto("📅 Programado para el " + fechaLarga(dia));
            m.setFechaAgenda(dia);
            m.setFechaHora(LocalDateTime.now(ZONA));
            mensajeRepository.save(m);

            StringBuilder cuerpo = new StringBuilder();
            if (tareas.isEmpty()) {
                cuerpo.append("No hay nada programado.");
            } else {
                cuerpo.append(tareas.size()).append(tareas.size() == 1 ? " trabajo: " : " trabajos: ");
                for (int i = 0; i < tareas.size(); i++) {
                    if (i > 0) cuerpo.append(" · ");
                    cuerpo.append(tareas.get(i).getHoraInicio()).append(" ").append(primerNombre(tareas.get(i).getTituloMostrado()));
                }
            }
            boolean esManana = dia.equals(LocalDate.now(ZONA).plusDays(1));
            notificarATodosMenos(null, esManana ? "📅 Programado para mañana" : m.getTexto(), cuerpo.toString(), false);
            log.info("[Chat almacén] Se publicó lo programado para el {} ({} tareas).", dia, tareas.size());
            return true;
        } catch (Exception e) {
            log.warn("[Chat almacén] No se pudo publicar lo programado para el {}: {}", dia, e.toString());
            return false;
        }
    }

    private List<TareaCalendario> tareasDelDia(LocalDate dia) {
        return tareaRepository.findByFechaProgramadaBetweenOrderByFechaProgramadaAsc(dia.atStartOfDay(), dia.atTime(23, 59, 59))
                .stream()
                .filter(t -> !TareaCalendario.CANCELADA.equals(t.getEstado())
                        && !TareaCalendario.GARANTIA.equals(t.getEstado()))
                .collect(Collectors.toList());
    }

    // ═══════════════════════════════════════════════════════════════
    // CAMBIOS EN EL CALENDARIO (los llama CalendarioServicio)
    // ═══════════════════════════════════════════════════════════════

    /** Foto de cómo estaba una tarea ANTES de guardarla (para saber qué cambió). */
    public static Antes antesDe(TareaCalendario t) {
        if (t == null || t.getId() == 0) return null;
        return new Antes(t.getFechaProgramada(), firmaInstaladores(t), t.getEstado());
    }

    /**
     * Después de guardar una tarea (jefe o instalador). Decide qué avisar:
     *  - nueva (o reactivada)          → 🆕
     *  - cambió la fecha/hora          → 🕑 (se quita el aviso viejo)
     *  - cambiaron los instaladores    → 👷 (se quita el aviso viejo)
     *  - quedó terminada               → ✅
     *  - quedó cancelada               → se quitan sus avisos y ❌ al celular
     *  - pasó a garantía               → 🛠️ con la razón
     * Solo avisa de tareas de hoy en adelante (lo que se registra con fecha pasada no se anuncia),
     * salvo cuando se termina.
     */
    public void tareaGuardada(TareaCalendario t, Antes antes) {
        chatInstaladores.tareaGuardada(t, antes);
    }

    /** (Lo de antes, ya no se usa.) */
    void tareaGuardadaEnAlmacenViejo(TareaCalendario t, Antes antes) {
        if (t == null) return;
        final int id = t.getId();
        final boolean nueva = antes == null;
        final String estadoAntes = nueva ? null : antes.estado();
        final String estadoNuevo = t.getEstado();
        final boolean cambioFecha = !nueva && antes.fecha() != null && !antes.fecha().equals(t.getFechaProgramada());
        final boolean cambioInstaladores = !nueva && !firmaInstaladores(t).equals(antes.instaladores());
        final String resumenCancelada = resumen(t);
        final LocalDateTime fecha = t.getFechaProgramada();
        final LocalDateTime fechaAntes = nueva ? null : antes.fecha();
        final String motivo = t.getMotivoEstado() != null ? t.getMotivoEstado().trim() : "";
        final String clienteTarea = t.getTituloMostrado();

        despuesDeConfirmar(() -> {
            boolean cancelada = TareaCalendario.CANCELADA.equals(estadoNuevo);
            boolean eraCancelada = TareaCalendario.CANCELADA.equals(estadoAntes);
            if (cancelada) {
                if (!eraCancelada) {
                    quitarAvisos(id);
                    if (diaPublicado(fecha)) {
                        notificarATodosMenos(null, "❌ Se canceló: " + resumenCancelada.split(" · ")[0],
                                resumenCancelada, false);
                    }
                }
                return;
            }
            TareaCalendario actual = tareaRepository.findById(id).orElse(null);
            if (actual == null) return;

            boolean completada = TareaCalendario.COMPLETADA.equals(estadoNuevo);
            boolean eraCompletada = TareaCalendario.COMPLETADA.equals(estadoAntes);
            if (eraCompletada && !completada) quitarAvisos(id, MensajeAlmacen.EVENTO_TERMINADA);

            // Solo lo de último momento (un día que ya salió en el chat) se avisa en el grupo
            boolean publicado = diaPublicado(fecha);
            if ((nueva || eraCancelada) && publicado) {
                publicarAviso(actual, MensajeAlmacen.EVENTO_PROGRAMADA, "🆕 De último momento · " + nuevoTexto(actual), true);
            } else if ((cambioFecha || cambioInstaladores) && publicado) {
                String titulo = cambioFecha ? "🕑 Se reprogramó: " + actual.getTipoEtiqueta()
                                            : "👷 Cambiaron los instaladores: " + actual.getTipoEtiqueta();
                publicarAviso(actual, MensajeAlmacen.EVENTO_PROGRAMADA, titulo, true);
            } else if (cambioFecha && !publicado) {
                // Se fue para un día que todavía no se publica: su aviso se quita del grupo y,
                // si estaba en un día ya publicado, solo se avisa al celular
                quitarAvisos(id, MensajeAlmacen.EVENTO_PROGRAMADA);
                if (diaPublicado(fechaAntes)) {
                    notificarATodosMenos(null, "📆 Se movió: " + actual.getTipoEtiqueta(),
                            actual.getTituloMostrado() + " pasó para el " + fechaLarga(fecha.toLocalDate()), false);
                }
            }
            if (completada && !eraCompletada && publicado) avisarTerminada(actual);

            boolean garantia = TareaCalendario.GARANTIA.equals(estadoNuevo);
            if (garantia && !TareaCalendario.GARANTIA.equals(estadoAntes)) {
                notificarATodosMenos(null, "🛠️ Pasó a garantía: " + clienteTarea,
                        motivo.isEmpty() ? resumenCancelada : "Razón: " + motivo, false);
            }
        });
    }

    /** Antes de borrar una tarea: se quitan sus avisos y se avisa al celular (si era de hoy en adelante). */
    public void tareaEliminada(TareaCalendario t) {
        chatInstaladores.tareaEliminada(t);
    }

    /** (Lo de antes, ya no se usa.) */
    void tareaEliminadaEnAlmacenViejo(TareaCalendario t) {
        if (t == null) return;
        final int id = t.getId();
        final String resumen = resumen(t);
        final LocalDateTime fecha = t.getFechaProgramada();
        final boolean yaCancelada = TareaCalendario.CANCELADA.equals(t.getEstado());
        despuesDeConfirmar(() -> {
            quitarAvisos(id);
            if (diaPublicado(fecha) && !yaCancelada) {
                notificarATodosMenos(null, "❌ Se canceló: " + resumen.split(" · ")[0], resumen, false);
            }
        });
    }

    /** El instalador la marcó como terminada, o el almacén pasó el pedido a "Instalado"/"Terminado". */
    public void tareaTerminada(int id) {
        chatInstaladores.tareaTerminada(id);
    }

    /** (Lo de antes, ya no se usa.) */
    void tareaTerminadaEnAlmacenViejo(int id) {
        despuesDeConfirmar(() -> tareaRepository.findById(id)
                .filter(t -> diaPublicado(t.getFechaProgramada()))
                .ifPresent(this::avisarTerminada));
    }

    /**
     * ¿Ese día ya salió en el chat? Hoy siempre cuenta; un día futuro cuenta solo si ya se publicó
     * su bloque de las 7 pm (o sea, mañana después de las 7). Los días pasados no.
     */
    private boolean diaPublicado(LocalDateTime fecha) {
        if (fecha == null) return false;
        LocalDate dia = fecha.toLocalDate();
        LocalDate hoy = LocalDate.now(ZONA);
        if (dia.isBefore(hoy)) return false;
        if (dia.equals(hoy)) return true;
        return mensajeRepository.existsByTipoAndFechaAgenda(MensajeAlmacen.AGENDA, dia);
    }

    /** El almacén devolvió el pedido a un estado anterior: se quita el ✅. */
    public void tareaDesterminada(int id) {
        chatInstaladores.tareaDesterminada(id);
    }

    /** (Lo de antes, ya no se usa.) */
    void tareaDesterminadaEnAlmacenViejo(int id) {
        despuesDeConfirmar(() -> quitarAvisos(id, MensajeAlmacen.EVENTO_TERMINADA));
    }

    private void avisarTerminada(TareaCalendario t) {
        String quien = t.getCompletadaPor() != null && !t.getCompletadaPor().isBlank()
                ? " · por " + primerNombre(nombreDe(t.getCompletadaPor())) : "";
        String titulo = "✅ " + (t.isInstalacion() ? "Instalación terminada" : t.getTipoEtiqueta() + " completada");
        publicarAviso(t, MensajeAlmacen.EVENTO_TERMINADA, titulo, false);
        notificarATodosMenos(null, titulo, t.getTituloMostrado() + quien, false);
    }

    /** Pone el aviso (quitando el anterior del mismo tipo de esa tarea) y avisa al celular si se pide. */
    private void publicarAviso(TareaCalendario t, String evento, String titulo, boolean notificar) {
        quitarAvisos(t.getId(), evento);
        MensajeAlmacen m = new MensajeAlmacen();
        m.setTipo(MensajeAlmacen.AVISO);
        m.setTexto(titulo);
        m.setTareaId(t.getId());
        m.setEvento(evento);
        m.setFechaHora(LocalDateTime.now(ZONA));
        mensajeRepository.save(m);
        if (notificar) notificarATodosMenos(null, titulo, resumen(t), false);
    }

    private void quitarAvisos(int tareaId) {
        List<MensajeAlmacen> avisos = mensajeRepository.findByTipoAndTareaId(MensajeAlmacen.AVISO, tareaId);
        if (!avisos.isEmpty()) mensajeRepository.deleteAll(avisos);
    }

    private void quitarAvisos(int tareaId, String evento) {
        List<MensajeAlmacen> avisos = mensajeRepository.findByTipoAndTareaIdAndEvento(MensajeAlmacen.AVISO, tareaId, evento);
        if (!avisos.isEmpty()) mensajeRepository.deleteAll(avisos);
    }

    /**
     * Corre el trabajo cuando el calendario ya guardó (después del commit), en su propia transacción.
     * Si algo del chat falla, solo queda en la terminal: el calendario no se entera.
     */
    private void despuesDeConfirmar(Runnable trabajo) {
        Runnable seguro = () -> {
            try {
                if (nuevaTransaccion != null) nuevaTransaccion.executeWithoutResult(s -> trabajo.run());
                else trabajo.run();
            } catch (Exception e) {
                log.warn("[Chat almacén] No se pudo avisar en el chat: {}", e.toString());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    seguro.run();
                }
            });
        } else {
            seguro.run();
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // NOTIFICACIONES
    // ═══════════════════════════════════════════════════════════════

    private void notificarATodosMenos(String autor, String titulo, String cuerpo, boolean silenciosa) {
        List<String> destinos = new ArrayList<>();
        for (String u : integrantes()) {
            if (autor == null || !u.equalsIgnoreCase(autor)) destinos.add(u);
        }
        webPush.enviar(destinos, titulo, cuerpo, URL_CHAT, "almacen", silenciosa);
    }

    public void notificacionDePrueba(String usuario) {
        webPush.enviar(List.of(normal(usuario)), "🔔 Notificaciones activadas",
                "Así te llegarán los mensajes del chat de almacén.", URL_CHAT, "prueba", false);
    }

    // ═══════════════════════════════════════════════════════════════
    // UTILIDADES Y CLASES PARA PINTAR
    // ═══════════════════════════════════════════════════════════════

    /** "Nueva instalación", "Nuevo arreglo"… */
    static String nuevoTexto(TareaCalendario t) {
        String tipo = t.getTipo() == null ? "" : t.getTipo();
        switch (tipo) {
            case TareaCalendario.INSTALACION: return "Nueva instalación";
            case TareaCalendario.LIMPIEZA:    return "Nueva limpieza";
            case TareaCalendario.ARREGLO:     return "Nuevo arreglo";
            case TareaCalendario.COTIZACION:  return "Nueva cotización";
            default:                          return "Nueva tarea";
        }
    }

    /** "Instalación · sáb 19/12 9:00 am · Juan Pérez · 🔧 Carlos y Luis". */
    static String resumen(TareaCalendario t) {
        StringBuilder sb = new StringBuilder(t.getTipoEtiqueta());
        if (t.getFechaProgramada() != null) {
            sb.append(" · ").append(t.getFechaProgramada().format(FMT_CORTA)).append(" ").append(t.getHoraInicio());
        }
        sb.append(" · ").append(t.getTituloMostrado());
        String inst = t.getNombresInstaladores();
        if (inst != null && !inst.isBlank()) sb.append(" · 🔧 ").append(inst);
        return sb.toString();
    }

    public static String firmaInstaladores(TareaCalendario t) {
        return t.getInstaladores().stream().map(u -> String.valueOf(u.getId())).collect(Collectors.joining(","));
    }

    private static boolean esPasada(LocalDateTime fecha) {
        return fecha != null && fecha.toLocalDate().isBefore(LocalDate.now(ZONA));
    }

    /** "sábado 19 de diciembre". */
    static String fechaLarga(LocalDate f) {
        return f.getDayOfWeek().getDisplayName(TextStyle.FULL, ES) + " " + f.getDayOfMonth() + " de "
                + f.getMonth().getDisplayName(TextStyle.FULL, ES);
    }

    /** "2:30 pm". */
    static String textoHora(LocalTime h) {
        int hora12 = h.getHour() % 12 == 0 ? 12 : h.getHour() % 12;
        return hora12 + ":" + String.format("%02d", h.getMinute()) + (h.getHour() < 12 ? " am" : " pm");
    }

    private static String primerNombre(String nombre) {
        if (nombre == null || nombre.isBlank()) return "";
        return nombre.trim().split("\\s+")[0];
    }

    private static String normal(String u) {
        return u == null ? "" : u.trim().toLowerCase(Locale.ROOT);
    }

    /** Cómo estaba la tarea antes de guardarla. */
    public record Antes(LocalDateTime fecha, String instaladores, String estado) {}

    /**
     * Una tarea lista para pintar en el chat. Usa los mismos nombres que las citas del chat de
     * cotizaciones (hora, cliente, celular, dirección…) para que la misma pantalla sirva para los dos.
     */
    public record TareaVista(int id, String hora, String horaFin, String cliente, String celular, String direccion,
                             String barrio, String asesor, String vendedor, String notas, String urlMapa,
                             String tipo, String fecha, String instaladores, String estado, String productos,
                             String observaciones, String pedido) {
        static TareaVista de(TareaCalendario t, boolean conFecha) {
            PedidoTienda p = t.getPedidoTienda();
            String productos = "";
            if (p != null && p.getDetalles() != null) {
                productos = p.getDetalles().stream()
                        .filter(d -> d.getProducto() != null && !d.getProducto().isBlank())
                        .map(ChatAlmacenServicio::lineaProducto)
                        .collect(Collectors.joining(" · "));
            }
            String tipo = t.getTipoEtiqueta() + (t.isAsignadaPorAdmin() ? "" : " · personal");
            return new TareaVista(t.getId(), t.getHoraInicio(), t.getHoraFin(), nz(t.getTituloMostrado()),
                    nz(t.getTelefono()), nz(t.getDireccion()), "", "",
                    p != null ? nz(p.getVendedor()) : "", nz(t.getNotas()), ChatAlmacenServicio.urlMapa(t.getDireccion()),
                    tipo, conFecha ? t.getFechaLarga() : "", nz(t.getNombresInstaladores()), t.getEstadoEtiqueta(),
                    productos, nz(t.getObservacionesInstalador()), p != null ? "#" + p.getId() : "");
        }
    }

    static String lineaProducto(DetallePedidoTienda d) {
        String s = d.getProducto().trim();
        if (d.getMaterial() != null && !d.getMaterial().isBlank()) s += " " + d.getMaterial().trim();
        return s + " ×" + d.getCantidad();
    }

    static String urlMapa(String direccion) {
        if (direccion == null || direccion.isBlank()) return "";
        return "https://www.google.com/maps/search/?api=1&query="
                + URLEncoder.encode(direccion.trim(), StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String nz(String s) { return s == null ? "" : s.trim(); }

    public record MensajeVista(long id, String tipo, String autor, String autorNombre, boolean mio, String texto,
                               String fecha, String hora, List<TareaVista> citas, TareaVista cita,
                               boolean puedeBorrar, Long adjuntoId, String adjuntoTipo) {}
}