package Colcones_Persinas.proyecto_express.servicio.fabrica;

import Colcones_Persinas.proyecto_express.modelo.fabrica.Insumo;
import Colcones_Persinas.proyecto_express.modelo.fabrica.PrecioVentaEstandar;
import Colcones_Persinas.proyecto_express.repository.fabrica.InsumoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.PrecioVentaEstandarRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Precios de venta estándar de Fábrica. Se pueden cambiar a mano (en la pantalla
 * "Precios de venta" o al hacer una venta directa) y el valor nuevo queda guardado.
 *
 *  - Persiana blackout (todo incluido): un valor por m² según el ancho del rollo,
 *    uno SIN cabezal y otro CON cabezal (si el de con cabezal está vacío, se usa el de sin cabezal).
 *  - Solo tela: otro valor por m², también según el ancho del rollo.
 *  - Insumos en venta directa: un valor por unidad (o por metro si se vende por medida).
 *    La lista de insumos es la misma del inventario: si un insumo se borra del
 *    inventario, su precio de venta también se borra.
 *
 *  - Cada precio tiene además su PRECIO MAYORISTA (clave con "MAY_" adelante). Si el mayorista
 *    está vacío, se usa el precio normal.
 *
 * OJO: esto es el precio de VENTA. El costo de FABRICACIÓN es otra cosa y está en
 * "Precios" (/inventario/precios).
 */
@Service
public class PrecioVentaServicio {

    /** Anchos comerciales de rollo, en orden. */
    public static final double[] ANCHOS = {1.83, 2.50, 3.00};

    /** Los valores que tenía el programa fijos antes de que se pudieran cambiar. */
    private static final double[] PERSIANA_POR_DEFECTO = {51200.0, 53800.0, 74250.0};

    private final PrecioVentaEstandarRepository repositorio;
    private final InsumoRepository insumoRepository;

    public PrecioVentaServicio(PrecioVentaEstandarRepository repositorio, InsumoRepository insumoRepository) {
        this.repositorio = repositorio;
        this.insumoRepository = insumoRepository;
    }

    // ─── Claves ─────────────────────────────────────────────────────────────

    /** Ancho de rollo que necesita un corte de este alto (igual que en las persianas). */
    public static double anchoComercialPara(double alto) {
        if (alto <= 1.83 + 0.0001) return 1.83;
        if (alto <= 2.50 + 0.0001) return 2.50;
        return 3.00;
    }

    private static String codigoAncho(double ancho) {
        return String.format(Locale.ROOT, "%.2f", anchoComercialPara(ancho));
    }

    public static String clavePersiana(double anchoComercial) { return "PERSIANA_" + codigoAncho(anchoComercial); }
    public static String clavePersianaCabezal(double anchoComercial) { return "PERSIANA_CAB_" + codigoAncho(anchoComercial); }
    public static String clavePersiana(double anchoComercial, boolean conCabezal) {
        return conCabezal ? clavePersianaCabezal(anchoComercial) : clavePersiana(anchoComercial);
    }
    public static String claveTela(double anchoComercial)     { return "TELA_" + codigoAncho(anchoComercial); }
    public static String claveInsumo(int insumoId)            { return "INSUMO_" + insumoId; }

    /** Precio mayorista de cualquier clave: "TELA_2.50" → "MAY_TELA_2.50". */
    public static final String PREFIJO_MAYORISTA = "MAY_";
    public static String claveMayorista(String clave) { return PREFIJO_MAYORISTA + clave; }
    public static String clave(String clave, boolean mayorista) { return mayorista ? claveMayorista(clave) : clave; }
    public static boolean esMayorista(String clave) { return clave != null && clave.startsWith(PREFIJO_MAYORISTA); }
    /** "MAY_TELA_2.50" → "TELA_2.50" (la clave del precio normal). */
    public static String claveNormal(String clave) {
        return esMayorista(clave) ? clave.substring(PREFIJO_MAYORISTA.length()) : clave;
    }

