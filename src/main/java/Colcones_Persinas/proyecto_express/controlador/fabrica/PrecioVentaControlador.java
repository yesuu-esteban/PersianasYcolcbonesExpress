package Colcones_Persinas.proyecto_express.controlador.fabrica;

import Colcones_Persinas.proyecto_express.modelo.fabrica.Insumo;
import Colcones_Persinas.proyecto_express.repository.fabrica.InsumoRepository;
import Colcones_Persinas.proyecto_express.servicio.fabrica.PrecioVentaServicio;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pantalla "Precios de venta" de Fábrica (/inventario/precios-venta):
 *  - Persiana blackout (todo incluido): valor del m² por ancho de rollo, sin cabezal y con cabezal.
 *  - Solo tela: valor del m² por ancho de rollo.
 *  - Insumos en venta directa: valor por unidad o por metro. Son los mismos insumos
 *    del inventario (si se borra uno del inventario, su precio desaparece).
 * Cada fila tiene su precio NORMAL y su precio MAYORISTA (vacío = igual al normal).
 * Lo que se guarda aquí es lo que sale escrito por defecto en las ventas.
 * El costo de FABRICACIÓN está aparte, en "Precios" (/inventario/precios).
 */
@Controller
@RequestMapping("/inventario/precios-venta")
public class PrecioVentaControlador {

    private final PrecioVentaServicio precioVentaServicio;
    private final InsumoRepository insumoRepository;

    public PrecioVentaControlador(PrecioVentaServicio precioVentaServicio, InsumoRepository insumoRepository) {
        this.precioVentaServicio = precioVentaServicio;
        this.insumoRepository = insumoRepository;
    }

    /** Una fila de la pantalla: precio normal y precio mayorista. */
    public static class Fila {
        private final String clave;
        private final String nombre;
        private final Double valor;
        private final String ayudaNormal;
        private final Double valorMayorista;
        private final String ayudaMayorista;

        public Fila(String clave, String nombre, Double valor, String ayudaNormal,
                    Double valorMayorista, String ayudaMayorista) {
            this.clave = clave;
            this.nombre = nombre;
            this.valor = valor;
            this.ayudaNormal = ayudaNormal;
            this.valorMayorista = valorMayorista;
            this.ayudaMayorista = ayudaMayorista;
        }

        public String getClave() { return clave; }
        public String getClaveMayorista() { return PrecioVentaServicio.claveMayorista(clave); }
        public String getNombre() { return nombre; }
        public Double getValor() { return valor; }
        /** Lo que se ve dentro de la casilla vacía del precio normal. */
        public String getAyudaNormal() { return ayudaNormal; }
        public Double getValorMayorista() { return valorMayorista; }
        /** Lo que se ve dentro de la casilla vacía del mayorista (qué precio se usa entonces). */
        public String getAyudaMayorista() { return ayudaMayorista; }
    }

    /** Arma la fila: si el mayorista está vacío se usa el normal (o el de respaldo). */
    private Fila fila(String clave, String nombre, String ayudaNormalVacio) {
        Double normal = precioVentaServicio.valor(clave);
        Double may = precioVentaServicio.valor(PrecioVentaServicio.claveMayorista(clave));
        Double efectivo = precioVentaServicio.valorEfectivo(clave);
        String ayudaMay = efectivo != null ? "Igual al normal (" + plata(efectivo) + ")" : "Igual al normal";
        return new Fila(clave, nombre, normal, ayudaNormalVacio, may, ayudaMay);
    }

    private static String plata(double v) {
        return "$" + String.format(java.util.Locale.of("es", "CO"), "%,.0f", v);
    }

