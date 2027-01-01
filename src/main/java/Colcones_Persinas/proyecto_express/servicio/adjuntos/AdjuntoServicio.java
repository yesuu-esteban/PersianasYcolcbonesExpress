package Colcones_Persinas.proyecto_express.servicio.adjuntos;

import Colcones_Persinas.proyecto_express.modelo.adjuntos.Adjunto;
import Colcones_Persinas.proyecto_express.modelo.almacen.PedidoTienda;
import Colcones_Persinas.proyecto_express.modelo.cotizaciones.CitaCotizacion;
import Colcones_Persinas.proyecto_express.modelo.instalaciones.TareaCalendario;
import Colcones_Persinas.proyecto_express.repository.adjuntos.AdjuntoRepository;
import Colcones_Persinas.proyecto_express.repository.almacen.PedidoTiendaRepository;
import Colcones_Persinas.proyecto_express.repository.cotizaciones.CitaCotizacionRepository;
import Colcones_Persinas.proyecto_express.repository.instalaciones.TareaCalendarioRepository;
import Colcones_Persinas.proyecto_express.servicio.chat.ChatAlmacenServicio;
import Colcones_Persinas.proyecto_express.servicio.chat.ChatInstaladoresServicio;
import Colcones_Persinas.proyecto_express.servicio.chat.ChatCotizacionesServicio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fotos y videos (garantías, cotizaciones y chats).
 *  - Solo se aceptan imágenes y videos. Foto hasta 15 MB (el celular la achica antes de subirla),
 *    video hasta 60 MB, máximo 10 archivos de una vez.
 *  - Lo que se sube a un PEDIDO del almacén sale también en el chat del almacén;
 *    lo de una COTIZACIÓN, en el chat de cotizaciones.
 */
@Service
public class AdjuntoServicio {

    private static final Logger log = LoggerFactory.getLogger(AdjuntoServicio.class);
    public static final long MAX_FOTO = 15L * 1024 * 1024;
    public static final long MAX_VIDEO = 60L * 1024 * 1024;
    public static final int MAX_ARCHIVOS = 10;

    private final AdjuntoRepository adjuntoRepository;
    private final PedidoTiendaRepository pedidoTiendaRepository;
    private final CitaCotizacionRepository citaRepository;
    private final ChatAlmacenServicio chatAlmacen;
    private final ChatCotizacionesServicio chatCotizaciones;
    private final TareaCalendarioRepository tareaRepository;
    private final ChatInstaladoresServicio chatInstaladores;

    public AdjuntoServicio(AdjuntoRepository adjuntoRepository, PedidoTiendaRepository pedidoTiendaRepository,
                           CitaCotizacionRepository citaRepository, ChatAlmacenServicio chatAlmacen,
                           ChatCotizacionesServicio chatCotizaciones, TareaCalendarioRepository tareaRepository,
                           ChatInstaladoresServicio chatInstaladores) {
        this.tareaRepository = tareaRepository;
        this.chatInstaladores = chatInstaladores;
        this.adjuntoRepository = adjuntoRepository;
        this.pedidoTiendaRepository = pedidoTiendaRepository;
        this.citaRepository = citaRepository;
        this.chatAlmacen = chatAlmacen;
        this.chatCotizaciones = chatCotizaciones;
    }

    public static boolean tipoValido(String tipo) {
        return Adjunto.PEDIDO_ALMACEN.equals(tipo) || Adjunto.COTIZACION.equals(tipo)
                || Adjunto.CHAT_ALMACEN.equals(tipo) || Adjunto.CHAT_COTIZACIONES.equals(tipo)
                || Adjunto.TAREA.equals(tipo) || Adjunto.CHAT_INSTALADORES.equals(tipo);
    }

    /**
     * Guarda los archivos y los publica en el chat que corresponde.
     * @return cuántos se guardaron
     * @throws IllegalArgumentException con el motivo, si algún archivo no sirve (no se guarda ninguno)
     */
    public int guardar(String tipo, Integer referenciaId, List<MultipartFile> archivos, String nota, String usuario) {
        return guardar(tipo, referenciaId, archivos, nota, usuario, null);
    }

