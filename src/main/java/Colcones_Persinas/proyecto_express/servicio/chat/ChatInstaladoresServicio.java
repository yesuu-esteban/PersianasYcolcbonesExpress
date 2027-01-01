package Colcones_Persinas.proyecto_express.servicio.chat;

import Colcones_Persinas.proyecto_express.controlador.cotizaciones.CotizacionControlador;
import Colcones_Persinas.proyecto_express.modelo.chat.LecturaInstalador;
import Colcones_Persinas.proyecto_express.modelo.chat.MensajeInstalador;
import Colcones_Persinas.proyecto_express.modelo.instalaciones.TareaCalendario;
import Colcones_Persinas.proyecto_express.modelo.usuarios.Usuario;
import Colcones_Persinas.proyecto_express.repository.chat.LecturaInstaladorRepository;
import Colcones_Persinas.proyecto_express.repository.chat.MensajeInstaladorRepository;
import Colcones_Persinas.proyecto_express.repository.instalaciones.TareaCalendarioRepository;
import Colcones_Persinas.proyecto_express.repository.usuarios.UsuarioRepository;
import Colcones_Persinas.proyecto_express.servicio.chat.ChatAlmacenServicio.TareaVista;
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

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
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
 * Chat de INSTALADORES: solo lo de las instalaciones y tareas del calendario.
 *
 *  QUIÉNES ESTÁN (solos, no hay que agregarlos):
 *   - La OFICINA: el SUPER USUARIO, los administradores (ADMIN, TIENDA_ADMIN) y Fabián. Ven TODO.
 *   - Los INSTALADORES (rol INSTALADOR o marcados "también instalador"). Cada uno ve SOLO lo suyo:
 *       · a las 7 pm, lo que ÉL tiene programado para mañana;
 *       · los avisos de SUS tareas: 🆕 le agendaron algo (o lo creó él en su agenda), 🕑 se reprogramó,
 *         👷 cambiaron los instaladores, ✅ terminada, 🛠️ garantía, ❌ cancelada;
 *       · lo que escribe la oficina para todos o para él;
 *       · lo que escribe él (eso lo ve la oficina, no los otros instaladores).
 *  - Fotos y videos con 📎, igual que en los otros chats.
 *
 * Los avisos se publican DESPUÉS de que el calendario guarda de verdad: si el guardado falla,
 * no sale nada. Y si el chat falla, el calendario guarda igual.
 */
@Service
public class ChatInstaladoresServicio {

    private static final Logger log = LoggerFactory.getLogger(ChatInstaladoresServicio.class);

    public static final ZoneId ZONA = TareaCalendario.ZONA_COLOMBIA;
    public static final String URL_CHAT = "/chat-instaladores";
    public static final int MAX_TEXTO = 1000;

    /** A esta hora llega "Programado para mañana". */
    static final LocalTime HORA_AGENDA = LocalTime.of(19, 0);

    private static final Set<String> ROLES_OFICINA = Set.of("ADMIN", Usuario.SUPERUSUARIO, "TIENDA_ADMIN", Usuario.ASISTENTE_ADMIN);

    private final MensajeInstaladorRepository mensajeRepository;
    private final LecturaInstaladorRepository lecturaRepository;
    private final TareaCalendarioRepository tareaRepository;
    private final UsuarioRepository usuarioRepository;
    private final WebPushServicio webPush;
    private final TransactionTemplate nuevaTransaccion;

    public ChatInstaladoresServicio(MensajeInstaladorRepository mensajeRepository,
                                    LecturaInstaladorRepository lecturaRepository,
                                    TareaCalendarioRepository tareaRepository,
                                    UsuarioRepository usuarioRepository,
                                    WebPushServicio webPush,
                                    PlatformTransactionManager transactionManager) {
        this.mensajeRepository = mensajeRepository;
        this.lecturaRepository = lecturaRepository;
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
    // QUIÉNES ESTÁN
    // ═══════════════════════════════════════════════════════════════

    private Optional<Usuario> usuario(String u) {
        if (u == null || u.isBlank()) return Optional.empty();
        return usuarioRepository.findByUsernameIgnoreCase(u.trim());
    }

    /** El rol guardado, en mayúscula y sin "ROLE_" (por si quedó escrito distinto). */
    private static String rolDe(Usuario u) {
        String r = u.getRol() == null ? "" : u.getRol().trim().toUpperCase(Locale.ROOT);
        return r.startsWith("ROLE_") ? r.substring(5) : r;
    }

    private static boolean esOficina(Usuario u) {
        return u != null && u.isActivo() && (ROLES_OFICINA.contains(rolDe(u))
                || CotizacionControlador.ADMINISTRADORES_CHAT.contains(normal(u.getUsername())));
    }

    /**
     * El SUPER USUARIO (o un ADMIN) que está conectado: ve TODO, siempre, aunque su usuario esté marcado
     * también como instalador o su rol haya quedado escrito distinto.
     */
    private static boolean esSuperConectado(String u) {
        org.springframework.security.core.Authentication auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || u == null) return false;
        if (!auth.getName().trim().equalsIgnoreCase(u.trim())) return false;
        return auth.getAuthorities().stream().anyMatch(a ->
                "ROLE_SUPERUSUARIO".equals(a.getAuthority()) || "ROLE_ADMIN".equals(a.getAuthority()));
    }

