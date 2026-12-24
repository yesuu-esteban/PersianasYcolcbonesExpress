package Colcones_Persinas.proyecto_express.controlador.instalaciones;

import Colcones_Persinas.proyecto_express.servicio.instalaciones.CalendarioServicio;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * "Mi agenda" del instalador: poner una instalación EN GARANTÍA con la razón
 * (templates/instalaciones/mi_detalle.html). Lo puede hacer cualquier instalador,
 * con o sin permisos. Es aparte para no tocar MiCalendarioControlador.
 */
@Controller
public class MiAgendaGarantiaControlador {

    private final CalendarioServicio calendarioServicio;

    public MiAgendaGarantiaControlador(CalendarioServicio calendarioServicio) {
        this.calendarioServicio = calendarioServicio;
    }

    @PreAuthorize("hasRole('INSTALADOR')")
    @PostMapping("/mi-calendario/{id}/garantia")
    public String ponerEnGarantia(@PathVariable("id") int id,
                                  @RequestParam(value = "motivo", required = false) String motivo,
                                  RedirectAttributes ra) {
        try {
            calendarioServicio.ponerEnGarantiaComoInstalador(id, usuarioActual(), motivo);
            ra.addFlashAttribute("mensaje", "🛠️ Quedó en garantía. El jefe y el almacén ya lo ven, con la razón.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/mi-calendario/" + id;
    }

    private static String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "";
    }
}