    /** "INSUMO_12" o "MAY_INSUMO_12" → 12; cualquier otra clave → null. */
    public static Integer idInsumoDe(String clave) {
        clave = claveNormal(clave);
        if (clave == null || !clave.startsWith("INSUMO_")) return null;
        try {
            return Integer.parseInt(clave.substring(7));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static String nombrePersiana(double ancho) { return "Persiana blackout · rollo " + codigoAncho(ancho) + " m (por m²)"; }
    public static String nombrePersiana(double ancho, boolean conCabezal) {
        return "Persiana blackout " + (conCabezal ? "CON" : "SIN") + " cabezal · rollo " + codigoAncho(ancho) + " m (por m²)";
    }
    /** Nombre para guardar junto al precio: el normal, o el mismo con "· mayorista". */
    public static String nombre(String nombreNormal, boolean mayorista) {
        return mayorista ? nombreNormal + " · mayorista" : nombreNormal;
    }
    public static String nombreTela(double ancho)     { return "Solo tela · rollo " + codigoAncho(ancho) + " m (por m²)"; }

    /** Riel de onda serena: con polea (cordón) o con bastón. Precio por metro de ancho. */
    public static final String CLAVE_RIEL_POLEA = "RIEL_POLEA";
    public static final String CLAVE_RIEL_BASTON = "RIEL_BASTON";
    public static String claveRiel(boolean conPolea) { return conPolea ? CLAVE_RIEL_POLEA : CLAVE_RIEL_BASTON; }
    public static String nombreRiel(boolean conPolea) {
        return conPolea ? "Riel con polea (por metro de ancho)" : "Riel con bastón (por metro de ancho)";
    }

    // ─── Lectura ────────────────────────────────────────────────────────────

    /** El valor guardado; si nunca se guardó: el de siempre para persianas, null para lo demás. */
    public Double valor(String clave) {
        return repositorio.findByClave(clave)
                .map(PrecioVentaEstandar::getValor)
                .orElseGet(() -> porDefecto(clave));
    }

    private static Double porDefecto(String clave) {
        for (int i = 0; i < ANCHOS.length; i++) {
            if (clavePersiana(ANCHOS[i]).equals(clave)) return PERSIANA_POR_DEFECTO[i];
        }
        return null;
    }

    /**
     * El precio que de verdad se usa para una clave, con sus respaldos:
     *  - Mayorista vacío → el precio normal.
     *  - Persiana CON cabezal vacía → la de SIN cabezal (de la misma lista).
     * null = no hay ningún precio puesto.
     */
    public Double valorEfectivo(String clave) {
        if (clave == null) return null;
        Double v = valor(clave);
        if (v != null) return v;
        if (esMayorista(clave)) return valorEfectivo(claveNormal(clave));
        if (clave.startsWith("PERSIANA_CAB_")) return valorEfectivo("PERSIANA_" + clave.substring("PERSIANA_CAB_".length()));
        return null;
    }

    /** Valor del m² de persiana SIN cabezal, precio normal (nunca null). */
    public double precioPersianaM2(double anchoComercial) {
        return precioPersianaM2(anchoComercial, false, false);
    }

    /** Valor del m² de persiana según el ancho del rollo, si lleva cabezal y si es precio mayorista (nunca null). */
    public double precioPersianaM2(double anchoComercial, boolean conCabezal, boolean mayorista) {
        Double v = valorEfectivo(clave(clavePersiana(anchoComercial, conCabezal), mayorista));
        return v != null ? v : 0.0;
    }

    /** Valor por metro de ancho del riel (con polea o con bastón), normal o mayorista. null = sin precio. */
    public Double precioRielMetro(boolean conPolea, boolean mayorista) {
        Double v = valorEfectivo(clave(claveRiel(conPolea), mayorista));
        return v != null && v > 0 ? v : null;
    }

    /**
     * Borra el precio de venta de los insumos que ya no existen en el inventario.
     * Se llama cada vez que se muestran los precios, así un insumo borrado no
     * deja su precio "huérfano". Devuelve cuántos borró.
     */
    @Transactional
    public int limpiarInsumosBorrados() {
        Set<Integer> existentes = new HashSet<>();
        for (Insumo i : insumoRepository.findAll()) existentes.add(i.getId());
        int borrados = 0;
        for (PrecioVentaEstandar p : repositorio.findAllByOrderByClaveAsc()) {
            Integer id = idInsumoDe(p.getClave());
            if (id != null && !existentes.contains(id)) {
                repositorio.delete(p);
                borrados++;
            }
        }
        return borrados;
    }

    /** Todos los precios (clave → valor) para la pantalla; incluye los de persiana aunque no se hayan guardado. */
    public Map<String, Double> mapa() {
        limpiarInsumosBorrados();
        Map<String, Double> m = new LinkedHashMap<>();
        for (double a : ANCHOS) {
            m.put(clavePersiana(a), precioPersianaM2(a));
            m.put(claveTela(a), null);
        }
        for (PrecioVentaEstandar p : repositorio.findAllByOrderByClaveAsc()) {
            m.put(p.getClave(), p.getValor());
        }
        return m;
    }

    public List<PrecioVentaEstandar> guardados() {
        return repositorio.findAllByOrderByClaveAsc();
    }

    // ─── Escritura ──────────────────────────────────────────────────────────

    /**
     * Guarda el valor como nuevo estándar. No hace nada si el valor es vacío,
     * negativo o igual al que ya estaba. Devuelve true si cambió algo.
     */
    @Transactional
    public boolean guardar(String clave, String nombre, Double valor, String usuario) {
        if (clave == null || clave.isBlank() || valor == null || valor < 0 || valor.isNaN()) return false;
        // Solo insumos que existan en el inventario
        Integer idInsumo = idInsumoDe(clave);
        if (claveNormal(clave).startsWith("INSUMO_") && (idInsumo == null || insumoRepository.findById(idInsumo).isEmpty())) return false;
        double redondeado = Math.round(valor * 100.0) / 100.0;
        // Se compara con el precio que se está usando de verdad (para un mayorista o una persiana con
        // cabezal sin precio propio, el de respaldo): si es el mismo, no se guarda nada.
        Double actual = valorEfectivo(clave);
        PrecioVentaEstandar p = repositorio.findByClave(clave).orElse(null);
        if (p != null && actual != null && Math.abs(actual - redondeado) < 0.005) return false;
        if (p == null) {
            if (actual != null && Math.abs(actual - redondeado) < 0.005) return false;
            p = new PrecioVentaEstandar();
            p.setClave(clave);
        }
        if (nombre != null && !nombre.isBlank()) p.setNombre(nombre.trim());
        p.setValor(redondeado);
        p.setActualizadoPor(usuario);
        repositorio.save(p);
        return true;
    }
}