    /** La oficina (incluye al super usuario): ve todo el chat, escribe a todos o a algunos instaladores y borra cualquier mensaje. */
    public boolean esOficina(String u) {
        if (esSuperConectado(u)) return true;
        return usuario(u).map(ChatInstaladoresServicio::esOficina).orElse(false);
    }

    /** Instalador que NO es de la oficina: solo ve lo suyo. */
    public boolean esSoloInstalador(String u) {
        if (esSuperConectado(u)) return false;
        return usuario(u).map(x -> x.isActivo() && x.isPuedeInstalar() && !esOficina(x)).orElse(false);
    }

    public boolean esIntegrante(String u) {
        if (esSuperConectado(u)) return true;
        return usuario(u).map(x -> x.isActivo() && (esOficina(x) || x.isPuedeInstalar())).orElse(false);
    }

    /** Todos los que están en el chat (oficina e instaladores activos), en minúscula. */
    public List<String> integrantes() {
        List<String> r = new ArrayList<>();
        for (Usuario u : usuarioRepository.findAllByOrderByUsernameAsc()) {
            if (u.getUsername() == null || !u.isActivo()) continue;
            if (esOficina(u) || u.isPuedeInstalar()) r.add(normal(u.getUsername()));
        }
        return r;
    }

    private List<String> oficina() {
        List<String> r = new ArrayList<>();
        for (Usuario u : usuarioRepository.findAllByOrderByUsernameAsc()) {
            if (u.getUsername() != null && esOficina(u)) r.add(normal(u.getUsername()));
        }
        return r;
    }

    /** Para el "Para:" de la oficina: los instaladores activos. */
    public List<Persona> instaladoresParaEscoger() {
        List<Persona> r = new ArrayList<>();
        for (Usuario u : usuarioRepository.findAllByOrderByUsernameAsc()) {
            if (u.getUsername() == null || !u.isActivo() || !u.isPuedeInstalar()) continue;
            r.add(new Persona(normal(u.getUsername()), nombreDe(u.getUsername()), false, false, false, false));
        }
        return r;
    }

    public List<Persona> integrantesParaMostrar() {
        List<Persona> r = new ArrayList<>();
        for (Usuario u : usuarioRepository.findAllByOrderByUsernameAsc()) {
            if (u.getUsername() == null || !u.isActivo()) continue;
            boolean of = esOficina(u);
            if (!of && !u.isPuedeInstalar()) continue;
            String un = normal(u.getUsername());
            r.add(new Persona(un, nombreDe(un), of, true, of, webPush.tieneSuscripcion(un)));
        }
        return r;
    }

    public String nombreDe(String u) {
        if (u == null || u.isBlank()) return "";
        return usuario(u).map(x -> x.getNombreCompleto() != null && !x.getNombreCompleto().isBlank()
                ? x.getNombreCompleto().trim() : x.getUsername()).orElse(u);
    }

    // ═══════════════════════════════════════════════════════════════
    // QUIÉN VE QUÉ
    // ═══════════════════════════════════════════════════════════════

    /** Usuarios (minúscula) de los instaladores de una tarea. */
    private static Set<String> instaladoresDe(TareaCalendario t) {
        Set<String> r = new LinkedHashSet<>();
        if (t == null || t.getInstaladores() == null) return r;
        for (Usuario u : t.getInstaladores()) if (u.getUsername() != null) r.add(normal(u.getUsername()));
        return r;
    }