    @GetMapping
    public String ver(Model model) {
        // Los insumos salen del inventario; si alguno se borró, su precio se borra aquí
        precioVentaServicio.limpiarInsumosBorrados();
        List<Fila> persianas = new ArrayList<>();
        List<Fila> telas = new ArrayList<>();
        for (double a : PrecioVentaServicio.ANCHOS) {
            String cp = PrecioVentaServicio.clavePersiana(a);
            persianas.add(fila(cp, PrecioVentaServicio.nombrePersiana(a, false), "Sin precio"));
            String cc = PrecioVentaServicio.clavePersianaCabezal(a);
            Double sinCabezal = precioVentaServicio.valorEfectivo(cp);
            persianas.add(fila(cc, PrecioVentaServicio.nombrePersiana(a, true),
                    sinCabezal != null ? "Igual que sin cabezal (" + plata(sinCabezal) + ")" : "Igual que sin cabezal"));
            String ct = PrecioVentaServicio.claveTela(a);
            telas.add(fila(ct, PrecioVentaServicio.nombreTela(a), "Sin precio"));
        }
        List<Fila> insumos = new ArrayList<>();
        for (Insumo i : insumoRepository.findAllByOrderByNombreAsc()) {
            String c = PrecioVentaServicio.claveInsumo(i.getId());
            insumos.add(fila(c, nombreInsumo(i), "—"));
        }
        List<Fila> rieles = new ArrayList<>();
        for (boolean conPolea : new boolean[]{true, false}) {
            String cr = PrecioVentaServicio.claveRiel(conPolea);
            rieles.add(fila(cr, PrecioVentaServicio.nombreRiel(conPolea), "Sin precio"));
        }
        model.addAttribute("rieles", rieles);
        model.addAttribute("persianas", persianas);
        model.addAttribute("telas", telas);
        model.addAttribute("insumos", insumos);
        return "fabrica/precios_venta";
    }

    /**
     * Lista de insumos del inventario (nombre y si se mide en metros).
     * La usa la pantalla "Precios fabricación" para ofrecer los que todavía no tienen precio.
     */
    @GetMapping("/insumos-inventario")
    @ResponseBody
    public List<Map<String, Object>> insumosInventario() {
        List<Map<String, Object>> lista = new ArrayList<>();
        for (Insumo i : insumoRepository.findAllByOrderByNombreAsc()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("nombre", i.getNombre());
            m.put("tieneMedida", Boolean.TRUE.equals(i.getTieneMedida()));
            lista.add(m);
        }
        return lista;
    }

    /** Recibe "precio[CLAVE]" de cada fila y guarda solo los que cambiaron. */
    @PostMapping("/guardar")
    public String guardar(@RequestParam Map<String, String> params, RedirectAttributes ra) {
        String usuario = usuarioActual();
        int cambiados = 0;
        for (Map.Entry<String, String> e : params.entrySet()) {
            String k = e.getKey();
            if (!k.startsWith("precio[") || !k.endsWith("]")) continue;
            String clave = k.substring(7, k.length() - 1);
            if (!clave.matches("(MAY_)?((PERSIANA(_CAB)?|TELA)_\\d\\.\\d\\d|INSUMO_\\d+|RIEL_(POLEA|BASTON))")) continue;
            Double valor = leer(e.getValue());
            if (valor == null) continue;
            if (precioVentaServicio.guardar(clave, nombreDe(clave), valor, usuario)) cambiados++;
        }
        ra.addFlashAttribute("mensaje", cambiados > 0
                ? "Se guardaron " + cambiados + " precio(s). Desde ya salen así en las ventas nuevas."
                : "No cambió ningún precio.");
        return "redirect:/inventario/precios-venta";
    }

    private String nombreDe(String clave) {
        boolean mayorista = PrecioVentaServicio.esMayorista(clave);
        return PrecioVentaServicio.nombre(nombreNormalDe(PrecioVentaServicio.claveNormal(clave)), mayorista);
    }

    private String nombreNormalDe(String clave) {
        if (clave.startsWith("PERSIANA_CAB_")) return PrecioVentaServicio.nombrePersiana(Double.parseDouble(clave.substring(13)), true);
        if (clave.startsWith("PERSIANA_")) return PrecioVentaServicio.nombrePersiana(Double.parseDouble(clave.substring(9)), false);
        if (clave.startsWith("TELA_")) return PrecioVentaServicio.nombreTela(Double.parseDouble(clave.substring(5)));
        if (clave.startsWith("RIEL_")) return PrecioVentaServicio.nombreRiel(PrecioVentaServicio.CLAVE_RIEL_POLEA.equals(clave));
        try {
            int id = Integer.parseInt(clave.substring(7));
            return insumoRepository.findById(id).map(this::nombreInsumo).orElse(clave);
        } catch (NumberFormatException e) {
            return clave;
        }
    }

    private String nombreInsumo(Insumo i) {
        return i.getNombre() + (Boolean.TRUE.equals(i.getTieneMedida()) ? " (por metro)" : " (por unidad)");
    }

    private static Double leer(String texto) {
        if (texto == null) return null;
        String t = texto.replace("$", "").replace(" ", "").trim();
        if (t.isEmpty()) return null;
        if (t.contains(",") && !t.contains(".")) t = t.replace(',', '.');
        try { return Double.parseDouble(t); } catch (NumberFormatException e) { return null; }
    }

    private String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "";
    }
}