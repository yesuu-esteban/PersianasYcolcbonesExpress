package Colcones_Persinas.proyecto_express.servicio.cotizaciones;

import Colcones_Persinas.proyecto_express.modelo.almacen.DetallePedidoTienda;
import Colcones_Persinas.proyecto_express.modelo.almacen.PedidoTienda;
import Colcones_Persinas.proyecto_express.modelo.cotizaciones.CitaCotizacion;
import Colcones_Persinas.proyecto_express.repository.almacen.PedidoTiendaRepository;
import Colcones_Persinas.proyecto_express.repository.cotizaciones.CitaCotizacionRepository;
import Colcones_Persinas.proyecto_express.servicio.chat.ChatAlmacenServicio;
import Colcones_Persinas.proyecto_express.servicio.instalaciones.CalendarioServicio;
import Colcones_Persinas.proyecto_express.servicio.tienda.TiendaServicio;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Une las COTIZACIONES con los PEDIDOS del almacén:
 *
 *  - GARANTÍA: cuando una cotización se marca "Garantía", el pedido del cliente en el almacén queda en
 *    "Garantía" (con la razón), sale en Instalaciones → Garantías para agendarla y se avisa en el chat
 *    del almacén. Si el cliente no tiene pedido en el sistema, se crea uno de garantía desde el formulario.
 *
 *  - VENDIDAS YA PASADAS: si el pedido de una cotización vendida se hizo con "+ Nuevo pedido" (y no con el
 *    recuadro verde), aquí se encuentra ese pedido (mismo celular o mismo nombre, hecho después de la visita)
 *    y se pegan, para que el recuadro verde ya no la muestre.
 */
@Service
public class GarantiaCotizacionServicio {

    /** Valor del desplegable cuando el cliente no tiene pedido en el sistema. */
    public static final String NUEVO = "nuevo";

    private final PedidoTiendaRepository pedidoRepository;
    private final CitaCotizacionRepository citaRepository;
    private final CalendarioServicio calendarioServicio;
    private final ChatAlmacenServicio chatAlmacen;

    public GarantiaCotizacionServicio(PedidoTiendaRepository pedidoRepository, CitaCotizacionRepository citaRepository,
                                      CalendarioServicio calendarioServicio, ChatAlmacenServicio chatAlmacen) {
        this.pedidoRepository = pedidoRepository;
        this.citaRepository = citaRepository;
        this.calendarioServicio = calendarioServicio;
        this.chatAlmacen = chatAlmacen;
    }

    /** Un pedido para escoger en el desplegable: "#385 · 22/09/2026 · CORTINA DE ONDA SERENA (En Bodega)". */
    public record PedidoCorto(int id, String texto) {}

    // ═══════════════════════════════════════════════════════════════
    // SUGERENCIAS: los pedidos del mismo cliente
    // ═══════════════════════════════════════════════════════════════

    /** Para cada cotización, los pedidos del almacén del mismo cliente (mismo celular o mismo nombre), el más nuevo primero. */
    public Map<Integer, List<PedidoCorto>> sugerencias(List<CitaCotizacion> citas) {
        Map<Integer, List<PedidoCorto>> r = new HashMap<>();
        if (citas == null || citas.isEmpty()) return r;
        List<PedidoTienda> pedidos = pedidosDeAlmacen();
        for (CitaCotizacion c : citas) {
            List<PedidoCorto> lista = new ArrayList<>();
            for (PedidoTienda p : pedidos) {
                if (mismoCliente(c, p)) lista.add(corto(p));
                if (lista.size() >= 8) break;
            }
            r.put(c.getId(), lista);
        }
        return r;
    }

    // ═══════════════════════════════════════════════════════════════
    // PASAR A GARANTÍA
    // ═══════════════════════════════════════════════════════════════