    /** De "3,7" (ids de usuario, como guarda ChatAlmacenServicio.Antes) a sus usuarios en minúscula. */
    private Set<String> usuariosPorIds(String ids) {
        Set<String> r = new LinkedHashSet<>();
        if (ids == null || ids.isBlank()) return r;
        for (String id : ids.split(",")) {
            try {
                usuarioRepository.findById(Integer.parseInt(id.trim()))
                        .ifPresent(u -> { if (u.getUsername() != null) r.add(normal(u.getUsername())); });
            } catch (Exception ignorado) { /* id raro: se salta */ }
        }
        return r;
    }

    private static Set<String> listaPara(String para) {
        Set<String> r = new LinkedHashSet<>();
        if (para == null || para.isBlank()) return r;
        for (String p : para.split(",")) if (!p.isBlank()) r.add(normal(p));
        return r;
    }

    /** ¿Este mensaje de TEXTO lo puede ver este usuario? */
    private boolean veTexto(MensajeInstalador m, String yo, boolean soyOficina, Map<String, Boolean> cacheOficina) {
        if (soyOficina) return true;
        String autor = normal(m.getAutorUsuario());
        if (autor.equals(yo)) return true;
        boolean autorOficina = cacheOficina.computeIfAbsent(autor, this::esOficina);
        if (!autorOficina) return false;                       // lo de otro instalador: no
        Set<String> para = listaPara(m.getPara());
        return para.isEmpty() || para.contains(yo);
    }

    // ═══════════════════════════════════════════════════════════════
    // LEÍDOS
    // ═══════════════════════════════════════════════════════════════

    private LecturaInstalador lecturaDe(String u) {
        return lecturaRepository.findByUsernameIgnoreCase(normal(u)).orElseGet(() -> {
            LecturaInstalador l = new LecturaInstalador();
            l.setUsername(normal(u));
            // Al entrar por primera vez no se cuentan como nuevos los mensajes viejos
            l.setUltimoLeidoId(mensajeRepository.findTopByOrderByIdDesc().map(MensajeInstalador::getId).orElse(0L));
            return lecturaRepository.save(l);
        });
    }

    @Transactional
    public long noLeidos(String u) {
        if (!esIntegrante(u)) return 0;
        String yo = normal(u);
        long desde = Optional.ofNullable(lecturaDe(yo).getUltimoLeidoId()).orElse(0L);
        boolean oficina = esOficina(yo);
        Map<String, Boolean> cache = new HashMap<>();
        Map<Integer, Set<String>> porTarea = new HashMap<>();
        long n = 0;
        for (MensajeInstalador m : mensajeRepository.findByIdGreaterThanOrderByIdAsc(desde)) {
            if (yo.equals(normal(m.getAutorUsuario()))) continue;
            if (ve(m, yo, oficina, cache, porTarea)) n++;
        }
        return n;
    }

    private boolean ve(MensajeInstalador m, String yo, boolean oficina, Map<String, Boolean> cache,
                       Map<Integer, Set<String>> porTarea) {
        if (MensajeInstalador.TEXTO.equals(m.getTipo())) return veTexto(m, yo, oficina, cache);
        if (oficina) return true;
        if (MensajeInstalador.AGENDA.equals(m.getTipo())) {
            if (m.getFechaAgenda() == null) return false;
            return tareasDelDia(m.getFechaAgenda()).stream().anyMatch(t -> instaladoresDe(t).contains(yo));
        }
        if (m.getTareaId() == null) return false;
        return porTarea.computeIfAbsent(m.getTareaId(),
                id -> tareaRepository.findById(id).map(ChatInstaladoresServicio::instaladoresDe).orElse(Set.of()))
                .contains(yo);
    }

