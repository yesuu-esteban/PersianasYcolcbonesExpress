package Colcones_Persinas.proyecto_express.servicio.chat;

import Colcones_Persinas.proyecto_express.controlador.cotizaciones.CotizacionControlador;
import Colcones_Persinas.proyecto_express.modelo.chat.IntegranteChat;
import Colcones_Persinas.proyecto_express.modelo.chat.MensajeChat;
import Colcones_Persinas.proyecto_express.modelo.cotizaciones.CitaCotizacion;
import Colcones_Persinas.proyecto_express.modelo.usuarios.Usuario;
import Colcones_Persinas.proyecto_express.repository.chat.IntegranteChatRepository;
import Colcones_Persinas.proyecto_express.repository.chat.MensajeChatRepository;
import Colcones_Persinas.proyecto_express.repository.cotizaciones.CitaCotizacionRepository;
import Colcones_Persinas.proyecto_express.repository.usuarios.UsuarioRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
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

/**
 * Chat de COTIZACIONES: un grupo como el de WhatsApp, pero dentro del programa.
 *
 *  - A la medianoche (hora Colombia) el programa publica las cotizaciones del día que empieza.
 *    Ese bloque se arma siempre desde el calendario: si borran o cancelan una cita desaparece,
 *    si cambian la hora se reordena y si agregan una de último momento aparece en su lugar.
 *  - Si agregan o mueven una cita en un día que ya se publicó, sale además un aviso en el chat.
 *  - Los integrantes pueden escribir. Cada mensaje nuevo manda notificación al celular.
 *  - Integrantes: los que agreguen los administradores. Siempre están los que usan el calendario
 *    (Fabián).
 *  - Roles: ADMINISTRADOR (agrega y quita gente, borra mensajes de cualquiera, nombra o quita
 *    administradores) y USUARIO (escribe y borra solo lo suyo). Fabián es
 *    administradores siempre; a los demás los nombra un administrador con el botón 👥.
 */
@Service
public class ChatCotizacionesServicio {

    private static final Logger log = LoggerFactory.getLogger(ChatCotizacionesServicio.class);

    public static final ZoneId ZONA = CitaCotizacion.ZONA;
    public static final String URL_CHAT = "/chat-cotizaciones";
    public static final int MAX_TEXTO = 1000;

    /**
     * Si el programa estaba apagado o reiniciando a la medianoche, publica la agenda apenas
     * prenda, pero solo hasta esta hora (después ya no tiene sentido mandar la agenda del día).
     */
    static final LocalTime PUBLICAR_HASTA = LocalTime.of(18, 0);

    private final MensajeChatRepository mensajeRepository;
    private final IntegranteChatRepository integranteRepository;
    private final CitaCotizacionRepository citaRepository;
    private final UsuarioRepository usuarioRepository;
    private final WebPushServicio webPush;

    public ChatCotizacionesServicio(MensajeChatRepository mensajeRepository,
                                    IntegranteChatRepository integranteRepository,
                                    CitaCotizacionRepository citaRepository,
                                    UsuarioRepository usuarioRepository,
                                    WebPushServicio webPush) {
        this.mensajeRepository = mensajeRepository;
        this.integranteRepository = integranteRepository;
        this.citaRepository = citaRepository;
        this.usuarioRepository = usuarioRepository;
        this.webPush = webPush;
    }

    // ═══════════════════════════════════════════════════════════════
    // INTEGRANTES
    // ═══════════════════════════════════════════════════════════════

    /** Fabián: administrador siempre, nadie le quita el rol. */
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

    /**
     * Siempre están en el chat y no se pueden quitar: los que usan el calendario (Fabián)
     * y el ADMINISTRADOR DE LA TIENDA (rol TIENDA_ADMIN).
     */
    public boolean esFijo(String usuario) {
        return usuario != null && (esAdminFijo(usuario)
                || CotizacionControlador.USUARIOS_PERMITIDOS.contains(normal(usuario))
                || esAdminTienda(usuario));
    }

    /** ¿Es el administrador de la tienda (rol TIENDA_ADMIN) y está activo? */
    private boolean esAdminTienda(String usuario) {
        if (usuario == null || usuario.isBlank()) return false;
        return usuarioRepository.findByUsernameIgnoreCase(usuario.trim())
                .map(u -> u.isActivo() && ROL_ADMIN_TIENDA.equals(u.getRol()))
                .orElse(false);
    }

