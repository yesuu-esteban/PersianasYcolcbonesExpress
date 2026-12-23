package Colcones_Persinas.proyecto_express.controlador.instalaciones;

import Colcones_Persinas.proyecto_express.modelo.instalaciones.TareaCalendario;
import Colcones_Persinas.proyecto_express.servicio.instalaciones.CalendarioServicio;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Map;

/**
 * Lo nuevo del panel de instalaciones (templates/instalaciones/panel.html), aparte para no
 * tocar InstalacionesControlador:
 *
 *  GET  /instalaciones/seguimiento   → las pestañas de arriba (JSON): Para mañana · Pendientes ·
 *                                      Garantías · Cancelados · Todo en bodega.
 *  POST /instalaciones/seguimiento/estado → los botones que salen al tocar una tarea en el
 *                                      calendario: Instalada/Terminada, En garantía, Cancelada,
 *                                      Volver a programada (garantía y cancelada piden la razón).
 */
@Controller
public class SeguimientoInstalacionesControlador {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(SeguimientoInstalacionesControlador.class);

    private final CalendarioServicio calendarioServicio;

    public SeguimientoInstalacionesControlador(CalendarioServicio calendarioServicio) {
        this.calendarioServicio = calendarioServicio;
    }

    @GetMapping(value = "/instalaciones/seguimiento", produces = "application/json")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> seguimiento() {
        if (!esJefe()) {
            return ResponseEntity.status(403).body(Map.of("error", "Solo el jefe ve este panel."));
        }
        try {
            return ResponseEntity.ok(calendarioServicio.seguimiento());
        } catch (Exception e) {
            log.error("[Instalaciones] Error armando el seguimiento", e);
            return ResponseEntity.status(500).body(Map.of("error", "No se pudo cargar: " + e.getMessage()));
        }
    }

    @PostMapping("/instalaciones/seguimiento/estado")
    public String cambiarEstado(@RequestParam("tareaId") int tareaId,
                                @RequestParam("estado") String estado,
                                @RequestParam(value = "motivo", required = false) String motivo,
                                @RequestParam(value = "volver", required = false) String volver,
                                RedirectAttributes ra) {
        String destino = "redirect:/instalaciones" + volverSeguro(volver);
        if (!esJefe()) {
            ra.addFlashAttribute("error", "Solo el jefe puede cambiar el estado de las tareas.");
            return destino;
        }
        try {
            TareaCalendario t = calendarioServicio.cambiarEstadoComoAdmin(tareaId, estado, motivo, usuarioActual());
            ra.addFlashAttribute("mensaje", t.getTipoEtiqueta() + " de " + t.getTituloMostrado()
                    + " → " + t.getEstadoEtiqueta() + ".");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        } catch (Exception e) {
            log.error("[Instalaciones] Error cambiando el estado de la tarea {}", tareaId, e);
            ra.addFlashAttribute("error", "No se pudo cambiar el estado: " + e.getMessage());
        }
        return destino;
    }

    /** Solo se deja volver a "?semana=AAAA-MM-DD&instalador=N" (nada de otras direcciones). */
    private static String volverSeguro(String volver) {
        if (volver == null || !volver.matches("\\?[A-Za-z0-9=&_-]{0,80}")) return "";
        return volver;
    }

    /** Igual que el panel: el jefe es ADMIN o TIENDA_ADMIN. */
    private static boolean esJefe() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        for (GrantedAuthority a : auth.getAuthorities()) {
            String r = a.getAuthority();
            if ("ROLE_ADMIN".equals(r) || "ROLE_TIENDA_ADMIN".equals(r)) return true;
        }
        return false;
    }

    private static String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getName() != null ? auth.getName() : "";
    }
}