package Colcones_Persinas.proyecto_express.controlador.fabrica;

import Colcones_Persinas.proyecto_express.modelo.fabrica.Pedido;
import Colcones_Persinas.proyecto_express.repository.fabrica.PedidoRepository;
import Colcones_Persinas.proyecto_express.servicio.fabrica.OrdenServicio;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PRODUCCIÓN (rutas "/produccion/**"): la pantalla de los TRABAJADORES DE FÁBRICA.
 *
 *  - Solo ven lo que les falta: pedidos POR FINALIZAR y pedidos POR DESPACHAR, con sus productos
 *    (tipo, medidas, color, mando). Nada de precios, inventario, contabilidad ni crear pedidos.
 *  - Escogen varios pedidos (con la casilla o escaneando el código QR de la orden impresa)
 *    y los marcan Finalizados o Despachados de una vez.
 *  - El QR de la orden abre /produccion/orden/{n}: la ficha de ese pedido con su botón.
 *
 * Entran: TRABAJADOR_FABRICA, y también FABRICA y ADMIN (el jefe también puede escanear).
 * Aquí solo se AVANZA el estado (Pendiente → Finalizado → Despachado). Devolver un pedido
 * a pendiente se hace desde Fábrica → Pedidos (solo el jefe).
 */
@Controller
@RequestMapping("/produccion")
@PreAuthorize("hasAnyRole('TRABAJADOR_FABRICA','FABRICA','ADMIN')")
public class ProduccionControlador {

    public static final String FINALIZAR = "finalizar";
    public static final String DESPACHAR = "despachar";

    private final PedidoRepository pedidoRepository;
    private final OrdenServicio ordenServicio;

    public ProduccionControlador(PedidoRepository pedidoRepository, OrdenServicio ordenServicio) {
        this.pedidoRepository = pedidoRepository;
        this.ordenServicio = ordenServicio;
    }

    // ═══════════════════════════════════════════════════════════════
    // LISTA: por finalizar / por despachar
    // ═══════════════════════════════════════════════════════════════

    @GetMapping
    public String lista(@RequestParam(required = false, defaultValue = FINALIZAR) String ver, Model model) {
        String pestana = DESPACHAR.equals(ver) ? DESPACHAR : FINALIZAR;

        List<OrdenServicio.OrdenVista> porFinalizar = new ArrayList<>();
        List<OrdenServicio.OrdenVista> porDespachar = new ArrayList<>();
        for (OrdenServicio.OrdenVista o : ordenesConTrabajo()) {
            if (!o.isFinalizada()) porFinalizar.add(o);
            else if (!o.isDespachada()) porDespachar.add(o);
        }

        model.addAttribute("ver", pestana);
        model.addAttribute("ordenes", FINALIZAR.equals(pestana) ? porFinalizar : porDespachar);
        model.addAttribute("totalPorFinalizar", porFinalizar.size());
        model.addAttribute("totalPorDespachar", porDespachar.size());
        model.addAttribute("puedeVerFabrica", tieneRol("FABRICA") || tieneRol("ADMIN"));
        return "produccion/lista";
    }

    /** La ficha de UN pedido (la abre el QR de la orden impresa). */
    @GetMapping("/orden/{numero}")
    public String orden(@PathVariable("numero") int numero, Model model, RedirectAttributes ra) {
        OrdenServicio.OrdenVista o = vista(numero);
        if (o == null) {
            ra.addFlashAttribute("error", "No existe el pedido #" + numero + ".");
            return "redirect:/produccion";
        }
        model.addAttribute("o", o);
        model.addAttribute("puedeVerFabrica", tieneRol("FABRICA") || tieneRol("ADMIN"));
        return "produccion/orden";
    }

