package Colcones_Persinas.proyecto_express.controlador.instalaciones;

import Colcones_Persinas.proyecto_express.servicio.instalaciones.CalendarioServicio;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Las pestañas de arriba del panel de instalaciones (templates/instalaciones/panel.html):
 * Para mañana · Pendientes (más de una semana de atraso) · Garantías · Cancelados · Todo en bodega.
 *
 * La pantalla lo pide con  GET /instalaciones/seguimiento  (static/js/instalaciones/panel.js).
 * Es un controlador aparte para no tocar InstalacionesControlador.
 */
@RestController
public class SeguimientoInstalacionesControlador {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(SeguimientoInstalacionesControlador.class);

    private final CalendarioServicio calendarioServicio;

    public SeguimientoInstalacionesControlador(CalendarioServicio calendarioServicio) {
        this.calendarioServicio = calendarioServicio;
    }

    @GetMapping(value = "/instalaciones/seguimiento", produces = "application/json")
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
}