    /**
     * @param para en el chat de instaladores, a qué instaladores va (solo la oficina; vacío = a todos)
     */
    public int guardar(String tipo, Integer referenciaId, List<MultipartFile> archivos, String nota, String usuario,
                       String para) {
        if (!tipoValido(tipo)) throw new IllegalArgumentException("No se sabe a qué va pegado el archivo.");
        List<MultipartFile> validos = new ArrayList<>();
        if (archivos != null) for (MultipartFile f : archivos) if (f != null && !f.isEmpty()) validos.add(f);
        if (validos.isEmpty()) throw new IllegalArgumentException("Escoge o toma al menos una foto o un video.");
        if (validos.size() > MAX_ARCHIVOS) throw new IllegalArgumentException("Máximo " + MAX_ARCHIVOS + " archivos de una vez.");
        for (MultipartFile f : validos) {
            String ct = f.getContentType() != null ? f.getContentType() : "";
            boolean video = ct.startsWith("video/");
            if (!ct.startsWith("image/") && !video) {
                throw new IllegalArgumentException("«" + f.getOriginalFilename() + "» no es una foto ni un video.");
            }
            if (f.getSize() > (video ? MAX_VIDEO : MAX_FOTO)) {
                throw new IllegalArgumentException("«" + f.getOriginalFilename() + "» es muy pesado (máximo "
                        + (video ? "60" : "15") + " MB).");
            }
        }

        String n = nota == null ? "" : nota.strip();
        if (n.length() > 500) n = n.substring(0, 500);
        String titulo = tituloPara(tipo, referenciaId);

        int guardados = 0;
        for (MultipartFile f : validos) {
            Adjunto a = new Adjunto();
            a.setTipoRef(tipo);
            a.setReferenciaId(referenciaId);
            a.setNombre(recortar(f.getOriginalFilename(), 200));
            a.setContentType(f.getContentType());
            a.setTamano(f.getSize());
            a.setNota(n);
            a.setSubidoPor(usuario);
            a.setFecha(LocalDateTime.now(Adjunto.ZONA));
            try {
                a.setDatos(f.getBytes());
            } catch (Exception e) {
                throw new IllegalArgumentException("No se pudo leer «" + f.getOriginalFilename() + "».");
            }
            a = adjuntoRepository.save(a);

            // Al chat: el primero con el texto (y el aviso al celular); los demás solo la foto
            boolean primero = guardados == 0;
            String texto = primero ? textoChat(titulo, n, validos.size()) : "";
            try {
                if (Adjunto.CHAT_INSTALADORES.equals(tipo)) {
                    chatInstaladores.publicarAdjunto(usuario, texto, a.getId(), a.isVideo(), primero, para);
                } else if (Adjunto.TAREA.equals(tipo)) {
                    // Fotos de una tarea del calendario: al chat de instaladores (las ven la oficina y los de esa tarea)
                    chatInstaladores.publicarAdjunto(usuario, texto, a.getId(), a.isVideo(), primero,
                            instaladoresDeTarea(referenciaId));
                } else if (Adjunto.PEDIDO_ALMACEN.equals(tipo) && chatInstaladores.esSoloInstalador(usuario)) {
                    // Un instalador sube fotos del pedido (ej. cómo quedó): van a su chat, no al del almacén
                    chatInstaladores.publicarAdjunto(usuario, texto, a.getId(), a.isVideo(), primero, null);
                } else if (Adjunto.PEDIDO_ALMACEN.equals(tipo) || Adjunto.CHAT_ALMACEN.equals(tipo)) {
                    chatAlmacen.publicarAdjunto(usuario, texto, a.getId(), a.isVideo(), primero);
                } else {
                    chatCotizaciones.publicarAdjunto(usuario, texto, a.getId(), a.isVideo(), primero);
                }
            } catch (Exception e) {
                log.warn("[Adjuntos] No se pudo publicar el adjunto {} en el chat: {}", a.getId(), e.toString());
            }
            guardados++;
        }
        return guardados;
    }

