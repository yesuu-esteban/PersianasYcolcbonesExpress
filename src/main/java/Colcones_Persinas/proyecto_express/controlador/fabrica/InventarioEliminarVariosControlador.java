package Colcones_Persinas.proyecto_express.controlador.fabrica;

import Colcones_Persinas.proyecto_express.modelo.fabrica.Insumo;
import Colcones_Persinas.proyecto_express.modelo.fabrica.PiezaInsumo;
import Colcones_Persinas.proyecto_express.repository.fabrica.InsumoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.PiezaInsumoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.RetazoTelaRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.RolloTelaRepository;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

/**
 * Inventario: borrar VARIOS elementos de una sola vez (insumos completos,
 * rollos, retazos y piezas sueltas), marcados con las casillas de la pantalla.
 *
 * Cada elemento se borra por separado: si uno no se puede borrar, los demás sí
 * se borran y al final se muestra cuáles fallaron y por qué.
 */
@Controller
@RequestMapping("/inventario")
public class InventarioEliminarVariosControlador {

    private final InsumoRepository insumoRepository;
    private final PiezaInsumoRepository piezaInsumoRepository;
    private final RolloTelaRepository rolloTelaRepository;
    private final RetazoTelaRepository retazoTelaRepository;

    public InventarioEliminarVariosControlador(InsumoRepository insumoRepository,
                                               PiezaInsumoRepository piezaInsumoRepository,
                                               RolloTelaRepository rolloTelaRepository,
                                               RetazoTelaRepository retazoTelaRepository) {
        this.insumoRepository = insumoRepository;
        this.piezaInsumoRepository = piezaInsumoRepository;
        this.rolloTelaRepository = rolloTelaRepository;
        this.retazoTelaRepository = retazoTelaRepository;
    }

    @PostMapping("/eliminar-varios")
    public String eliminarVarios(@RequestParam(value = "insumos", required = false) List<Integer> insumos,
                                 @RequestParam(value = "rollos", required = false) List<Integer> rollos,
                                 @RequestParam(value = "retazos", required = false) List<Integer> retazos,
                                 @RequestParam(value = "piezas", required = false) List<Integer> piezas,
                                 RedirectAttributes redirectAttributes) {

        LinkedHashSet<Integer> idsInsumos = limpiar(insumos);
        int borrados = 0;
        List<String> fallos = new ArrayList<>();

        // 1) Insumos completos (con todas sus piezas)
        for (Integer id : idsInsumos) {
            try {
                Optional<Insumo> opt = insumoRepository.findById(id);
                if (opt.isEmpty()) continue;
                Insumo insumo = opt.get();
                List<PiezaInsumo> suyas = piezaInsumoRepository.findByInsumoIdOrderByLargoRestanteAsc(id);
                if (suyas != null && !suyas.isEmpty()) piezaInsumoRepository.deleteAll(suyas);
                insumoRepository.deleteById(id);
                borrados++;
            } catch (Exception e) {
                fallos.add("Insumo #" + id + ": " + causa(e));
            }
        }

        // 2) Piezas sueltas (se saltan las de un insumo que ya se borró completo)
        for (Integer id : limpiar(piezas)) {
            try {
                Optional<PiezaInsumo> opt = piezaInsumoRepository.findById(id);
                if (opt.isEmpty()) continue;
                PiezaInsumo pieza = opt.get();
                if (pieza.getInsumo() != null && idsInsumos.contains(pieza.getInsumo().getId())) continue;
                piezaInsumoRepository.deleteById(id);
                borrados++;
            } catch (Exception e) {
                fallos.add("Pieza #" + id + ": " + causa(e));
            }
        }

        // 3) Rollos de tela
        for (Integer id : limpiar(rollos)) {
            try {
                if (!rolloTelaRepository.existsById(id)) continue;
                rolloTelaRepository.deleteById(id);
                borrados++;
            } catch (Exception e) {
                fallos.add("Rollo #" + id + ": " + causa(e));
            }
        }

        // 4) Retazos de tela
        for (Integer id : limpiar(retazos)) {
            try {
                if (!retazoTelaRepository.existsById(id)) continue;
                retazoTelaRepository.deleteById(id);
                borrados++;
            } catch (Exception e) {
                fallos.add("Retazo #" + id + ": " + causa(e));
            }
        }

        if (borrados > 0) {
            redirectAttributes.addFlashAttribute("mensaje",
                    borrados == 1 ? "Se eliminó 1 elemento del inventario."
                                  : "Se eliminaron " + borrados + " elementos del inventario.");
        }
        if (!fallos.isEmpty()) {
            fallos.forEach(f -> System.err.println("[Inventario eliminar varios] " + f));
            redirectAttributes.addFlashAttribute("error",
                    "No se pudieron eliminar " + fallos.size() + ": " + String.join(" · ", fallos));
        } else if (borrados == 0) {
            redirectAttributes.addFlashAttribute("error", "No había nada seleccionado para eliminar.");
        }
        return "redirect:/inventario";
    }

    private static LinkedHashSet<Integer> limpiar(List<Integer> ids) {
        LinkedHashSet<Integer> set = new LinkedHashSet<>();
        if (ids != null) for (Integer id : ids) if (id != null && id > 0) set.add(id);
        return set;
    }

    private static String causa(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        String m = t.getMessage();
        if (m == null || m.isBlank()) m = t.getClass().getSimpleName();
        if (m.toLowerCase().contains("foreign key") || m.toLowerCase().contains("violates")) {
            m = "está siendo usado por otro registro (pedido o historial)";
        }
        return m.length() > 160 ? m.substring(0, 160) + "…" : m;
    }
}