package Colcones_Persinas.proyecto_express.controlador.chat;

import Colcones_Persinas.proyecto_express.controlador.cotizaciones.CotizacionControlador;
import Colcones_Persinas.proyecto_express.servicio.chat.ChatCotizacionesServicio;
import Colcones_Persinas.proyecto_express.servicio.chat.WebPushServicio;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Chat de cotizaciones. Rutas "/chat-cotizaciones/**".
 * Solo entran los integrantes (los administradores los agregan desde el botón 👥 del chat).
 * Los mensajes se actualizan solos cada pocos segundos y llegan notificaciones al celular.
 */
@Controller
@RequestMapping("/chat-cotizaciones")
public class ChatCotizacionesControlador {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ChatCotizacionesControlador.class);

    private final ChatCotizacionesServicio chat;
    private final WebPushServicio webPush;

    public ChatCotizacionesControlador(ChatCotizacionesServicio chat, WebPushServicio webPush) {
        this.chat = chat;
        this.webPush = webPush;
    }

    // ═══════════════════════════════════════════════════════════════
    // PANTALLA
    // ═══════════════════════════════════════════════════════════════

    @GetMapping
    public String chat(@RequestParam(name = "integrantes", required = false) String abrirIntegrantes, Model model) {
        String yo = usuarioActual();
        if (!chat.esIntegrante(yo)) {
            log.warn("[Chat] {} intentó entrar pero no está en el chat.", yo);
            return "redirect:/portal";
        }
        boolean admin = chat.esAdministrador(yo);
        model.addAttribute("yo", yo);
        model.addAttribute("esAdministrador", admin);
        model.addAttribute("puedeVerCalendario", CotizacionControlador.puedeEntrar());
        // La pantalla (templates/chat/sala.html) es la misma del chat de almacén: aquí van sus datos
        model.addAttribute("salaNombre", "Chat de cotizaciones");
        model.addAttribute("salaTitulo", "💬 Cotizaciones");
        model.addAttribute("salaBase", "/chat-cotizaciones");
        model.addAttribute("calendarioUrl", CotizacionControlador.puedeEntrar() ? "/cotizaciones" : null);
        model.addAttribute("salaVacio", "Todavía no hay mensajes. A la medianoche llegan aquí las cotizaciones del día.");
        model.addAttribute("salaAgendaVacia", "No hay cotizaciones agendadas para este día.");
        model.addAttribute("salaUnidad", "cita");
        model.addAttribute("salaUnidades", "citas");
        model.addAttribute("abrirIntegrantes", abrirIntegrantes != null);
        // Si algo de la lista de integrantes falla, el chat abre igual y el error queda en la terminal
        try {
            model.addAttribute("integrantes", chat.integrantesParaMostrar());
            model.addAttribute("usuariosParaAgregar", admin ? chat.usuariosParaAgregar() : List.of());
        } catch (Exception e) {
            log.error("[Chat] Error armando la lista de integrantes", e);
            model.addAttribute("integrantes", List.of());
            model.addAttribute("usuariosParaAgregar", List.of());
            model.addAttribute("error", "No se pudo cargar la lista de integrantes: " + e.getMessage());
        }
        return "chat/sala";
    }

    /** Todos los mensajes (la pantalla lo pide cada pocos segundos). */
    @GetMapping("/mensajes")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> mensajes() {
        String yo = usuarioActual();
        if (!chat.esIntegrante(yo)) return ResponseEntity.status(403).build();
        Map<String, Object> r = new LinkedHashMap<>();
        try {
            r.put("mensajes", chat.listar(yo));
        } catch (Exception e) {
            log.error("[Chat] Error leyendo los mensajes", e);
            return ResponseEntity.status(500).body(Map.of("error", "No se pudieron leer los mensajes: " + e.getMessage()));
        }
        return ResponseEntity.ok(r);
    }

    @PostMapping("/enviar")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> enviar(@RequestParam(required = false) String texto) {
        try {
            chat.escribir(usuarioActual(), texto);
            return ResponseEntity.ok(Map.of("ok", true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", e.getMessage()));
        }
    }

    @PostMapping("/mensajes/{id}/borrar")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> borrar(@PathVariable("id") long id) {
        try {
            chat.borrarMensaje(id, usuarioActual());
            return ResponseEntity.ok(Map.of("ok", true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", e.getMessage()));
        }
    }

    @PostMapping("/leido")
    @ResponseBody
    public Map<String, Object> leido(@RequestParam long hasta) {
        chat.marcarLeido(usuarioActual(), hasta);
        return Map.of("ok", true);
    }

    /** Para la tarjeta del portal: ¿estoy en el chat? ¿cuántos sin leer? */
    @GetMapping("/estado")
    @ResponseBody
    public Map<String, Object> estado() {
        String yo = usuarioActual();
        boolean integrante = chat.esIntegrante(yo);
        return Map.of("integrante", integrante, "noLeidos", integrante ? chat.noLeidos(yo) : 0);
    }

    // ═══════════════════════════════════════════════════════════════
    // NOTIFICACIONES
    // ═══════════════════════════════════════════════════════════════

    @GetMapping("/push/clave")
    @ResponseBody
    public Map<String, Object> clavePush() {
        return Map.of("clave", webPush.clavePublica());
    }

    /** El navegador manda: { endpoint, keys: { p256dh, auth } }. */
    @PostMapping("/push/suscribir")
    @ResponseBody
    @SuppressWarnings("unchecked")
    public ResponseEntity<Map<String, Object>> suscribir(@RequestBody Map<String, Object> datos,
                                                         @RequestHeader(value = "User-Agent", required = false) String navegador) {
        String yo = usuarioActual();
        if (!chat.esIntegrante(yo)) return ResponseEntity.status(403).build();
        try {
            Object k = datos.get("keys");
            Map<String, Object> keys = k instanceof Map ? (Map<String, Object>) k : Map.of();
            webPush.suscribir(yo, texto(datos.get("endpoint")), texto(keys.get("p256dh")), texto(keys.get("auth")), navegador);
            return ResponseEntity.ok(Map.of("ok", true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", e.getMessage()));
        }
    }

    @PostMapping("/push/quitar")
    @ResponseBody
    public Map<String, Object> quitarPush(@RequestBody Map<String, Object> datos) {
        webPush.quitar(texto(datos.get("endpoint")));
        return Map.of("ok", true);
    }

    @PostMapping("/push/probar")
    @ResponseBody
    public Map<String, Object> probarPush() {
        String yo = usuarioActual();
        if (chat.esIntegrante(yo)) chat.notificacionDePrueba(yo);
        return Map.of("ok", true);
    }

    // ═══════════════════════════════════════════════════════════════
    // INTEGRANTES Y ROLES (solo administradores del grupo)
    // ═══════════════════════════════════════════════════════════════

    @PostMapping("/integrantes/agregar")
    public String agregar(@RequestParam String usuario, RedirectAttributes ra) {
        String yo = usuarioActual();
        if (!chat.esAdministrador(yo)) return "redirect:/chat-cotizaciones";
        try {
            chat.agregar(usuario, yo);
            ra.addFlashAttribute("mensaje", chat.nombreDe(usuario) + " ya está en el chat.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/chat-cotizaciones?integrantes=1";
    }

    /** Nombrar (admin=true) o quitar (admin=false) a alguien como administrador del grupo. */
    @PostMapping("/integrantes/rol")
    public String cambiarRol(@RequestParam String usuario, @RequestParam boolean admin, RedirectAttributes ra) {
        String yo = usuarioActual();
        try {
            chat.cambiarAdministrador(usuario, admin, yo);
            ra.addFlashAttribute("mensaje", chat.nombreDe(usuario) + (admin ? " ahora es administrador del grupo."
                                                                            : " ya no es administrador del grupo."));
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/chat-cotizaciones?integrantes=1";
    }

    @PostMapping("/integrantes/quitar")
    public String quitar(@RequestParam String usuario, RedirectAttributes ra) {
        String yo = usuarioActual();
        if (!chat.esAdministrador(yo)) return "redirect:/chat-cotizaciones";
        try {
            chat.quitar(usuario);
            ra.addFlashAttribute("mensaje", chat.nombreDe(usuario) + " salió del chat.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/chat-cotizaciones?integrantes=1";
    }

    // ── utilidades ─────────────────────────────────────────────────

    private static String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getName() != null ? auth.getName() : "";
    }

    private static String texto(Object o) {
        return o == null ? "" : o.toString().trim();
    }
}