    private static final String ROL_ADMIN_TIENDA = "TIENDA_ADMIN";

    /** Un administrador nombra (true) o quita (false) a otro integrante como administrador. */
    public void cambiarAdministrador(String usuario, boolean admin, String quien) {
        if (!esAdministrador(quien)) throw new IllegalArgumentException("Solo un administrador puede cambiar los roles.");
        if (!esIntegrante(usuario)) throw new IllegalArgumentException("Esa persona no está en el chat.");
        if (esAdminFijo(usuario)) throw new IllegalArgumentException("A Fabián no se le puede quitar el rol de administrador.");
        IntegranteChat i = filaDe(usuario);
        i.setAdministrador(admin);
        integranteRepository.save(i);
    }

    public boolean esIntegrante(String usuario) {
        if (usuario == null || usuario.isBlank()) return false;
        Optional<Usuario> u = usuarioRepository.findByUsernameIgnoreCase(usuario.trim());
        if (u.isPresent() && !u.get().isActivo()) return false;
        if (esAdminGeneralConectado(usuario)) return true;
        return esFijo(usuario) || integranteRepository.findByUsernameIgnoreCase(usuario.trim()).isPresent();
    }
    /** El SUPER USUARIO (rol SUPERUSUARIO) que está conectado ve y maneja todo, aunque no esté en el chat. */
    private static boolean esAdminGeneralConectado(String usuario) {
        org.springframework.security.core.Authentication auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || usuario == null) return false;
        if (!auth.getName().trim().equalsIgnoreCase(usuario.trim())) return false;
        return auth.getAuthorities().stream().anyMatch(a -> "ROLE_SUPERUSUARIO".equals(a.getAuthority()));
    }


    /** Usuarios (en minúscula) que están en el chat ahora mismo. */
    public List<String> integrantes() {
        Set<String> lista = new LinkedHashSet<>();
        Set<String> fijos = new java.util.TreeSet<>(CotizacionControlador.ADMINISTRADORES_CHAT);
        fijos.addAll(CotizacionControlador.USUARIOS_PERMITIDOS);
        for (String a : fijos) {
            if (usuarioRepository.findByUsernameIgnoreCase(a).isPresent()) lista.add(a);
        }
        // El administrador de la tienda (TIENDA_ADMIN) siempre está en el chat
        for (Usuario u : usuarioRepository.findAllByOrderByUsernameAsc()) {
            if (u.getUsername() != null && ROL_ADMIN_TIENDA.equals(u.getRol())) lista.add(normal(u.getUsername()));
        }
        for (IntegranteChat i : integranteRepository.findAllByOrderByUsernameAsc()) lista.add(normal(i.getUsername()));
        List<String> activos = new ArrayList<>();
        for (String u : lista) {
            Optional<Usuario> us = usuarioRepository.findByUsernameIgnoreCase(u);
            if (us.isPresent() && us.get().isActivo()) activos.add(u);
        }
        return activos;
    }

    public List<Persona> integrantesParaMostrar() {
        List<Persona> r = new ArrayList<>();
        for (String u : integrantes()) {
            r.add(new Persona(u, nombreDe(u), esAdministrador(u), esFijo(u), esAdminFijo(u), webPush.tieneSuscripcion(u)));
        }
        return r;
    }

    /** Usuarios activos que todavía no están en el chat (para el botón "Agregar"). */
    public List<Persona> usuariosParaAgregar() {
        Set<String> ya = new LinkedHashSet<>(integrantes());
        List<Persona> r = new ArrayList<>();
        for (Usuario u : usuarioRepository.findAllByOrderByUsernameAsc()) {
            if (!u.isActivo() || u.getUsername() == null || ya.contains(normal(u.getUsername()))) continue;
            r.add(new Persona(normal(u.getUsername()), nombreDe(u.getUsername()), false, false, false, false));
        }
        return r;
    }

    public void agregar(String usuario, String quien) {
        Optional<Usuario> u = usuarioRepository.findByUsernameIgnoreCase(usuario == null ? "" : usuario.trim());
        if (u.isEmpty()) throw new IllegalArgumentException("Ese usuario no existe.");
        if (integranteRepository.findByUsernameIgnoreCase(u.get().getUsername()).isPresent()) return;
        IntegranteChat i = new IntegranteChat();
        i.setUsername(normal(u.get().getUsername()));
        i.setAgregadoPor(quien);
        i.setFechaAgregado(LocalDateTime.now(ZONA));
        // Que no le salgan como "sin leer" todos los mensajes viejos
        i.setUltimoLeidoId(mensajeRepository.findTopByOrderByIdDesc().map(MensajeChat::getId).orElse(0L));
        integranteRepository.save(i);
    }

    public void quitar(String usuario) {
        if (esFijo(usuario)) {
            throw new IllegalArgumentException("Fabián y el administrador de la tienda siempre están en el chat.");
        }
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
        long desde = leido != null ? leido : 0L;
        return mensajeRepository.contarNuevosParaUsuario(desde, usuario);
    }

    public void marcarLeido(String usuario, long hastaId) {
        if (!esIntegrante(usuario)) return;
        IntegranteChat i = filaDe(usuario);
        if (i.getUltimoLeidoId() == null || hastaId > i.getUltimoLeidoId()) {
            i.setUltimoLeidoId(hastaId);
            integranteRepository.save(i);
        }
    }

    /** La fila del integrante (a Fabián se la crea la primera vez). */
    private IntegranteChat filaDe(String usuario) {
        return integranteRepository.findByUsernameIgnoreCase(usuario.trim()).orElseGet(() -> {
            IntegranteChat i = new IntegranteChat();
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

    public MensajeChat escribir(String usuario, String texto) {
        if (!esIntegrante(usuario)) throw new IllegalArgumentException("No estás en el chat de cotizaciones.");
        String t = texto == null ? "" : texto.strip();
        if (t.isEmpty()) throw new IllegalArgumentException("Escribe algo para enviar.");
        if (t.length() > MAX_TEXTO) t = t.substring(0, MAX_TEXTO);

        MensajeChat m = new MensajeChat();
        m.setTipo(MensajeChat.TEXTO);
        m.setAutorUsuario(normal(usuario));
        m.setAutorNombre(nombreDe(usuario));
        m.setTexto(t);
        m.setFechaHora(LocalDateTime.now(ZONA));
        mensajeRepository.save(m);
        marcarLeido(usuario, m.getId());

        notificarATodosMenos(usuario, "💬 " + primerNombre(m.getAutorNombre()) + " · Cotizaciones", t, "chat", false);
        return m;
    }

    /**
     * Publica una FOTO o un VIDEO en el chat (lo subido a una cotización o directo en el chat).
     * Un mensaje por archivo: el primero lleva el texto.
     */
    public MensajeChat publicarAdjunto(String usuario, String texto, Long adjuntoId, boolean video, boolean avisar) {
        String t = texto == null ? "" : texto.strip();
        if (t.length() > MAX_TEXTO) t = t.substring(0, MAX_TEXTO);
        MensajeChat m = new MensajeChat();
        m.setTipo(MensajeChat.TEXTO);
        m.setAutorUsuario(normal(usuario));
        m.setAutorNombre(nombreDe(usuario));
        m.setTexto(t);
        m.setAdjuntoId(adjuntoId);
        m.setAdjuntoTipo(video ? "video" : "imagen");
        m.setFechaHora(LocalDateTime.now(ZONA));
        mensajeRepository.save(m);
        if (esIntegrante(usuario)) marcarLeido(usuario, m.getId());
        if (avisar) {
            notificarATodosMenos(usuario, (video ? "🎥 " : "📷 ") + primerNombre(m.getAutorNombre()) + " · Cotizaciones",
                    t.isEmpty() ? (video ? "Envió un video" : "Envió una foto") : t, "chat", false);
        }
        return m;
    }

    /** Borra un mensaje escrito: lo puede borrar quien lo escribió o un administrador. */
    public void borrarMensaje(long id, String usuario) {
        MensajeChat m = mensajeRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Ese mensaje ya no existe."));
        if (!MensajeChat.TEXTO.equals(m.getTipo())) {
            throw new IllegalArgumentException("Los mensajes del programa se quitan solos al borrar la cita.");
        }
        boolean suyo = m.getAutorUsuario() != null && m.getAutorUsuario().equalsIgnoreCase(usuario);
        if (!suyo && !esAdministrador(usuario)) throw new IllegalArgumentException("Solo puedes borrar tus mensajes.");
        mensajeRepository.delete(m);
    }

    /** Los últimos 200 mensajes, listos para pintar (la agenda con las citas tal como están ahora). */
    public List<MensajeVista> listar(String usuario) {
        List<MensajeChat> ultimos = new ArrayList<>(mensajeRepository.findTop200ByOrderByIdDesc());
        Collections.reverse(ultimos);

        Map<LocalDate, List<CitaVista>> agendas = new HashMap<>();
        Set<Integer> idsCitas = new LinkedHashSet<>();
        for (MensajeChat m : ultimos) {
            if (MensajeChat.AGENDA.equals(m.getTipo()) && m.getFechaAgenda() != null) {
                agendas.computeIfAbsent(m.getFechaAgenda(), f -> {
                    List<CitaVista> l = new ArrayList<>();
                    for (CitaCotizacion c : citaRepository.findByFechaOrderByHoraAsc(f)) l.add(CitaVista.de(c));
                    return l;
                });
            } else if (MensajeChat.AVISO.equals(m.getTipo()) && m.getCitaId() != null) {
                idsCitas.add(m.getCitaId());
            }
        }
        Map<Integer, CitaVista> citas = new HashMap<>();
        for (CitaCotizacion c : citaRepository.findAllById(idsCitas)) citas.put(c.getId(), CitaVista.de(c));

        boolean admin = esAdministrador(usuario);
        List<MensajeVista> r = new ArrayList<>();
        for (MensajeChat m : ultimos) {
            boolean mio = m.getAutorUsuario() != null && m.getAutorUsuario().equalsIgnoreCase(usuario);
            String fecha = m.getFechaHora() != null ? m.getFechaHora().toLocalDate().toString() : "";
            String hora = m.getFechaHora() != null ? CitaCotizacion.textoHora(m.getFechaHora().toLocalTime()) : "";
            if (MensajeChat.AGENDA.equals(m.getTipo())) {
                r.add(new MensajeVista(m.getId(), m.getTipo(), "", "Programa", false, m.getTexto(), fecha, hora,
                        agendas.getOrDefault(m.getFechaAgenda(), List.of()), null, false, null, null));
            } else if (MensajeChat.AVISO.equals(m.getTipo())) {
                CitaVista c = citas.get(m.getCitaId());
                if (c == null) continue;   // la cita ya no existe
                r.add(new MensajeVista(m.getId(), m.getTipo(), "", "Programa", false, m.getTexto(), fecha, hora,
                        null, c, false, null, null));
            } else {
                r.add(new MensajeVista(m.getId(), m.getTipo(), m.getAutorUsuario(), m.getAutorNombre(), mio,
                        m.getTexto(), fecha, hora, null, null, mio || admin, m.getAdjuntoId(), m.getAdjuntoTipo()));
            }
        }
        return r;
    }

    // ═══════════════════════════════════════════════════════════════
    // AGENDA DE LA MEDIANOCHE
    // ═══════════════════════════════════════════════════════════════

    /** 12:00 de la noche, hora Colombia: publica las cotizaciones del día que empieza. */
    @Scheduled(cron = "0 0 0 * * *", zone = "America/Bogota")
    public void publicarAMedianoche() {
        publicarAgendaSiFalta(LocalDate.now(ZONA));
    }

    /** Por si el programa estaba reiniciando a la medianoche: revisa al prender y cada 15 minutos. */
    @Scheduled(initialDelay = 90_000, fixedDelay = 15 * 60_000)
    public void revisarAgendaPendiente() {
        if (LocalTime.now(ZONA).isBefore(PUBLICAR_HASTA)) publicarAgendaSiFalta(LocalDate.now(ZONA));
    }

    /** Publica la agenda de ese día si todavía no está (de lunes a sábado). */
    public synchronized boolean publicarAgendaSiFalta(LocalDate dia) {
        try {
            if (dia.getDayOfWeek() == DayOfWeek.SUNDAY) return false;
            if (mensajeRepository.existsByTipoAndFechaAgenda(MensajeChat.AGENDA, dia)) return false;

            MensajeChat m = new MensajeChat();
            m.setTipo(MensajeChat.AGENDA);
            m.setTexto("📅 Cotizaciones del " + fechaLarga(dia));
            m.setFechaAgenda(dia);
            m.setFechaHora(LocalDateTime.now(ZONA));
            mensajeRepository.save(m);

            List<CitaCotizacion> citas = citaRepository.findByFechaOrderByHoraAsc(dia);
            StringBuilder cuerpo = new StringBuilder();
            if (citas.isEmpty()) {
                cuerpo.append("No hay cotizaciones agendadas.");
            } else {
                cuerpo.append(citas.size()).append(citas.size() == 1 ? " cita: " : " citas: ");
                for (int i = 0; i < citas.size(); i++) {
                    if (i > 0) cuerpo.append(" · ");
                    cuerpo.append(citas.get(i).getHoraTexto()).append(" ").append(primerNombre(citas.get(i).getNombreCliente()));
                }
            }
            // Sin sonido: llega a la medianoche y no debe despertar a nadie
            notificarATodosMenos(null, m.getTexto(), cuerpo.toString(), "agenda", true);
            log.info("[Chat] Se publicó la agenda del {} ({} citas).", dia, citas.size());
            return true;
        } catch (Exception e) {
            log.warn("[Chat] No se pudo publicar la agenda del {}: {}", dia, e.toString());
            return false;
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // CAMBIOS EN EL CALENDARIO (los llama CotizacionControlador)
    // ═══════════════════════════════════════════════════════════════

    /**
     * Después de guardar una cita. Si su día ya se publicó en el chat y es una cita nueva,
     * cambió de día o de hora, sale un aviso (y la agenda de ese día se reordena sola).
     */
    public void citaGuardada(CitaCotizacion c, boolean nueva, LocalDate fechaAntes, LocalTime horaAntes) {
        try {
            boolean cambioDia = !nueva && fechaAntes != null && !fechaAntes.equals(c.getFecha());
            boolean cambioHora = !nueva && horaAntes != null && !horaAntes.equals(c.getHora());
            if (!nueva && !cambioDia && !cambioHora) return;   // otros cambios: el bloque ya se ve actualizado

            borrarAvisosDe(c.getId());

            LocalDate hoy = LocalDate.now(ZONA);
            boolean publicada = !c.getFecha().isBefore(hoy)
                    && mensajeRepository.existsByTipoAndFechaAgenda(MensajeChat.AGENDA, c.getFecha());
            if (publicada) {
                String titulo = (nueva || cambioDia ? "🆕 Cita de último momento" : "🕑 Cambió la hora de una cita")
                        + " · " + c.getFechaTexto();
                MensajeChat m = new MensajeChat();
                m.setTipo(MensajeChat.AVISO);
                m.setTexto(titulo);
                m.setCitaId(c.getId());
                m.setFechaHora(LocalDateTime.now(ZONA));
                mensajeRepository.save(m);
                notificarATodosMenos(null, titulo,
                        c.getHoraTexto() + " · " + (c.isVisitaGarantia() ? "🛠️ Garantía · " : "")
                                + c.getNombreCliente() + textoSi(" · ", c.getBarrio()), "chat", false);
            } else if (cambioDia && !fechaAntes.isBefore(hoy)
                    && mensajeRepository.existsByTipoAndFechaAgenda(MensajeChat.AGENDA, fechaAntes)) {
                // Se fue de un día ya publicado a otro que todavía no: solo se avisa al celular
                notificarATodosMenos(null, "📆 Se movió una cita",
                        c.getNombreCliente() + " pasó para el " + c.getFechaTexto() + ", " + c.getHoraTexto(), "chat", false);
            }
        } catch (Exception e) {
            log.warn("[Chat] No se pudo avisar el cambio de la cita {}: {}", c.getId(), e.toString());
        }
    }

    /** Antes de borrar una cita: se quitan sus avisos del chat y se avisa al celular si era de un día publicado. */
    public void citaEliminada(CitaCotizacion c) {
        try {
            borrarAvisosDe(c.getId());
            if (!c.getFecha().isBefore(LocalDate.now(ZONA))
                    && mensajeRepository.existsByTipoAndFechaAgenda(MensajeChat.AGENDA, c.getFecha())) {
                notificarATodosMenos(null, "❌ Se canceló una cita · " + c.getFechaTexto(),
                        c.getHoraTexto() + " · " + c.getNombreCliente(), "chat", false);
            }
        } catch (Exception e) {
            log.warn("[Chat] No se pudo quitar la cita {} del chat: {}", c.getId(), e.toString());
        }
    }

    private void borrarAvisosDe(int citaId) {
        List<MensajeChat> avisos = mensajeRepository.findByTipoAndCitaId(MensajeChat.AVISO, citaId);
        if (!avisos.isEmpty()) mensajeRepository.deleteAll(avisos);
    }

    // ═══════════════════════════════════════════════════════════════
    // NOTIFICACIONES
    // ═══════════════════════════════════════════════════════════════

    private void notificarATodosMenos(String autor, String titulo, String cuerpo, String etiqueta, boolean silenciosa) {
        List<String> destinos = new ArrayList<>();
        for (String u : integrantes()) {
            if (autor == null || !u.equalsIgnoreCase(autor)) destinos.add(u);
        }
        webPush.enviar(destinos, titulo, cuerpo, URL_CHAT, etiqueta, silenciosa);
    }

    public void notificacionDePrueba(String usuario) {
        webPush.enviar(List.of(normal(usuario)), "🔔 Notificaciones activadas",
                "Así te llegarán los mensajes del chat de cotizaciones.", URL_CHAT, "prueba", false);
    }

    // ═══════════════════════════════════════════════════════════════
    // UTILIDADES Y CLASES PARA PINTAR
    // ═══════════════════════════════════════════════════════════════

    /** "viernes 18 de diciembre". */
    static String fechaLarga(LocalDate f) {
        String dia = f.getDayOfWeek().getDisplayName(TextStyle.FULL, CitaCotizacion.ES);
        String mes = f.getMonth().getDisplayName(TextStyle.FULL, CitaCotizacion.ES);
        return dia + " " + f.getDayOfMonth() + " de " + mes;
    }

    private static String primerNombre(String nombre) {
        if (nombre == null || nombre.isBlank()) return "";
        return nombre.trim().split("\\s+")[0];
    }

    private static String textoSi(String antes, String s) {
        return s == null || s.isBlank() ? "" : antes + s.trim();
    }

    private static String normal(String u) {
        return u == null ? "" : u.trim().toLowerCase(Locale.ROOT);
    }

    /** Un integrante para pintar en la pantalla (clase con getters para que Thymeleaf la lea). */
    public static class Persona {
        private final String usuario;
        private final String nombre;
        private final boolean administrador;
        private final boolean fijo;
        private final boolean adminFijo;
        private final boolean conNotificaciones;

        public Persona(String usuario, String nombre, boolean administrador, boolean fijo, boolean adminFijo,
                       boolean conNotificaciones) {
            this.usuario = usuario;
            this.nombre = nombre;
            this.administrador = administrador;
            this.fijo = fijo;
            this.adminFijo = adminFijo;
            this.conNotificaciones = conNotificaciones;
        }

        public String getUsuario() { return usuario; }
        public String getNombre() { return nombre; }
        public boolean isAdministrador() { return administrador; }
        /** Está siempre (usa el calendario o es Fabián): no sale el botón "Quitar". */
        public boolean isFijo() { return fijo; }
        /** Administrador puesto en el código (Fabián): no se le puede quitar el rol. */
        public boolean isAdminFijo() { return adminFijo; }
        public boolean isConNotificaciones() { return conNotificaciones; }
    }

    public record CitaVista(int id, String hora, String horaFin, String cliente, String celular, String direccion,
                            String barrio, String asesor, String vendedor, String notas, String urlMapa) {
        static CitaVista de(CitaCotizacion c) {
            return new CitaVista(c.getId(), c.getHoraTexto(), c.getHoraFinTexto(),
                    (c.isVisitaGarantia() ? "🛠️ GARANTÍA · " : "") + nz(c.getNombreCliente()),
                    nz(c.getCelular()), nz(c.getDireccion()), nz(c.getBarrio()), nz(c.getAsesor()), nz(c.getVendedor()), nz(c.getNotas()),
                    c.isTieneUbicacion() ? nz(c.getUrlMapa()) : "");   // "Ver en el mapa" solo con ubicación exacta
        }

        private static String nz(String s) { return s == null ? "" : s.trim(); }
    }

    public record MensajeVista(long id, String tipo, String autor, String autorNombre, boolean mio, String texto,
                               String fecha, String hora, List<CitaVista> citas, CitaVista cita,
                               boolean puedeBorrar, Long adjuntoId, String adjuntoTipo) {}
}