    public void marcarLeido(String u, long hastaId) {
        if (!esIntegrante(u)) return;
        LecturaInstalador l = lecturaDe(u);
        if (l.getUltimoLeidoId() == null || hastaId > l.getUltimoLeidoId()) {
            l.setUltimoLeidoId(hastaId);
            lecturaRepository.save(l);
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // MENSAJES
    // ═══════════════════════════════════════════════════════════════

    /** Deja en "para" solo instaladores de verdad (los de la oficina no necesitan: ven todo). */
    private String limpiarPara(String para) {
        List<String> ok = new ArrayList<>();
        for (String p : listaPara(para)) {
            Optional<Usuario> u = usuario(p);
            if (u.isPresent() && u.get().isActivo() && u.get().isPuedeInstalar()) ok.add(normal(u.get().getUsername()));
        }
        return ok.isEmpty() ? null : String.join(",", ok);
    }

    public MensajeInstalador escribir(String u, String texto, String para) {
        if (!esIntegrante(u)) throw new IllegalArgumentException("No estás en el chat de instaladores.");
        String t = texto == null ? "" : texto.strip();
        if (t.isEmpty()) throw new IllegalArgumentException("Escribe algo para enviar.");
        if (t.length() > MAX_TEXTO) t = t.substring(0, MAX_TEXTO);

        MensajeInstalador m = new MensajeInstalador();
        m.setTipo(MensajeInstalador.TEXTO);
        m.setAutorUsuario(normal(u));
        m.setAutorNombre(nombreDe(u));
        m.setTexto(t);
        m.setPara(esOficina(u) ? limpiarPara(para) : null);
        m.setFechaHora(LocalDateTime.now(ZONA));
        mensajeRepository.save(m);
        marcarLeido(u, m.getId());

        notificar(quienesVen(m), u, "💬 " + primerNombre(m.getAutorNombre()) + " · Instaladores", t);
        return m;
    }

    /** Una FOTO o un VIDEO (un mensaje por archivo: el primero lleva el texto). */
    public MensajeInstalador publicarAdjunto(String u, String texto, Long adjuntoId, boolean video, boolean avisar,
                                             String para) {
        String t = texto == null ? "" : texto.strip();
        if (t.length() > MAX_TEXTO) t = t.substring(0, MAX_TEXTO);
        MensajeInstalador m = new MensajeInstalador();
        m.setTipo(MensajeInstalador.TEXTO);
        m.setAutorUsuario(normal(u));
        m.setAutorNombre(nombreDe(u));
        m.setTexto(t);
        m.setPara(esOficina(u) ? limpiarPara(para) : null);
        m.setAdjuntoId(adjuntoId);
        m.setAdjuntoTipo(video ? "video" : "imagen");
        m.setFechaHora(LocalDateTime.now(ZONA));
        mensajeRepository.save(m);
        if (esIntegrante(u)) marcarLeido(u, m.getId());
        if (avisar) {
            notificar(quienesVen(m), u, (video ? "🎥 " : "📷 ") + primerNombre(m.getAutorNombre()) + " · Instaladores",
                    t.isEmpty() ? (video ? "Envió un video" : "Envió una foto") : t);
        }
        return m;
    }

    /** Quiénes ven un mensaje de TEXTO (para las notificaciones). */
    private List<String> quienesVen(MensajeInstalador m) {
        Set<String> r = new LinkedHashSet<>(oficina());
        String autor = normal(m.getAutorUsuario());
        r.add(autor);
        if (esOficina(autor)) {
            Set<String> para = listaPara(m.getPara());
            if (para.isEmpty()) r.addAll(integrantes()); else r.addAll(para);
        }
        return new ArrayList<>(r);
    }

    public void borrarMensaje(long id, String u) {
        MensajeInstalador m = mensajeRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Ese mensaje ya no existe."));
        if (!MensajeInstalador.TEXTO.equals(m.getTipo())) {
            throw new IllegalArgumentException("Los mensajes del programa se quitan solos al borrar o cancelar la tarea.");
        }
        boolean suyo = normal(m.getAutorUsuario()).equals(normal(u));
        if (!suyo && !esOficina(u)) throw new IllegalArgumentException("Solo puedes borrar tus mensajes.");
        mensajeRepository.delete(m);
    }

    /** Los mensajes que este usuario puede ver, listos para pintar (tareas tal como están ahora en el calendario). */
    @Transactional(readOnly = true)
    public List<MensajeVista> listar(String u) {
        String yo = normal(u);
        boolean oficina = esOficina(yo);
        List<MensajeInstalador> ultimos = new ArrayList<>(mensajeRepository.findTop300ByOrderByIdDesc());
        Collections.reverse(ultimos);

        Map<LocalDate, List<TareaVista>> agendas = new HashMap<>();
        Set<Integer> idsTareas = new LinkedHashSet<>();
        for (MensajeInstalador m : ultimos) {
            if (MensajeInstalador.AGENDA.equals(m.getTipo()) && m.getFechaAgenda() != null) {
                agendas.computeIfAbsent(m.getFechaAgenda(), f -> {
                    List<TareaVista> l = new ArrayList<>();
                    for (TareaCalendario t : tareasDelDia(f)) {
                        if (oficina || instaladoresDe(t).contains(yo)) l.add(TareaVista.de(t, false));
                    }
                    return l;
                });
            } else if (MensajeInstalador.AVISO.equals(m.getTipo()) && m.getTareaId() != null) {
                idsTareas.add(m.getTareaId());
            }
        }
        Map<Integer, TareaVista> tareas = new HashMap<>();
        Map<Integer, Set<String>> instaladoresPorTarea = new HashMap<>();
        for (TareaCalendario t : tareaRepository.findAllById(idsTareas)) {
            if (TareaCalendario.CANCELADA.equals(t.getEstado())) continue;
            tareas.put(t.getId(), TareaVista.de(t, true));
            instaladoresPorTarea.put(t.getId(), instaladoresDe(t));
        }

        Map<String, Boolean> cacheOficina = new HashMap<>();
        List<MensajeVista> r = new ArrayList<>();
        for (MensajeInstalador m : ultimos) {
            String fecha = m.getFechaHora() != null ? m.getFechaHora().toLocalDate().toString() : "";
            String hora = m.getFechaHora() != null ? ChatAlmacenServicio.textoHora(m.getFechaHora().toLocalTime()) : "";
            if (MensajeInstalador.AGENDA.equals(m.getTipo())) {
                List<TareaVista> lista = agendas.getOrDefault(m.getFechaAgenda(), List.of());
                if (!oficina && lista.isEmpty()) continue;   // ese día no tenía nada: no se le muestra
                r.add(new MensajeVista(m.getId(), m.getTipo(), "", "Programa", false, m.getTexto(), fecha, hora,
                        lista, null, false, null, null, ""));
            } else if (MensajeInstalador.AVISO.equals(m.getTipo())) {
                TareaVista t = tareas.get(m.getTareaId());
                if (t == null) continue;   // la tarea ya no existe o se canceló
                if (!oficina && !instaladoresPorTarea.getOrDefault(m.getTareaId(), Set.of()).contains(yo)) continue;
                r.add(new MensajeVista(m.getId(), m.getTipo(), "", "Programa", false, m.getTexto(), fecha, hora,
                        null, t, false, null, null, ""));
            } else {
                if (!veTexto(m, yo, oficina, cacheOficina)) continue;
                boolean mio = normal(m.getAutorUsuario()).equals(yo);
                r.add(new MensajeVista(m.getId(), m.getTipo(), m.getAutorUsuario(), m.getAutorNombre(), mio,
                        m.getTexto(), fecha, hora, null, null, mio || oficina, m.getAdjuntoId(), m.getAdjuntoTipo(),
                        textoPara(m, yo, oficina, cacheOficina)));
            }
        }
        return r;
    }

    /** "🔒 Para Juan y Luis" / "🔒 Solo para ti" / "🔒 Lo ve la oficina". */
    private String textoPara(MensajeInstalador m, String yo, boolean oficina, Map<String, Boolean> cache) {
        String autor = normal(m.getAutorUsuario());
        boolean autorOficina = cache.computeIfAbsent(autor, this::esOficina);
        if (!autorOficina) return oficina ? "" : "🔒 Lo ven la oficina y el super usuario";
        Set<String> para = listaPara(m.getPara());
        if (para.isEmpty()) return "";
        if (!oficina) return para.size() == 1 ? "🔒 Solo para ti" : "🔒 Para ti y otros";
        return "🔒 Para " + para.stream().map(p -> primerNombre(nombreDe(p))).collect(Collectors.joining(", "));
    }

    // ═══════════════════════════════════════════════════════════════
    // 7 PM: LO PROGRAMADO PARA MAÑANA
    // ═══════════════════════════════════════════════════════════════

    @Scheduled(cron = "0 0 19 * * *", zone = "America/Bogota")
    public void publicarALas7() {
        publicarAgendaSiFalta(LocalDate.now(ZONA).plusDays(1));
    }

    /** Por si el programa estaba reiniciando a las 7: revisa al prender y cada 15 minutos (de 7 pm a medianoche). */
    @Scheduled(initialDelay = 110_000, fixedDelay = 15 * 60_000)
    public void revisarAgendaPendiente() {
        if (!LocalTime.now(ZONA).isBefore(HORA_AGENDA)) publicarAgendaSiFalta(LocalDate.now(ZONA).plusDays(1));
    }

    /**
     * Publica "Programado para el …" de ese día si todavía no está. A cada instalador le llega al celular
     * SOLO lo suyo; a la oficina, el resumen de todo. Domingo sin nada: no se manda.
     */
    public synchronized boolean publicarAgendaSiFalta(LocalDate dia) {
        try {
            if (mensajeRepository.existsByTipoAndFechaAgenda(MensajeInstalador.AGENDA, dia)) return false;
            List<TareaCalendario> tareas = tareasDelDia(dia);
            if (dia.getDayOfWeek() == DayOfWeek.SUNDAY && tareas.isEmpty()) return false;

            MensajeInstalador m = new MensajeInstalador();
            m.setTipo(MensajeInstalador.AGENDA);
            m.setTexto("📅 Programado para el " + ChatAlmacenServicio.fechaLarga(dia));
            m.setFechaAgenda(dia);
            m.setFechaHora(LocalDateTime.now(ZONA));
            mensajeRepository.save(m);

            boolean esManana = dia.equals(LocalDate.now(ZONA).plusDays(1));
            String titulo = esManana ? "📅 Programado para mañana" : m.getTexto();
            // Oficina: todo
            webPush.enviar(oficina(), titulo, resumenLista(tareas), URL_CHAT, "instaladores", false);
            // Cada instalador: lo suyo
            Map<String, List<TareaCalendario>> porInstalador = new HashMap<>();
            for (TareaCalendario t : tareas) {
                for (String i : instaladoresDe(t)) porInstalador.computeIfAbsent(i, k -> new ArrayList<>()).add(t);
            }
            Set<String> oficina = new LinkedHashSet<>(oficina());
            for (Map.Entry<String, List<TareaCalendario>> e : porInstalador.entrySet()) {
                if (oficina.contains(e.getKey())) continue;
                webPush.enviar(List.of(e.getKey()), esManana ? "📅 Lo tuyo para mañana" : m.getTexto(),
                        resumenLista(e.getValue()), URL_CHAT, "instaladores", false);
            }
            log.info("[Chat instaladores] Se publicó lo programado para el {} ({} tareas).", dia, tareas.size());
            return true;
        } catch (Exception e) {
            log.warn("[Chat instaladores] No se pudo publicar lo programado para el {}: {}", dia, e.toString());
            return false;
        }
    }

    private static String resumenLista(List<TareaCalendario> tareas) {
        if (tareas.isEmpty()) return "No hay nada programado.";
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(tareas.size()).append(tareas.size() == 1 ? " trabajo: " : " trabajos: ");
        for (int i = 0; i < tareas.size(); i++) {
            if (i > 0) cuerpo.append(" · ");
            cuerpo.append(tareas.get(i).getHoraInicio()).append(" ").append(primerNombre(tareas.get(i).getTituloMostrado()));
        }
        return cuerpo.toString();
    }

    private List<TareaCalendario> tareasDelDia(LocalDate dia) {
        return tareaRepository.findByFechaProgramadaBetweenOrderByFechaProgramadaAsc(dia.atStartOfDay(), dia.atTime(23, 59, 59))
                .stream()
                .filter(t -> !TareaCalendario.CANCELADA.equals(t.getEstado())
                        && !TareaCalendario.GARANTIA.equals(t.getEstado()))
                .collect(Collectors.toList());
    }

    // ═══════════════════════════════════════════════════════════════
    // CAMBIOS EN EL CALENDARIO (llegan desde ChatAlmacenServicio, que los llama CalendarioServicio)
    // ═══════════════════════════════════════════════════════════════

    /**
     * Después de guardar una tarea (jefe o instalador en su agenda), de hoy en adelante:
     *  🆕 nueva (o reactivada) · 🕑 cambió la fecha/hora · 👷 cambiaron los instaladores ·
     *  ✅ terminada · 🛠️ pasó a garantía · ❌ cancelada (se quitan sus avisos).
     * La ven la oficina y los instaladores de esa tarea.
     */
    public void tareaGuardada(TareaCalendario t, ChatAlmacenServicio.Antes antes) {
        if (t == null) return;
        final int id = t.getId();
        final boolean nueva = antes == null;
        final String estadoAntes = nueva ? null : antes.estado();
        final String estadoNuevo = t.getEstado();
        final boolean cambioFecha = !nueva && antes.fecha() != null && !antes.fecha().equals(t.getFechaProgramada());
        final boolean cambioInstaladores = !nueva && !ChatAlmacenServicio.firmaInstaladores(t).equals(antes.instaladores());
        final String resumen = ChatAlmacenServicio.resumen(t);
        final LocalDateTime fecha = t.getFechaProgramada();
        final String motivo = t.getMotivoEstado() != null ? t.getMotivoEstado().trim() : "";
        final Set<String> suyos = instaladoresDe(t);
        if (!nueva) suyos.addAll(usuariosPorIds(antes.instaladores()));   // también los que estaban antes
        final boolean personal = !t.isAsignadaPorAdmin();

        despuesDeConfirmar(() -> {
            boolean cancelada = TareaCalendario.CANCELADA.equals(estadoNuevo);
            boolean eraCancelada = TareaCalendario.CANCELADA.equals(estadoAntes);
            if (cancelada) {
                if (!eraCancelada) {
                    quitarAvisos(id);
                    if (!esPasada(fecha)) notificar(destinos(suyos), null, "❌ Se canceló: " + resumen.split(" · ")[0], resumen);
                }
                return;
            }
            TareaCalendario actual = tareaRepository.findById(id).orElse(null);
            if (actual == null) return;
            Set<String> ahora = instaladoresDe(actual);

            boolean completada = TareaCalendario.COMPLETADA.equals(estadoNuevo);
            boolean eraCompletada = TareaCalendario.COMPLETADA.equals(estadoAntes);
            if (eraCompletada && !completada) quitarAvisos(id, MensajeInstalador.EVENTO_TERMINADA);

            boolean deHoyEnAdelante = !esPasada(fecha);
            if ((nueva || eraCancelada) && deHoyEnAdelante) {
                String titulo = "🆕 " + (personal ? "La agregó a su agenda · " : "")
                        + ChatAlmacenServicio.nuevoTexto(actual) + " · " + fechaCorta(actual);
                publicarAviso(actual, MensajeInstalador.EVENTO_PROGRAMADA, titulo, ahora);
            } else if ((cambioFecha || cambioInstaladores) && deHoyEnAdelante) {
                String titulo = cambioFecha ? "🕑 Se reprogramó: " + actual.getTipoEtiqueta() + " · " + fechaCorta(actual)
                                            : "👷 Cambiaron los instaladores: " + actual.getTipoEtiqueta();
                Set<String> avisar = new LinkedHashSet<>(ahora);
                avisar.addAll(suyos);
                publicarAviso(actual, MensajeInstalador.EVENTO_PROGRAMADA, titulo, avisar);
            }
            if (completada && !eraCompletada) avisarTerminada(actual);

            boolean garantia = TareaCalendario.GARANTIA.equals(estadoNuevo);
            if (garantia && !TareaCalendario.GARANTIA.equals(estadoAntes)) {
                notificar(destinos(ahora), null, "🛠️ Pasó a garantía: " + actual.getTituloMostrado(),
                        motivo.isEmpty() ? resumen : "Razón: " + motivo);
            }
        });
    }

    /** Antes de borrar una tarea: se quitan sus avisos y se avisa (si era de hoy en adelante). */
    public void tareaEliminada(TareaCalendario t) {
        if (t == null) return;
        final int id = t.getId();
        final String resumen = ChatAlmacenServicio.resumen(t);
        final LocalDateTime fecha = t.getFechaProgramada();
        final boolean yaCancelada = TareaCalendario.CANCELADA.equals(t.getEstado());
        final Set<String> suyos = instaladoresDe(t);
        despuesDeConfirmar(() -> {
            quitarAvisos(id);
            if (!esPasada(fecha) && !yaCancelada) {
                notificar(destinos(suyos), null, "❌ Se canceló: " + resumen.split(" · ")[0], resumen);
            }
        });
    }

    /** El instalador la marcó como terminada, o el almacén pasó el pedido a "Instalado"/"Terminado". */
    public void tareaTerminada(int id) {
        despuesDeConfirmar(() -> tareaRepository.findById(id).ifPresent(this::avisarTerminada));
    }

    /** El almacén devolvió el pedido a un estado anterior: se quita el ✅. */
    public void tareaDesterminada(int id) {
        despuesDeConfirmar(() -> quitarAvisos(id, MensajeInstalador.EVENTO_TERMINADA));
    }

    private void avisarTerminada(TareaCalendario t) {
        if (!mensajeRepository.findByTipoAndTareaIdAndEvento(MensajeInstalador.AVISO, t.getId(),
                MensajeInstalador.EVENTO_TERMINADA).isEmpty()) return;   // ya estaba
        String quien = t.getCompletadaPor() != null && !t.getCompletadaPor().isBlank()
                ? " · por " + primerNombre(nombreDe(t.getCompletadaPor())) : "";
        String titulo = "✅ " + (t.isInstalacion() ? "Instalación terminada" : t.getTipoEtiqueta() + " completada");
        guardarAviso(t, MensajeInstalador.EVENTO_TERMINADA, titulo);
        notificar(destinos(instaladoresDe(t)), t.getCompletadaPor(), titulo, t.getTituloMostrado() + quien);
    }

    /** Pone el aviso (quitando el anterior del mismo tipo de esa tarea) y avisa al celular. */
    private void publicarAviso(TareaCalendario t, String evento, String titulo, Collection<String> instaladores) {
        guardarAviso(t, evento, titulo);
        notificar(destinos(instaladores), null, titulo, ChatAlmacenServicio.resumen(t));
    }

    private void guardarAviso(TareaCalendario t, String evento, String titulo) {
        quitarAvisos(t.getId(), evento);
        MensajeInstalador m = new MensajeInstalador();
        m.setTipo(MensajeInstalador.AVISO);
        m.setTexto(titulo);
        m.setTareaId(t.getId());
        m.setEvento(evento);
        m.setFechaHora(LocalDateTime.now(ZONA));
        mensajeRepository.save(m);
    }

    private void quitarAvisos(int tareaId) {
        List<MensajeInstalador> avisos = mensajeRepository.findByTipoAndTareaId(MensajeInstalador.AVISO, tareaId);
        if (!avisos.isEmpty()) mensajeRepository.deleteAll(avisos);
    }

    private void quitarAvisos(int tareaId, String evento) {
        List<MensajeInstalador> avisos = mensajeRepository.findByTipoAndTareaIdAndEvento(MensajeInstalador.AVISO, tareaId, evento);
        if (!avisos.isEmpty()) mensajeRepository.deleteAll(avisos);
    }

    /** La oficina más esos instaladores. */
    private List<String> destinos(Collection<String> instaladores) {
        Set<String> r = new LinkedHashSet<>(oficina());
        if (instaladores != null) r.addAll(instaladores);
        return new ArrayList<>(r);
    }

    /** Corre el trabajo cuando el calendario ya guardó (después del commit), en su propia transacción. */
    private void despuesDeConfirmar(Runnable trabajo) {
        Runnable seguro = () -> {
            try {
                if (nuevaTransaccion != null) nuevaTransaccion.executeWithoutResult(s -> trabajo.run());
                else trabajo.run();
            } catch (Exception e) {
                log.warn("[Chat instaladores] No se pudo avisar en el chat: {}", e.toString());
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

    private void notificar(Collection<String> destinos, String autor, String titulo, String cuerpo) {
        try {
            List<String> r = new ArrayList<>();
            for (String d : destinos) if (autor == null || !normal(d).equals(normal(autor))) r.add(normal(d));
            if (!r.isEmpty()) webPush.enviar(r, titulo, cuerpo, URL_CHAT, "instaladores", false);
        } catch (Exception e) {
            log.warn("[Chat instaladores] No se pudo mandar la notificación: {}", e.toString());
        }
    }

    public void notificacionDePrueba(String u) {
        webPush.enviar(List.of(normal(u)), "🔔 Notificaciones activadas",
                "Así te llegarán los mensajes del chat de instaladores.", URL_CHAT, "prueba", false);
    }

    // ═══════════════════════════════════════════════════════════════
    // UTILIDADES
    // ═══════════════════════════════════════════════════════════════

    private static String fechaCorta(TareaCalendario t) {
        if (t.getFechaProgramada() == null) return "";
        return ChatAlmacenServicio.fechaLarga(t.getFechaProgramada().toLocalDate()) + " " + t.getHoraInicio();
    }

    private static boolean esPasada(LocalDateTime fecha) {
        return fecha != null && fecha.toLocalDate().isBefore(LocalDate.now(ZONA));
    }

    private static String primerNombre(String nombre) {
        if (nombre == null || nombre.isBlank()) return "";
        return nombre.trim().split("\\s+")[0];
    }

    private static String normal(String u) {
        return u == null ? "" : u.trim().toLowerCase(Locale.ROOT);
    }

    /** Igual al del chat de almacén, más "para" (a quién va un mensaje de la oficina). */
    public record MensajeVista(long id, String tipo, String autor, String autorNombre, boolean mio, String texto,
                               String fecha, String hora, List<TareaVista> citas, TareaVista cita,
                               boolean puedeBorrar, Long adjuntoId, String adjuntoTipo, String para) {}
}