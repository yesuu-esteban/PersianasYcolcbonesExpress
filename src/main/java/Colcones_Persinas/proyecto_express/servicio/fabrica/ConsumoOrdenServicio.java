package Colcones_Persinas.proyecto_express.servicio.fabrica;

import Colcones_Persinas.proyecto_express.modelo.fabrica.Insumo;
import Colcones_Persinas.proyecto_express.modelo.fabrica.MaterialUsado;
import Colcones_Persinas.proyecto_express.modelo.fabrica.Pedido;
import Colcones_Persinas.proyecto_express.modelo.fabrica.PiezaInsumo;
import Colcones_Persinas.proyecto_express.modelo.fabrica.RetazoTela;
import Colcones_Persinas.proyecto_express.modelo.fabrica.RolloTela;
import Colcones_Persinas.proyecto_express.repository.fabrica.InsumoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.PiezaInsumoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.RetazoTelaRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.RolloTelaRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cuadro "📦 Lo que se gastó y lo que queda" de la impresión de TODA la orden
 * (templates/fabrica/imprimir_orden.html).
 *
 * Junta lo que se descontó del inventario para todos los productos de la orden, material por
 * material (cada tela, tubo, perfil, cadenilla, mecanismo, soporte…), y dice:
 *   · cuánto se gastó en este pedido (sumando todos los productos),
 *   · de qué pieza / rollo salió y cómo quedó esa pieza ("tenía 3.00 m → quedan 1.80 m"),
 *   · cuánto queda HOY en el inventario de ese material (todas las piezas juntas).
 *
 * Solo lee: no cambia nada del inventario.
 */
@Service
public class ConsumoOrdenServicio {

    private static final Pattern ROLLO = Pattern.compile("^Rollo (.+?) ([0-9]+(?:[.,][0-9]+)?)m \\(#(\\d+)");
    private static final Pattern RETAZO = Pattern.compile("^Retazo (.+?) \\(#(\\d+)\\)");
    private static final Pattern NUMERO_PIEZA = Pattern.compile("\\(#(\\d+)");

    private final InsumoRepository insumoRepository;
    private final PiezaInsumoRepository piezaInsumoRepository;
    private final RolloTelaRepository rolloTelaRepository;
    private final RetazoTelaRepository retazoTelaRepository;

    public ConsumoOrdenServicio(InsumoRepository insumoRepository,
                                PiezaInsumoRepository piezaInsumoRepository,
                                RolloTelaRepository rolloTelaRepository,
                                RetazoTelaRepository retazoTelaRepository) {
        this.insumoRepository = insumoRepository;
        this.piezaInsumoRepository = piezaInsumoRepository;
        this.rolloTelaRepository = rolloTelaRepository;
        this.retazoTelaRepository = retazoTelaRepository;
    }