    /**
     * Decide a qué pedido va la garantía.
     * @param eleccion lo del desplegable: el número de un pedido o "nuevo"
     * @param numero   lo escrito a mano en "N° del pedido" (si se escribió, manda sobre el desplegable)
     * @return el número del pedido, o null si hay que CREAR un pedido de garantía (no tiene pedido en el sistema)
     * @throws IllegalArgumentException con el mensaje para la persona si algo no cuadra
     */
    public Integer pedidoParaGarantia(CitaCotizacion c, String eleccion, String numero) {
        String n = numero == null ? "" : numero.replaceAll("[^0-9]", "");
        if (!n.isEmpty()) return validarPedido(Integer.parseInt(n));
        String e = eleccion == null ? "" : eleccion.trim();
        if (NUEVO.equalsIgnoreCase(e)) return null;
        if (!e.isEmpty()) {
            try { return validarPedido(Integer.parseInt(e)); }
            catch (NumberFormatException ex) { throw new IllegalArgumentException("Escoge el pedido del cliente."); }
        }
        // No escogió: si ya estaba pegada a un pedido (ej. la vendida), es ese
        if (c.getPedidoId() != null) return validarPedido(c.getPedidoId());
        // ...o el que se escribió al agendar la visita de garantía
        if (c.getPedidoGarantia() != null) return validarPedido(c.getPedidoGarantia());
        // Si el cliente tiene un solo pedido, es ese; si no tiene ninguno, se crea; si tiene varios, que escoja
        List<PedidoCorto> s = sugerencias(List.of(c)).getOrDefault(c.getId(), List.of());
        if (s.size() == 1) return s.get(0).id();
        if (s.isEmpty()) return null;
        throw new IllegalArgumentException(c.getNombreCliente() + " tiene varios pedidos: escoge en cuál es la garantía.");
    }

    /** ¿Existe ese pedido en el almacén? (no cuenta los de la tienda virtual) */
    public boolean existePedidoAlmacen(int id) {
        return pedidoRepository.findById(id).filter(p -> !esDeLaTiendaVirtual(p)).isPresent();
    }

    private int validarPedido(int id) {
        PedidoTienda p = pedidoRepository.findById(id).orElse(null);
        if (p == null || esDeLaTiendaVirtual(p)) {
            throw new IllegalArgumentException("No existe el pedido #" + id + " en el almacén.");
        }
        return id;
    }

