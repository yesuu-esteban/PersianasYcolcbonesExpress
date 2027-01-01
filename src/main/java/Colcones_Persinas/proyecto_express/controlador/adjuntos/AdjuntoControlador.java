package Colcones_Persinas.proyecto_express.controlador.adjuntos;

import Colcones_Persinas.proyecto_express.controlador.cotizaciones.CotizacionControlador;
import Colcones_Persinas.proyecto_express.modelo.adjuntos.Adjunto;
import Colcones_Persinas.proyecto_express.modelo.almacen.PedidoTienda;
import Colcones_Persinas.proyecto_express.repository.adjuntos.AdjuntoRepository;
import Colcones_Persinas.proyecto_express.repository.almacen.PedidoTiendaRepository;
import Colcones_Persinas.proyecto_express.servicio.adjuntos.AdjuntoServicio;
import Colcones_Persinas.proyecto_express.servicio.chat.ChatAlmacenServicio;
import Colcones_Persinas.proyecto_express.servicio.chat.ChatCotizacionesServicio;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * FOTOS Y VIDEOS (rutas "/adjuntos/**").
 *  - POST /adjuntos/subir           sube una o varias (tipo, ref, nota, archivos). Responde JSON si lo pide
 *                                   el navegador (js/adjuntos/subir.js); si no, vuelve a la página.
 *  - GET  /adjuntos/{id}            muestra la foto o el video (el video se puede adelantar).
 *  - GET  /adjuntos/pedido/{id}     galería de un pedido del almacén (ej. las fotos de la garantía).
 *  - POST /adjuntos/{id}/eliminar   lo borra (quien lo subió o un administrador).
 */
@Controller
@RequestMapping("/adjuntos")
public class AdjuntoControlador {

    private final AdjuntoServicio adjuntoServicio;
    private final AdjuntoRepository adjuntoRepository;
    private final PedidoTiendaRepository pedidoTiendaRepository;
    private final ChatAlmacenServicio chatAlmacen;
    private final ChatCotizacionesServicio chatCotizaciones;
    private final Colcones_Persinas.proyecto_express.servicio.chat.ChatInstaladoresServicio chatInstaladores;

    public AdjuntoControlador(AdjuntoServicio adjuntoServicio, AdjuntoRepository adjuntoRepository,
                              PedidoTiendaRepository pedidoTiendaRepository, ChatAlmacenServicio chatAlmacen,
                              ChatCotizacionesServicio chatCotizaciones,
                              Colcones_Persinas.proyecto_express.servicio.chat.ChatInstaladoresServicio chatInstaladores) {
        this.chatInstaladores = chatInstaladores;
        this.adjuntoServicio = adjuntoServicio;
        this.adjuntoRepository = adjuntoRepository;
        this.pedidoTiendaRepository = pedidoTiendaRepository;
        this.chatAlmacen = chatAlmacen;
        this.chatCotizaciones = chatCotizaciones;
    }

    // ═══════════════════════════════════════════════════════════════
    // SUBIR
    // ═══════════════════════════════════════════════════════════════

