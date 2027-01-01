package Colcones_Persinas.proyecto_express.controlador.chat;

import Colcones_Persinas.proyecto_express.servicio.chat.ChatInstaladoresServicio;
import Colcones_Persinas.proyecto_express.servicio.chat.WebPushServicio;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Chat de INSTALADORES. Rutas "/chat-instaladores/**".
 * Solo lo de instalaciones: lo programado a las 7 pm y los avisos del calendario.
 * La oficina y el super usuario ven todo y escriben a todos o a algunos; cada instalador ve solo lo suyo.
 * No hay que agregar a nadie: están la oficina y todos los instaladores activos.
 * La pantalla es la misma de los otros chats: templates/chat/sala.html.
 */
@Controller
@RequestMapping("/chat-instaladores")
public class ChatInstaladoresControlador {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ChatInstaladoresControlador.class);

    private final ChatInstaladoresServicio chat;
    private final WebPushServicio webPush;

    public ChatInstaladoresControlador(ChatInstaladoresServicio chat, WebPushServicio webPush) {
        this.chat = chat;
        this.webPush = webPush;
    }

    @GetMapping
    public String chat(Model model) {
        String yo = usuarioActual();
        if (!chat.esIntegrante(yo)) {
            log.warn("[Chat instaladores] {} intentó entrar pero no está en el chat.", yo);
            return "redirect:/portal";
        }
        boolean oficina = chat.esOficina(yo);
        model.addAttribute("yo", yo);
        model.addAttribute("esAdministrador", false);          // aquí nadie agrega ni saca gente
        model.addAttribute("integrantesAutomaticos", true);
        model.addAttribute("esOficina", oficina);
        model.addAttribute("salaNombre", "Chat de instaladores");
        model.addAttribute("salaTitulo", "🔧 Instaladores");
        model.addAttribute("salaBase", "/chat-instaladores");
        model.addAttribute("calendarioUrl", oficina ? "/instalaciones" : "/mi-calendario");
        model.addAttribute("salaVacio", oficina
                ? "Todavía no hay mensajes. Aquí llega lo que se agenda en Instalaciones, lo que los instaladores "
                  + "agregan en su agenda y, a las 7 pm, lo programado para el día siguiente."
                : "Todavía no hay mensajes. Aquí te llega lo que te agendan y, a las 7 pm, lo tuyo para mañana.");
        model.addAttribute("salaAgendaVacia", oficina ? "No hay nada programado para este día." : "No tienes nada programado.");
        model.addAttribute("salaUnidad", "trabajo");
        model.addAttribute("salaUnidades", "trabajos");
        model.addAttribute("abrirIntegrantes", false);
        try {
            model.addAttribute("integrantes", chat.integrantesParaMostrar());
            model.addAttribute("instaladoresPara", oficina ? chat.instaladoresParaEscoger() : List.of());
        } catch (Exception e) {
            log.error("[Chat instaladores] Error armando la lista de integrantes", e);
            model.addAttribute("integrantes", List.of());
            model.addAttribute("instaladoresPara", List.of());
        }
        model.addAttribute("usuariosParaAgregar", List.of());
        return "chat/sala";
    }

    @GetMapping("/mensajes")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> mensajes() {
        String yo = usuarioActual();
        if (!chat.esIntegrante(yo)) return ResponseEntity.status(403).build();
        Map<String, Object> r = new LinkedHashMap<>();
        try {
            r.put("mensajes", chat.listar(yo));
        } catch (Exception e) {
            log.error("[Chat instaladores] Error leyendo los mensajes", e);
            return ResponseEntity.status(500).body(Map.of("error", "No se pudieron leer los mensajes: " + e.getMessage()));
        }
        return ResponseEntity.ok(r);
    }

    /** "para": usuarios de los instaladores separados por coma (solo la oficina; vacío = todos). */
    @PostMapping("/enviar")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> enviar(@RequestParam(required = false) String texto,
                                                      @RequestParam(required = false) String para) {
        try {
            chat.escribir(usuarioActual(), texto, para);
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

    /** Para la tarjeta del portal y el menú: ¿estoy en el chat? ¿cuántos sin leer? */
    @GetMapping("/estado")
    @ResponseBody
    public Map<String, Object> estado() {
        String yo = usuarioActual();
        boolean integrante = chat.esIntegrante(yo);
        long noLeidos = 0;
        try {
            if (integrante) noLeidos = chat.noLeidos(yo);
        } catch (Exception e) {
            log.warn("[Chat instaladores] No se pudieron contar los sin leer: {}", e.toString());
        }
        return Map.of("integrante", integrante, "noLeidos", noLeidos);
    }

    // ── Notificaciones (las mismas suscripciones de los otros chats) ──

    @GetMapping("/push/clave")
    @ResponseBody
    public Map<String, Object> clavePush() {
        return Map.of("clave", webPush.clavePublica());
    }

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

    private static String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getName() != null ? auth.getName() : "";
    }

    private static String texto(Object o) {
        return o == null ? "" : o.toString().trim();
    }
}