    /**
     * Pone el pedido en "Garantía" (como si lo hicieran desde Almacén → Pedidos): queda la razón con fecha,
     * la instalación pasa a Garantía en el calendario y se avisa en el chat del almacén.
     */
    public void ponerPedidoEnGarantia(int pedidoId, CitaCotizacion c, String razon, String usuario) {
        PedidoTienda p = pedidoRepository.findById(pedidoId).orElseThrow();
        String antes = p.getEstado();
        String motivo = "Desde cotizaciones" + (razon == null || razon.isBlank() ? "" : ": " + razon.trim());
        if (!CalendarioServicio.mismoEstado(antes, CalendarioServicio.PEDIDO_GARANTIA)) {
            p.setEstado(CalendarioServicio.PEDIDO_GARANTIA);
            pedidoRepository.save(p);
            calendarioServicio.sincronizarConPedido(pedidoId, antes, CalendarioServicio.PEDIDO_GARANTIA, motivo, usuario);
        }
        try {
            String texto = "🛠️ GARANTÍA desde cotizaciones · pedido #" + pedidoId + " · " + nz(p.getNombreCliente())
                    + (razon == null || razon.isBlank() ? "" : "\n" + razon.trim())
                    + "\n(Agéndala en Instalaciones → Garantías)";
            chatAlmacen.publicarAdjunto(usuario, texto, null, false, true);
        } catch (Exception ignorado) {
            // Si el chat falla, la garantía igual queda puesta
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // VENDIDAS QUE YA SE PASARON A PEDIDO (con "+ Nuevo pedido")
    // ═══════════════════════════════════════════════════════════════

    /**
     * Pega cada cotización VENDIDA sin pedido con el pedido del mismo cliente hecho desde el día de la visita
     * (el primero que no esté pegado a otra cotización). Devuelve cuántas pegó.
     */
    public int enlazarVendidasYaPasadas() {
        List<CitaCotizacion> pendientes = citaRepository.findByEstadoAndPedidoIdIsNullOrderByFechaAscHoraAsc(CitaCotizacion.VENDIDA);
        if (pendientes.isEmpty()) return 0;
        Set<Integer> usados = new HashSet<>();
        for (CitaCotizacion c : citaRepository.findByPedidoIdIsNotNull()) usados.add(c.getPedidoId());

        List<PedidoTienda> pedidos = new ArrayList<>(pedidosDeAlmacen());
        pedidos.sort(Comparator.comparingInt(PedidoTienda::getId));   // el más viejo primero
        int pegadas = 0;
        for (CitaCotizacion c : pendientes) {
            // Se busca desde un mes antes de la visita (por si al pedido le pusieron una fecha de inicio anterior)
            LocalDate desde = c.getFecha() == null ? null : c.getFecha().minusDays(30);
            for (PedidoTienda p : pedidos) {
                if (usados.contains(p.getId())) continue;
                if (desde != null && (p.getFechaPedido() == null || p.getFechaPedido().toLocalDate().isBefore(desde))) continue;
                if (!mismoCliente(c, p)) continue;
                c.setPedidoId(p.getId());
                citaRepository.save(c);
                usados.add(p.getId());
                pegadas++;
                break;
            }
        }
        return pegadas;
    }

    // ═══════════════════════════════════════════════════════════════
    // AYUDAS
    // ═══════════════════════════════════════════════════════════════

    private List<PedidoTienda> pedidosDeAlmacen() {
        List<PedidoTienda> r = new ArrayList<>();
        for (PedidoTienda p : pedidoRepository.findAllByOrderByFechaPedidoDescIdDesc()) {
            if (!esDeLaTiendaVirtual(p)) r.add(p);
        }
        r.sort((a, b) -> Integer.compare(b.getId(), a.getId()));
        return r;
    }

    private static boolean esDeLaTiendaVirtual(PedidoTienda p) {
        return p.getVendedor() != null && TiendaServicio.VENDEDOR_TIENDA.equalsIgnoreCase(p.getVendedor().trim());
    }

    /**
     * Mismo cliente:
     *  - el mismo celular (últimos 10 números), o
     *  - el mismo nombre (sin tildes ni mayúsculas), o
     *  - un nombre de 2 palabras o más que está completo dentro del otro
     *    ("Gloria Pérez" = "GLORIA PEREZ RUIZ"; un solo nombre como "david" NO basta, se necesita el celular).
     */
    static boolean mismoCliente(CitaCotizacion c, PedidoTienda p) {
        String cel1 = celular(c.getCelular()), cel2 = celular(p.getTelefono());
        if (cel1.length() >= 7 && cel1.equals(cel2)) return true;
        String n1 = nombre(c.getNombreCliente()), n2 = nombre(p.getNombreCliente());
        if (n1.length() >= 5 && n1.equals(n2)) return true;
        Set<String> a = palabras(n1), b = palabras(n2);
        Set<String> corto = a.size() <= b.size() ? a : b, largo = corto == a ? b : a;
        return corto.size() >= 2 && largo.containsAll(corto);
    }

    private static Set<String> palabras(String n) {
        Set<String> r = new HashSet<>();
        for (String w : n.split(" ")) if (w.length() >= 2 && !w.equals("de") && !w.equals("del") && !w.equals("la")) r.add(w);
        return r;
    }

    /**
     * "Ya se hizo el pedido": pega a mano la cotización (vendida o garantía) con el pedido que se escribe,
     * para que deje de salir en el recuadro de "por pasar a pedido".
     * @throws IllegalArgumentException con el mensaje para la persona
     */
    public void marcarYaPasada(int citaId, String numero, String usuario) {
        CitaCotizacion c = citaRepository.findById(citaId)
                .orElseThrow(() -> new IllegalArgumentException("Esa cotización ya no existe."));
        String n = numero == null ? "" : numero.replaceAll("[^0-9]", "");
        if (n.isEmpty()) throw new IllegalArgumentException("Escribe el número del pedido que se hizo para " + c.getNombreCliente() + ".");
        int pedidoId = validarPedido(Integer.parseInt(n));
        for (CitaCotizacion otra : citaRepository.findByPedidoIdIsNotNull()) {
            if (otra.getId() != c.getId() && otra.getPedidoId() == pedidoId && !otra.isGarantia() && !c.isGarantia()) {
                throw new IllegalArgumentException("El pedido #" + pedidoId + " ya es de la cotización de " + otra.getNombreCliente() + ".");
            }
        }
        c.setPedidoId(pedidoId);
        citaRepository.save(c);
        if (c.isGarantia()) ponerPedidoEnGarantia(pedidoId, c, c.getMotivoEstado(), usuario);
    }

    private static String celular(String s) {
        if (s == null) return "";
        String d = s.replaceAll("[^0-9]", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    private static String nombre(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    private static PedidoCorto corto(PedidoTienda p) {
        StringBuilder t = new StringBuilder("#").append(p.getId());
        if (p.getFechaPedido() != null) {
            t.append(" · ").append(String.format("%02d/%02d/%d", p.getFechaPedido().getDayOfMonth(),
                    p.getFechaPedido().getMonthValue(), p.getFechaPedido().getYear()));
        }
        String prod = "";
        if (p.getDetalles() != null) {
            for (DetallePedidoTienda d : p.getDetalles()) {
                if (d.getProducto() != null && !d.getProducto().isBlank()) { prod = d.getProducto().trim(); break; }
            }
        }
        if (!prod.isEmpty()) t.append(" · ").append(prod.length() > 40 ? prod.substring(0, 40) + "…" : prod);
        if (p.getEstado() != null && !p.getEstado().isBlank()) t.append(" (").append(p.getEstado()).append(")");
        return new PedidoCorto(p.getId(), t.toString());
    }

    private static String nz(String s) { return s == null ? "" : s.trim(); }
}