    @PostMapping("/subir")
    public ResponseEntity<?> subir(@RequestParam String tipo,
                        @RequestParam(required = false) Integer ref,
                        @RequestParam(required = false) String nota,
                        @RequestParam(required = false) String volver,
                        @RequestParam(required = false) String para,
                        HttpServletRequest request) {
        boolean json = quiereJson(request);
        List<MultipartFile> archivos = new ArrayList<>();
        if (request instanceof MultipartHttpServletRequest mr) archivos.addAll(mr.getFiles("archivos"));

        String error = null;
        int guardados = 0;
        String usuario = usuarioActual();
        if (!puedeSubir(tipo, usuario)) {
            error = "No tienes permiso para subir fotos aquí.";
        } else {
            try {
                Integer referencia = Adjunto.CHAT_ALMACEN.equals(tipo) || Adjunto.CHAT_COTIZACIONES.equals(tipo)
                        || Adjunto.CHAT_INSTALADORES.equals(tipo) ? null : ref;
                if (referencia == null && (Adjunto.PEDIDO_ALMACEN.equals(tipo) || Adjunto.COTIZACION.equals(tipo) || Adjunto.TAREA.equals(tipo))) {
                    throw new IllegalArgumentException("No se sabe a qué pedido o cotización va.");
                }
                guardados = adjuntoServicio.guardar(tipo, referencia, archivos, nota, usuario, para);
            } catch (IllegalArgumentException e) {
                error = e.getMessage();
            } catch (Exception e) {
                error = "No se pudo guardar: " + e.getClass().getSimpleName();
            }
        }

        if (json) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("ok", error == null);
            r.put("guardados", guardados);
            if (error != null) r.put("error", error);
            return ResponseEntity.status(error == null ? HttpStatus.OK : HttpStatus.BAD_REQUEST)
                    .contentType(MediaType.APPLICATION_JSON).body(r);
        }
        String destino = volverSeguro(volver);
        destino += (destino.contains("?") ? "&" : "?") + (error == null ? "subidas=" + guardados
                : "errorSubida=" + URLEncoder.encode(error, StandardCharsets.UTF_8));
        // Sin JavaScript: se vuelve a la página (303 = "ve a esta otra dirección")
        return ResponseEntity.status(HttpStatus.SEE_OTHER).header(HttpHeaders.LOCATION, destino).build();
    }

    // ═══════════════════════════════════════════════════════════════
    // VER
    // ═══════════════════════════════════════════════════════════════

    @GetMapping("/{id}")
    public ResponseEntity<Resource> ver(@PathVariable("id") long id) {
        Adjunto a = adjuntoRepository.findById(id).orElse(null);
        if (a == null) return ResponseEntity.notFound().build();
        if (!puedeVer(a.getTipoRef(), usuarioActual())) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        MediaType tipo;
        try { tipo = MediaType.parseMediaType(a.getContentType()); } catch (Exception e) { tipo = MediaType.APPLICATION_OCTET_STREAM; }
        String nombre = a.getNombre() == null || a.getNombre().isBlank() ? ("archivo-" + id) : a.getNombre();
        // Devolver un "Resource" deja que Spring atienda los pedazos (Range): así el video se puede adelantar
        return ResponseEntity.ok()
                .contentType(tipo)
                .cacheControl(CacheControl.maxAge(30, TimeUnit.DAYS).cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename*=UTF-8''"
                        + URLEncoder.encode(nombre, StandardCharsets.UTF_8).replace("+", "%20"))
                .body(new ByteArrayResource(a.getDatos()));
    }

    /** Galería de un pedido del almacén (fotos y videos de la garantía, de la instalación…). */
    @GetMapping("/pedido/{id}")
    public String galeriaPedido(@PathVariable("id") int id,
                                @RequestParam(required = false) String volver,
                                @RequestParam(required = false) Integer subidas,
                                @RequestParam(required = false) String errorSubida,
                                Model model) {
        String usuario = usuarioActual();
        if (!puedeVer(Adjunto.PEDIDO_ALMACEN, usuario)) return "redirect:/portal";
        PedidoTienda p = pedidoTiendaRepository.findById(id).orElse(null);
        if (p == null) return "redirect:/almacen/listado";
        List<AdjuntoRepository.Info> lista = adjuntoServicio.listar(Adjunto.PEDIDO_ALMACEN, id);
        Map<Long, Boolean> puedeBorrar = new HashMap<>();
        for (AdjuntoRepository.Info i : lista) puedeBorrar.put(i.getId(), puedeEliminar(i.getSubidoPor(), usuario));

        model.addAttribute("titulo", "Pedido #" + p.getId() + " · " + (p.getNombreCliente() != null ? p.getNombreCliente() : ""));
        model.addAttribute("estado", p.getEstado());
        model.addAttribute("tipo", Adjunto.PEDIDO_ALMACEN);
        model.addAttribute("ref", id);
        model.addAttribute("adjuntos", lista);
        model.addAttribute("puedeBorrar", puedeBorrar);
        model.addAttribute("puedeSubir", puedeSubir(Adjunto.PEDIDO_ALMACEN, usuario));
        model.addAttribute("volver", volverSeguro(volver == null ? "/almacen/listado" : volver));
        model.addAttribute("aqui", "/adjuntos/pedido/" + id + (volver != null ? "?volver=" + URLEncoder.encode(volverSeguro(volver), StandardCharsets.UTF_8) : ""));
        if (subidas != null && subidas > 0) model.addAttribute("mensaje", subidas == 1 ? "Se subió 1 archivo y salió en el chat del almacén."
                : "Se subieron " + subidas + " archivos y salieron en el chat del almacén.");
        if (errorSubida != null) model.addAttribute("error", errorSubida);
        return "adjuntos/galeria";
    }

    /**
     * Lista (JSON) de las fotos y videos de un pedido, cotización o tarea.
     * La usa el cuadro de fotos de los formularios para mostrarlas sin recargar la página.
     */
    @GetMapping("/lista")
    @ResponseBody
    public ResponseEntity<?> lista(@RequestParam String tipo, @RequestParam Integer ref) {
        String usuario = usuarioActual();
        if (!AdjuntoServicio.tipoValido(tipo) || !puedeVer(tipo, usuario)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("error", "No tienes permiso para ver estas fotos."));
        }
        List<Map<String, Object>> r = new ArrayList<>();
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy h:mm a", new java.util.Locale("es", "CO"));
        for (AdjuntoRepository.Info i : adjuntoServicio.listar(tipo, ref)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", i.getId());
            m.put("video", i.getContentType() != null && i.getContentType().startsWith("video/"));
            m.put("nota", i.getNota() == null ? "" : i.getNota());
            m.put("quien", i.getSubidoPor() == null ? "" : i.getSubidoPor());
            m.put("fecha", i.getFecha() == null ? "" : i.getFecha().format(f));
            m.put("puedeBorrar", puedeEliminar(i.getSubidoPor(), usuario));
            r.add(m);
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(r);
    }

    @PostMapping("/{id}/eliminar")
    public ResponseEntity<?> eliminar(@PathVariable("id") long id, @RequestParam(required = false) String volver,
                                      HttpServletRequest request) {
        Adjunto a = adjuntoRepository.findById(id).orElse(null);
        boolean borrado = false;
        if (a != null && puedeEliminar(a.getSubidoPor(), usuarioActual())) {
            adjuntoRepository.delete(a);
            borrado = true;
        }
        if (quiereJson(request)) {
            return ResponseEntity.status(borrado ? HttpStatus.OK : HttpStatus.FORBIDDEN)
                    .contentType(MediaType.APPLICATION_JSON).body(Map.of("ok", borrado));
        }
        return ResponseEntity.status(HttpStatus.SEE_OTHER).header(HttpHeaders.LOCATION, volverSeguro(volver)).build();
    }

    // ═══════════════════════════════════════════════════════════════
    // PERMISOS Y AYUDAS
    // ═══════════════════════════════════════════════════════════════

    private boolean puedeSubir(String tipo, String usuario) {
        if (tipo == null) return false;
        switch (tipo) {
            case Adjunto.PEDIDO_ALMACEN:
            case Adjunto.TAREA:
                return tieneRol("TIENDA", "TIENDA_ADMIN", "ADMIN", "SUPERUSUARIO", "INSTALADOR");
            case Adjunto.COTIZACION:
                return CotizacionControlador.puedeEntrar();
            case Adjunto.CHAT_ALMACEN:
                return chatAlmacen.esIntegrante(usuario);
            case Adjunto.CHAT_COTIZACIONES:
                return chatCotizaciones.esIntegrante(usuario);
            case Adjunto.CHAT_INSTALADORES:
                return chatInstaladores.esIntegrante(usuario);
            default:
                return false;
        }
    }

    /** Ver: quien puede subir ahí, o quien está en el chat donde salió. */
    private boolean puedeVer(String tipo, String usuario) {
        if (puedeSubir(tipo, usuario)) return true;
        if ((Adjunto.PEDIDO_ALMACEN.equals(tipo) || Adjunto.TAREA.equals(tipo) || Adjunto.CHAT_ALMACEN.equals(tipo))
                && chatAlmacen.esIntegrante(usuario)) return true;
        if (Adjunto.COTIZACION.equals(tipo) || Adjunto.CHAT_COTIZACIONES.equals(tipo)) return chatCotizaciones.esIntegrante(usuario);
        // Lo de una tarea o un pedido que salió en el chat de instaladores
        if (Adjunto.TAREA.equals(tipo) || Adjunto.PEDIDO_ALMACEN.equals(tipo)) return chatInstaladores.esIntegrante(usuario);
        return false;
    }

    private boolean puedeEliminar(String subidoPor, String usuario) {
        if (usuario == null) return false;
        if (subidoPor != null && subidoPor.equalsIgnoreCase(usuario)) return true;
        return tieneRol("ADMIN", "SUPERUSUARIO", "TIENDA_ADMIN");
    }

    private static boolean quiereJson(HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        return (accept != null && accept.contains("application/json")) || "1".equals(request.getParameter("json"));
    }

    /** Solo se vuelve a páginas de esta misma aplicación. */
    private static String volverSeguro(String volver) {
        if (volver == null || !volver.startsWith("/") || volver.startsWith("//") || volver.contains("\\")
                || volver.contains("\r") || volver.contains("\n")) return "/portal";
        return volver.replaceAll("([?&])(token|subidas|errorSubida)=[^&]*&?", "$1").replaceAll("[?&]$", "");
    }

    private static boolean tieneRol(String... roles) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        for (var g : auth.getAuthorities()) for (String r : roles) if (("ROLE_" + r).equals(g.getAuthority())) return true;
        return false;
    }

    private static String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : null;
    }
}