    /** Para el escáner: en qué va un pedido (cuando no está en la lista que se está viendo). */
    @GetMapping("/consulta/{numero}")
    @ResponseBody
    public Map<String, Object> consulta(@PathVariable("numero") int numero) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("numero", numero);
        OrdenServicio.OrdenVista o = vista(numero);
        r.put("existe", o != null);
        if (o != null) {
            r.put("estado", o.getEstado());
            r.put("finalizada", o.isFinalizada());
            r.put("despachada", o.isDespachada());
            r.put("soloVenta", o.isSoloVenta());
            r.put("cliente", texto(o.getDistribuidor()) + " · " + texto(o.getCliente()));
            r.put("resumen", o.getResumen());
        }
        return r;
    }

    // ═══════════════════════════════════════════════════════════════
    // FINALIZAR / DESPACHAR VARIOS DE UNA VEZ
    // ═══════════════════════════════════════════════════════════════

    @PostMapping("/finalizar")
    @Transactional
    public String finalizar(HttpServletRequest request, RedirectAttributes ra) {
        return cambiar(FINALIZAR, request, ra);
    }

    @PostMapping("/despachar")
    @Transactional
    public String despachar(HttpServletRequest request, RedirectAttributes ra) {
        return cambiar(DESPACHAR, request, ra);
    }

    private String cambiar(String accion, HttpServletRequest request, RedirectAttributes ra) {
        // Se leen todos los valores a mano: con uno solo, Spring a veces lo parte por comas
        Set<Integer> numeros = new LinkedHashSet<>();
        String[] valores = request.getParameterValues("ordenes");
        if (valores != null) {
            for (String v : valores) {
                for (String parte : v.split(",")) {
                    try { numeros.add(Integer.parseInt(parte.trim().replace("#", ""))); } catch (NumberFormatException ignorada) { }
                }
            }
        }
        String volver = destino(request.getParameter("volver"), request.getParameter("estadoFiltro"), accion, numeros);
        if (numeros.isEmpty()) {
            ra.addFlashAttribute("error", "No escogiste ningún pedido.");
            return volver;
        }

        List<String> hechos = new ArrayList<>();
        List<String> yaEstaban = new ArrayList<>();
        List<String> sinFinalizar = new ArrayList<>();
        List<String> noExisten = new ArrayList<>();
        for (int n : numeros) {
            List<Pedido> fabricados = new ArrayList<>();
            for (Pedido p : ordenServicio.productosDeOrden(n)) if (!p.isVentaDirecta()) fabricados.add(p);
            if (fabricados.isEmpty()) { noExisten.add("#" + n); continue; }

            boolean todosFinalizados = fabricados.stream().allMatch(p -> Boolean.TRUE.equals(p.getEnsamblado()));
            boolean todosDespachados = fabricados.stream().allMatch(p -> Boolean.TRUE.equals(p.getDespachado()));
            if (FINALIZAR.equals(accion)) {
                if (todosFinalizados) { yaEstaban.add("#" + n); continue; }
                for (Pedido p : fabricados) p.setEnsamblado(true);
            } else {
                if (todosDespachados) { yaEstaban.add("#" + n); continue; }
                if (!todosFinalizados) { sinFinalizar.add("#" + n); continue; }
                for (Pedido p : fabricados) p.setDespachado(true);
            }
            for (Pedido p : fabricados) {
                p.calcularEstadoGeneral();
                pedidoRepository.save(p);
            }
            hechos.add("#" + n);
        }

        String verbo = FINALIZAR.equals(accion) ? "finalizado" : "despachado";
        if (!hechos.isEmpty()) {
            ra.addFlashAttribute("mensaje", (FINALIZAR.equals(accion) ? "✔ " : "🚚 ")
                    + (hechos.size() == 1 ? "Pedido " + hechos.get(0) + " " + verbo + "."
                                          : hechos.size() + " pedidos " + verbo + "s: " + String.join(", ", hechos) + "."));
        }
        List<String> avisos = new ArrayList<>();
        if (!yaEstaban.isEmpty()) avisos.add("Ya estaban " + verbo + "s: " + String.join(", ", yaEstaban) + ".");
        if (!sinFinalizar.isEmpty()) avisos.add("No se despacharon porque todavía no están finalizados: "
                + String.join(", ", sinFinalizar) + ".");
        if (!noExisten.isEmpty()) avisos.add("No existen (o no tienen nada que fabricar): " + String.join(", ", noExisten) + ".");
        if (!avisos.isEmpty()) ra.addFlashAttribute(hechos.isEmpty() ? "error" : "aviso", String.join(" ", avisos));
        return volver;
    }

    /** A dónde vuelve: a la ficha del pedido, a Fábrica → Pedidos (selección múltiple) o a la lista. */
    private static String destino(String volver, String estadoFiltro, String accion, Set<Integer> numeros) {
        if ("taller".equals(volver)) {
            String estado = estadoFiltro != null && java.util.List.of("Todos", "Pendiente", "Finalizado", "Despachado")
                    .contains(estadoFiltro) ? estadoFiltro : "Todos";
            return "redirect:/taller/pedidos?estado=" + estado;
        }
        if ("orden".equals(volver) && numeros.size() == 1) {
            return "redirect:/produccion/orden/" + numeros.iterator().next();
        }
        // Después de finalizar se queda en "por finalizar" (para seguir); después de despachar, en "por despachar"
        return "redirect:/produccion?ver=" + (DESPACHAR.equals(accion) ? DESPACHAR : FINALIZAR);
    }

    // ═══════════════════════════════════════════════════════════════
    // AYUDAS
    // ═══════════════════════════════════════════════════════════════

    /** Las órdenes que tienen algo que fabricar (no solo venta directa), las más viejas primero. */
    private List<OrdenServicio.OrdenVista> ordenesConTrabajo() {
        List<Pedido> todos = pedidoRepository.findAll(
                Sort.by(Sort.Direction.DESC, "fechaCreacion").and(Sort.by(Sort.Direction.DESC, "id")));
        if (todos == null) todos = new ArrayList<>();
        // Solo las órdenes que tienen algo sin despachar (las ya despachadas no interesan aquí)
        List<Pedido> conPendiente = new ArrayList<>();
        Set<Integer> ordenesAbiertas = new LinkedHashSet<>();
        for (Pedido p : todos) {
            if (!p.isVentaDirecta() && !Boolean.TRUE.equals(p.getDespachado())) ordenesAbiertas.add(p.getOrdenClave());
        }
        for (Pedido p : todos) if (ordenesAbiertas.contains(p.getOrdenClave())) conPendiente.add(p);

        List<OrdenServicio.OrdenVista> ordenes = OrdenServicio.agrupar(conPendiente, OrdenServicio.porOrden(conPendiente));
        ordenes.removeIf(OrdenServicio.OrdenVista::isSoloVenta);
        Collections.reverse(ordenes);   // la más vieja primero: es la que más urge
        return ordenes;
    }

    /** La orden número n (con todos sus productos), o null si no existe. */
    private OrdenServicio.OrdenVista vista(int numero) {
        List<Pedido> items = ordenServicio.productosDeOrden(numero);
        if (items.isEmpty()) return null;
        items.sort((a, b) -> Integer.compare(a.getId(), b.getId()));
        return new OrdenServicio.OrdenVista(numero, items, items);
    }

    private static boolean tieneRol(String rol) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> ("ROLE_" + rol).equals(a.getAuthority()));
    }

    private static String texto(String s) { return s == null ? "" : s.trim(); }
}