    /** Los usuarios de los instaladores de una tarea, separados por coma (para el "para" del chat). */
    private String instaladoresDeTarea(Integer tareaId) {
        if (tareaId == null) return null;
        try {
            return tareaRepository.findById(tareaId)
                    .map(t -> t.getInstaladores().stream()
                            .map(u -> u.getUsername() == null ? "" : u.getUsername().trim().toLowerCase())
                            .filter(u -> !u.isEmpty())
                            .collect(java.util.stream.Collectors.joining(",")))
                    .orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    public List<AdjuntoRepository.Info> listar(String tipo, Integer referenciaId) {
        if (Adjunto.PEDIDO_ALMACEN.equals(tipo) && referenciaId != null) return listarDePedido(referenciaId);
        return adjuntoRepository.findByTipoRefAndReferenciaIdOrderByIdAsc(tipo, referenciaId);
    }

    /**
     * Las fotos de un pedido del almacén MÁS las de la cotización de la que salió (la visita, las medidas,
     * o lo que se vio en la garantía), en el orden en que se subieron.
     */
    public List<AdjuntoRepository.Info> listarDePedido(int pedidoId) {
        List<AdjuntoRepository.Info> r = new ArrayList<>(
                adjuntoRepository.findByTipoRefAndReferenciaIdOrderByIdAsc(Adjunto.PEDIDO_ALMACEN, pedidoId));
        try {
            for (CitaCotizacion c : citaRepository.findByPedidoIdIn(List.of(pedidoId))) {
                r.addAll(adjuntoRepository.findByTipoRefAndReferenciaIdOrderByIdAsc(Adjunto.COTIZACION, c.getId()));
            }
            r.sort(java.util.Comparator.comparing(AdjuntoRepository.Info::getId));
        } catch (Exception e) {
            log.warn("[Adjuntos] No se pudieron juntar las fotos de la cotización del pedido {}: {}", pedidoId, e.toString());
        }
        return r;
    }

    /** Cuántas fotos/videos tiene cada referencia (ej. cada pedido del listado). */
    public Map<Integer, Long> contar(String tipo, Collection<Integer> ids) {
        Map<Integer, Long> r = new HashMap<>();
        if (ids == null || ids.isEmpty()) return r;
        try {
            for (AdjuntoRepository.Conteo c : adjuntoRepository.contarPor(tipo, ids)) r.put(c.getReferenciaId(), c.getCantidad());
        } catch (Exception e) {
            log.warn("[Adjuntos] No se pudieron contar: {}", e.toString());
        }
        // Los pedidos también cuentan las fotos de su cotización
        if (Adjunto.PEDIDO_ALMACEN.equals(tipo)) {
            try {
                Map<Integer, Integer> pedidoDeCita = new HashMap<>();
                for (CitaCotizacion c : citaRepository.findByPedidoIdIn(ids)) pedidoDeCita.put(c.getId(), c.getPedidoId());
                if (!pedidoDeCita.isEmpty()) {
                    for (AdjuntoRepository.Conteo c : adjuntoRepository.contarPor(Adjunto.COTIZACION, pedidoDeCita.keySet())) {
                        Integer pedido = pedidoDeCita.get(c.getReferenciaId());
                        if (pedido != null) r.merge(pedido, c.getCantidad(), Long::sum);
                    }
                }
            } catch (Exception e) {
                log.warn("[Adjuntos] No se pudieron contar las fotos de las cotizaciones: {}", e.toString());
            }
        }
        return r;
    }

    /** "Pedido #12 · MARIA STELLA (Garantía)" o "Cotización · CLIENTE · Lunes 28/12/2026 10:30 am". */
    public String tituloPara(String tipo, Integer referenciaId) {
        if (referenciaId == null) return "";
        try {
            if (Adjunto.PEDIDO_ALMACEN.equals(tipo)) {
                PedidoTienda p = pedidoTiendaRepository.findById(referenciaId).orElse(null);
                if (p == null) return "Pedido #" + referenciaId;
                return "Pedido #" + p.getId() + " · " + nz(p.getNombreCliente())
                        + (p.getEstado() != null && !p.getEstado().isBlank() ? " (" + p.getEstado() + ")" : "");
            }
            if (Adjunto.TAREA.equals(tipo)) {
                TareaCalendario t = tareaRepository.findById(referenciaId).orElse(null);
                if (t == null) return "Tarea";
                return "Tarea · " + nz(t.getTituloMostrado()) + " · " + nz(t.getFechaLarga()) + " " + nz(t.getHoraRango());
            }
            if (Adjunto.COTIZACION.equals(tipo)) {
                CitaCotizacion c = citaRepository.findById(referenciaId).orElse(null);
                if (c == null) return "Cotización";
                return "Cotización · " + nz(c.getNombreCliente()) + " · " + c.getFechaTexto() + " " + c.getHoraTexto();
            }
        } catch (Exception e) {
            log.warn("[Adjuntos] Título: {}", e.toString());
        }
        return "";
    }

    private static String textoChat(String titulo, String nota, int cuantos) {
        StringBuilder sb = new StringBuilder();
        if (!titulo.isEmpty()) sb.append("📷 ").append(titulo);
        if (cuantos > 1) sb.append(sb.length() > 0 ? " · " : "").append(cuantos).append(" archivos");
        if (!nota.isEmpty()) sb.append(sb.length() > 0 ? "\n" : "").append(nota);
        return sb.toString();
    }

    private static String recortar(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(s.length() - max) : s;
    }

    private static String nz(String s) { return s == null ? "" : s.trim(); }
}