    /**
     * @param items        los productos de la orden, en el orden en que salen impresos
     * @param historiales  lo que descontó cada producto (mismo orden que items)
     * @return una fila por material: material, unidad, gastado (texto), detalle (lista de textos),
     *         queda (texto), seAcabo (boolean), noDescuenta (boolean)
     */
    public List<Map<String, Object>> armar(List<Pedido> items, List<List<MaterialUsado>> historiales) {
        List<Insumo> insumos = insumoRepository.findAll();
        List<PiezaInsumo> piezas = piezaInsumoRepository.findAll();
        List<RolloTela> rollos = rolloTelaRepository.findAll();
        List<RetazoTela> retazos = retazoTelaRepository.findAll();

        Map<String, Fila> filas = new LinkedHashMap<>();
        for (int i = 0; i < items.size() && i < historiales.size(); i++) {
            String producto = "Prod. " + (i + 1);   // el mismo número de la columna "#" de la orden
            List<MaterialUsado> historial = historiales.get(i);
            if (historial == null) continue;
            for (MaterialUsado m : historial) {
                agregar(filas, m, producto, insumos, piezas, rollos, retazos);
            }
        }

        List<Map<String, Object>> salida = new ArrayList<>();
        for (Fila f : filas.values()) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("material", f.material);
            r.put("gastado", f.noDescuenta ? "—" : texto(f.gastado, f.unidad));
            r.put("detalle", f.detalle);
            r.put("queda", f.queda);
            r.put("seAcabo", f.seAcabo);
            r.put("noDescuenta", f.noDescuenta);
            salida.add(r);
        }
        return salida;
    }

    // ─────────────────────────────────────────────────────────────────

    private void agregar(Map<String, Fila> filas, MaterialUsado m, String producto, List<Insumo> insumos,
                         List<PiezaInsumo> piezas, List<RolloTela> rollos, List<RetazoTela> retazos) {
        String tipo = m.getTipoMaterial() != null ? m.getTipoMaterial() : "";
        String fuente = m.getFuenteDescripcion() != null ? m.getFuenteDescripcion() : "";

        // ── Extra escrito a mano: no se descontó nada del inventario ──
        if ("EXTRA".equals(tipo)) {
            String nombre = antesDe(fuente, " [", " (", " — ", " · ");
            Fila f = filas.computeIfAbsent("EXTRA|" + nombre.toLowerCase(Locale.ROOT),
                    k -> new Fila(nombre.isEmpty() ? "Insumo adicional" : nombre, "und."));
            f.noDescuenta = true;
            f.queda = "No se descuenta del inventario";
            f.detalle.add(producto + ": agregado a mano");
            return;
        }

        // ── Tela de rollo ──
        Matcher mr = ROLLO.matcher(fuente);
        if ("TELA".equals(tipo) || (m.getRolloTelaId() != null && mr.find())) {
            mr.reset();
            String color = "";
            double ancho = 0;
            if (mr.find()) {
                color = mr.group(1).trim();
                ancho = numero(mr.group(2));
            }
            final String c = color;
            final double a = ancho;
            String clave = "TELA|" + c.toLowerCase(Locale.ROOT) + "|" + a;
            Fila f = filas.computeIfAbsent(clave, k -> new Fila(
                    "Tela " + (c.isEmpty() ? "" : c + " ") + (a > 0 ? "· rollo de " + num2(a) + " m de ancho" : ""), "m"));
            f.gastado += m.getMetrosUsados();
            f.detalle.add(producto + ": " + num2(m.getMetrosUsados()) + " m del rollo " + pieza(fuente) + cambio(fuente, m));
            // Lo que queda hoy: todos los rollos de ese color y ancho
            double total = 0;
            int cuantos = 0;
            for (RolloTela r : rollos) {
                if (r.getColor() != null && r.getColor().trim().equalsIgnoreCase(c)
                        && Math.abs(n(r.getAncho()) - a) < 0.001) {
                    total += n(r.getLargoRestante());
                    cuantos++;
                }
            }
            f.queda = cuantos == 0 ? "No queda ningún rollo"
                    : cuantos + (cuantos == 1 ? " rollo" : " rollos") + " · " + num2(total) + " m en total";
            f.seAcabo = cuantos == 0;
            return;
        }

        // ── Retazo de tela ──
        if ("RETAZO".equals(tipo)) {
            Matcher mt = RETAZO.matcher(fuente);
            String color = mt.find() ? mt.group(1).trim() : "";
            Fila f = filas.computeIfAbsent("RETAZO|" + color.toLowerCase(Locale.ROOT),
                    k -> new Fila("Retazo " + color, "m²"));
            double m2 = m.getMetrosCuadrados() != null ? m.getMetrosCuadrados() : 0;
            f.gastado += m2;
            f.detalle.add(producto + ": retazo " + pieza(fuente) + cambio(fuente));
            int cuantos = 0;
            for (RetazoTela r : retazos) {
                if (r.getColor() != null && r.getColor().trim().equalsIgnoreCase(color)) cuantos++;
            }
            f.queda = cuantos == 0 ? "No quedan retazos de ese color"
                    : cuantos + (cuantos == 1 ? " retazo" : " retazos") + " de ese color";
            f.seAcabo = false;   // que no haya retazos no es que se acabó la tela
            return;
        }

        // ── Insumos (tubo, perfil, cadenilla, cabezal, riel, mecanismo, soportes…) ──
        Insumo insumo = buscarInsumo(insumos, tipo);
        boolean porMetro = m.getPiezaInsumoId() != null;
        String unidad = porMetro ? "m" : "und.";
        String nombre = insumo != null ? insumo.getNombre() : antesDe(fuente, " (", " · ", " — ", " [");
        if (nombre.isEmpty()) nombre = tipo.replace('_', ' ');
        final String nombreFinal = nombre;
        String clave = (insumo != null ? "INS|" + insumo.getId() : "NOM|" + nombre.toLowerCase(Locale.ROOT)) + "|" + unidad;
        Fila f = filas.computeIfAbsent(clave, k -> new Fila(nombreFinal, unidad));
        f.gastado += m.getMetrosUsados();
        if (porMetro) {
            f.detalle.add(producto + ": " + num2(m.getMetrosUsados()) + " m de la pieza " + pieza(fuente) + cambio(fuente, m));
        } else {
            f.detalle.add(producto + ": " + entero(m.getMetrosUsados()) + " und." + cambio(fuente));
        }

        if (insumo == null) {
            f.queda = "—";
            return;
        }
        if (porMetro) {
            double total = 0;
            int cuantas = 0;
            for (PiezaInsumo p : piezas) {
                if (p.getInsumo() != null && Objects.equals(p.getInsumo().getId(), insumo.getId())) {
                    total += n(p.getLargoRestante());
                    cuantas++;
                }
            }
            f.queda = cuantas == 0 ? "No queda ninguna pieza"
                    : cuantas + (cuantas == 1 ? " pieza" : " piezas") + " · " + num2(total) + " m en total";
            f.seAcabo = cuantas == 0;
        } else {
            int stock = insumo.getStockUnidades() != null ? insumo.getStockUnidades() : 0;
            f.queda = stock + " und.";
            f.seAcabo = stock <= 0;
        }
    }

    /** El insumo cuyo nombre en mayúsculas y con "_" es el tipo del registro ("TUBO_R16" → "Tubo R16"). */
    private static Insumo buscarInsumo(List<Insumo> insumos, String tipo) {
        if (tipo == null || tipo.isEmpty()) return null;
        for (Insumo i : insumos) {
            if (i.getNombre() != null && i.getNombre().toUpperCase().replace(" ", "_").equals(tipo)) return i;
        }
        return null;
    }

    /** "(#12)" de la descripción → "#12". */
    private static String pieza(String fuente) {
        Matcher m = NUMERO_PIEZA.matcher(fuente);
        return m.find() ? "#" + m.group(1) : "";
    }

    /** Lo que va después de " · ": "tenía 3.00 m → quedan 1.80 m", "había 10 → quedan 8"… */
    private static String cambio(String fuente) {
        int i = fuente.indexOf(" · ");
        if (i < 0) return "";
        String c = fuente.substring(i + 3).trim();
        // Las marcas internas no van en la hoja
        c = c.replace(InventarioServicio.MARCA_EXTRA, "").trim();
        return c.isEmpty() ? "" : " (" + c + ")";
    }

    /** Como cambio(fuente), y si la descripción no lo dice (ventas directas), con lo que quedó guardado. */
    private static String cambio(String fuente, MaterialUsado m) {
        String c = cambio(fuente);
        if (!c.isEmpty()) return c;
        return m.getMetrosSobrantes() > 0.0001 ? " (quedan " + num2(m.getMetrosSobrantes()) + " m)" : " (se gastó completa)";
    }

    /** El texto hasta el primero de los separadores que aparezca. */
    private static String antesDe(String s, String... separadores) {
        int corte = s.length();
        for (String sep : separadores) {
            int i = s.indexOf(sep);
            if (i >= 0 && i < corte) corte = i;
        }
        return s.substring(0, corte).trim();
    }

    private static String texto(double valor, String unidad) {
        return "und.".equals(unidad) ? entero(valor) + " und." : num2(valor) + " " + unidad;
    }

    private static String entero(double v) {
        return Math.abs(v - Math.rint(v)) < 0.001 ? String.valueOf((long) Math.rint(v)) : num2(v);
    }

    private static String num2(double v) {
        return String.format(Locale.US, "%.2f", v);
    }

    private static double numero(String s) {
        try { return Double.parseDouble(s.replace(',', '.')); } catch (Exception e) { return 0; }
    }

    private static double n(Object valor) {
        return valor == null ? 0.0 : ((Number) valor).doubleValue();
    }

    /** Una fila del cuadro (un material). */
    private static final class Fila {
        final String material;
        final String unidad;
        double gastado;
        final List<String> detalle = new ArrayList<>();
        String queda = "—";
        boolean seAcabo;
        boolean noDescuenta;

        Fila(String material, String unidad) {
            this.material = material;
            this.unidad = unidad;
        }
    }
}