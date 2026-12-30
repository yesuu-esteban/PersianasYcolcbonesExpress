package Colcones_Persinas.proyecto_express.servicio.fabrica;

import Colcones_Persinas.proyecto_express.modelo.fabrica.MaterialUsado;
import Colcones_Persinas.proyecto_express.modelo.fabrica.OrdenPedido;
import Colcones_Persinas.proyecto_express.modelo.fabrica.Pedido;
import Colcones_Persinas.proyecto_express.modelo.fabrica.VentaDirectaLinea;
import Colcones_Persinas.proyecto_express.repository.fabrica.OrdenPedidoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.PedidoOrdenRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.PedidoRepository;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ORDEN = todo lo que se guardó junto en un solo pedido para el mismo cliente
 * (persianas, rieles de onda serena y venta directa). Todos llevan el mismo Pedido.ordenId.
 *
 *  - Arma las tarjetas de la lista de pedidos (una por orden, con su resumen).
 *  - Arma el "Resumen de cortes de toda la orden" para la impresión única:
 *    todas las telas, tuberías, perfilerías, cadenillas, rieles… juntas, agrupadas por material.
 *  - Arma las filas de la ORDEN DE PEDIDO impresa (como la hoja de papel: tipo, ancho, alto, color,
 *    mando, rollo, corte de tela, tubería, perfil, insumos adicionales y valor).
 *  - Los datos de toda la orden (teléfono, precio mayorista, descuento) están en OrdenPedido.
 *
 * Los pedidos viejos (sin ordenId) son cada uno su propia orden.
 */
@Service
public class OrdenServicio {

    private final PedidoOrdenRepository pedidoOrdenRepository;
    private final PedidoRepository pedidoRepository;
    private final OrdenPedidoRepository ordenPedidoRepository;

    public OrdenServicio(PedidoOrdenRepository pedidoOrdenRepository, PedidoRepository pedidoRepository,
                         OrdenPedidoRepository ordenPedidoRepository) {
        this.pedidoOrdenRepository = pedidoOrdenRepository;
        this.pedidoRepository = pedidoRepository;
        this.ordenPedidoRepository = ordenPedidoRepository;
    }

    /** Teléfono, precio mayorista y descuento de la orden. null = pedido viejo (sin esos datos). */
    public OrdenPedido datosDe(int ordenId) {
        return ordenPedidoRepository.findById(ordenId).orElse(null);
    }

    /** ¿Este producto se vendió a precio mayorista? (según su orden) */
    public boolean esMayorista(Pedido p) {
        OrdenPedido d = datosDe(p.getOrdenClave());
        return d != null && d.isEsMayorista();
    }

    /** Pone a cada tarjeta de la lista sus datos de orden (descuento, mayorista, teléfono). */
    public void ponerDatos(Collection<OrdenVista> ordenes) {
        List<Integer> ids = new ArrayList<>();
        for (OrdenVista o : ordenes) ids.add(o.getNumero());
        if (ids.isEmpty()) return;
        Map<Integer, OrdenPedido> m = new HashMap<>();
        for (OrdenPedido d : ordenPedidoRepository.findAllById(ids)) m.put(d.getId(), d);
        for (OrdenVista o : ordenes) o.setDatos(m.get(o.getNumero()));
    }

    /** Guarda (o cambia) los datos de la orden. */
    public OrdenPedido guardarDatos(OrdenPedido d) {
        return ordenPedidoRepository.save(d);
    }

    /** Borra los datos de la orden (cuando se elimina la orden completa). */
    public void borrarDatos(int ordenId) {
        if (ordenPedidoRepository.existsById(ordenId)) ordenPedidoRepository.deleteById(ordenId);
    }

    /** Los productos de la orden, en el orden en que se crearon. */
    /**
     * Número CONSECUTIVO para un pedido nuevo: el siguiente al más alto que ya existe (953 → 954 → 955…),
     * sin importar cuántos productos tenga cada pedido. Antes el número era el id del primer producto
     * y por eso saltaba (un pedido de 4 persianas se "comía" 4 números).
     * @param idsNuevos los ids de los productos que se acaban de guardar (no cuentan para el máximo)
     */
    public synchronized int siguienteNumeroPedido(Collection<Integer> idsNuevos) {
        List<Integer> excluir = new ArrayList<>(idsNuevos);
        if (excluir.isEmpty()) excluir.add(-1);   // "not in ()" vacío no vale en SQL
        Integer max = pedidoOrdenRepository.maxNumeroPedidoSin(excluir);
        int numero = (max == null ? 0 : max) + 1;
        // Por si acaso: que no exista ya un pedido con ese número
        while (!pedidoOrdenRepository.findByOrdenIdOrderByIdAsc(numero).isEmpty()
                || pedidoRepository.findById(numero).filter(p -> p.getOrdenId() == null).isPresent()
                || ordenPedidoRepository.existsById(numero)) {   // datos de un pedido borrado: no se mezclan
            numero++;
        }
        return numero;
    }

    public List<Pedido> productosDeOrden(int ordenId) {
        List<Pedido> items = new ArrayList<>(pedidoOrdenRepository.findByOrdenIdOrderByIdAsc(ordenId));
        if (items.isEmpty()) {
            // Pedido viejo sin número de orden: él solo es la orden
            pedidoRepository.findById(ordenId).ifPresent(items::add);
        }
        return items;
    }

    // ═══════════════════════════════════════════════════════════════
    // LISTA DE PEDIDOS: una tarjeta por orden
    // ═══════════════════════════════════════════════════════════════

    /**
     * Agrupa los pedidos (ya filtrados y en el orden de la lista) por orden, sin cambiar el orden:
     * la orden sale donde aparece su producto más nuevo. Dentro de la orden, en el orden en que se crearon.
     *
     * @param todosPorOrden todos los productos de cada orden (sin filtrar), para el resumen completo
     */
    public static List<OrdenVista> agrupar(List<Pedido> filtrados, Map<Integer, List<Pedido>> todosPorOrden) {
        Map<Integer, List<Pedido>> grupos = new LinkedHashMap<>();
        for (Pedido p : filtrados) grupos.computeIfAbsent(p.getOrdenClave(), k -> new ArrayList<>()).add(p);

        List<OrdenVista> r = new ArrayList<>();
        for (Map.Entry<Integer, List<Pedido>> e : grupos.entrySet()) {
            List<Pedido> visibles = new ArrayList<>(e.getValue());
            visibles.sort(Comparator.comparingInt(Pedido::getId));
            List<Pedido> completos = todosPorOrden != null && todosPorOrden.containsKey(e.getKey())
                    ? todosPorOrden.get(e.getKey()) : visibles;
            r.add(new OrdenVista(e.getKey(), visibles, completos));
        }
        return r;
    }

    /** Todos los pedidos agrupados por orden (para los resúmenes). */
    public static Map<Integer, List<Pedido>> porOrden(List<Pedido> todos) {
        Map<Integer, List<Pedido>> m = new LinkedHashMap<>();
        for (Pedido p : todos) m.computeIfAbsent(p.getOrdenClave(), k -> new ArrayList<>()).add(p);
        for (List<Pedido> l : m.values()) l.sort(Comparator.comparingInt(Pedido::getId));
        return m;
    }

    /** "3 persianas · 1 riel · venta directa". */
    public static String resumenProductos(List<Pedido> items) {
        int persianas = 0, rieles = 0, ventas = 0;
        for (Pedido p : items) {
            if (p.isVentaDirecta()) ventas++;
            else if (p.isRielOndaSerena()) rieles++;
            else persianas++;
        }
        List<String> partes = new ArrayList<>();
        if (persianas > 0) partes.add(persianas + (persianas == 1 ? " persiana" : " persianas"));
        if (rieles > 0) partes.add(rieles + (rieles == 1 ? " riel" : " rieles"));
        if (ventas > 0) partes.add(ventas == 1 ? "venta directa" : ventas + " ventas directas");
        return String.join(" · ", partes);
    }

    public static double totalVenta(List<Pedido> items) {
        double t = 0;
        for (Pedido p : items) t += p.getPrecioVenta();
        return t;
    }

    /** Una orden en la lista de pedidos. */
    public static class OrdenVista {
        private final int numero;
        private final List<Pedido> items;        // los que pasaron los filtros
        private final List<Pedido> completos;    // todos los de la orden
        private OrdenPedido datos;               // teléfono, mayorista y descuento (null en pedidos viejos)

        public OrdenVista(int numero, List<Pedido> items, List<Pedido> completos) {
            this.numero = numero;
            this.items = items;
            this.completos = completos;
        }

        public int getNumero() { return numero; }
        public List<Pedido> getItems() { return items; }
        public OrdenPedido getDatos() { return datos; }
        public void setDatos(OrdenPedido datos) { this.datos = datos; }
        /** Se muestra con su cabecera de orden: si tiene varios productos o es un pedido nuevo (con sus datos). */
        public boolean isEsGrupo() { return completos.size() > 1 || datos != null; }
        public int getTotalProductos() { return completos.size(); }
        /** Algunos productos de la orden no salen por los filtros. */
        public boolean isFiltrada() { return items.size() < completos.size(); }
        public String getResumen() { return resumenProductos(completos); }
        /** Suma de los precios de los productos, antes del descuento. */
        public double getSubtotal() { return totalVenta(completos) + (datos != null ? datos.getValorExtras() : 0.0); }
        /** Lo que se cobra por los insumos adicionales del pedido. */
        public double getValorExtras() { return datos != null ? datos.getValorExtras() : 0.0; }
        public double getDescuento() { return datos != null ? datos.descuentoSobre(getSubtotal()) : 0.0; }
        public String getTextoDescuento() { return datos != null ? datos.getTextoDescuento() : ""; }
        /** Lo que paga el cliente: subtotal menos el descuento. */
        public double getTotalVenta() { return getSubtotal() - getDescuento(); }
        public boolean isMayorista() { return datos != null && datos.isEsMayorista(); }
        public String getTelefono() { return datos != null && datos.getTelefono() != null ? datos.getTelefono() : ""; }
        /** Lo que se fabrica (la venta directa nace finalizada y despachada, no cuenta para el estado). */
        private List<Pedido> fabricados() {
            List<Pedido> r = new ArrayList<>();
            for (Pedido p : completos) if (!p.isVentaDirecta()) r.add(p);
            return r.isEmpty() ? completos : r;
        }
        /** Todos los productos de la orden están finalizados (ensamblados). */
        public boolean isFinalizada() {
            for (Pedido p : fabricados()) if (!Boolean.TRUE.equals(p.getEnsamblado())) return false;
            return true;
        }
        /** Todos los productos de la orden están despachados. */
        public boolean isDespachada() {
            for (Pedido p : fabricados()) if (!Boolean.TRUE.equals(p.getDespachado())) return false;
            return true;
        }
        /** Estado de toda la orden: Despachado, Finalizado, En proceso (unos sí y otros no) o Pendiente. */
        public String getEstado() {
            if (isDespachada()) return "Despachado";
            if (isFinalizada()) return "Finalizado";
            for (Pedido p : fabricados()) if (Boolean.TRUE.equals(p.getEnsamblado())) return "En proceso";
            return "Pendiente";
        }
        /** Solo venta directa (no hay nada que finalizar ni despachar). */
        public boolean isSoloVenta() {
            for (Pedido p : completos) if (!p.isVentaDirecta()) return false;
            return true;
        }
        public String getDistribuidor() { return completos.get(0).getNombreDecorador(); }
        public String getCliente() { return completos.get(0).getNombreClienteFinal(); }
        public String getFecha() { return completos.get(0).getFechaCreacionFormateada(); }
        /** Para el aviso de eliminar. */
        public String getDescripcionEliminar() {
            return "toda la orden #" + numero + " de " + getCliente() + " (" + getTotalProductos() + " productos)";
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // IMPRESIÓN: resumen de cortes de toda la orden
    // ═══════════════════════════════════════════════════════════════

    /** Categorías en el orden en que salen impresas. */
    static final String TELAS = "🧵 Telas";
    static final String TUBOS = "📏 Tuberías";
    static final String PERFILES = "➖ Perfilería y pesas";
    static final String CADENILLAS = "⛓ Cadenillas y cordones";
    static final String CABEZALES = "🪟 Cabezales";
    static final String RIELES = "🛤 Rieles, roachina y riata";
    static final String OTROS = "✂️ Otros cortes";
    static final String UNIDADES = "🔩 Accesorios (unidades)";
    static final String EXTRAS = "➕ Extras";
    static final List<String> ORDEN_CATEGORIAS = List.of(TELAS, TUBOS, PERFILES, CADENILLAS, CABEZALES, RIELES,
            OTROS, UNIDADES, EXTRAS);

    /**
     * Todos los cortes y unidades de la orden, agrupados por categoría y, dentro de cada una,
     * en el orden de los productos. Cada categoría trae además el total por material.
     *
     * @param historialPorPedido material usado de cada producto (id del pedido → registros)
     * @param nombres            nombres amigables de los códigos (TUBO_R16 → "Tubo R16")
     */
    public static List<GrupoCortes> cortesConsolidados(List<Pedido> items,
                                                       Map<Integer, List<MaterialUsado>> historialPorPedido,
                                                       Map<String, String> nombres) {
        Map<String, GrupoCortes> grupos = new LinkedHashMap<>();
        for (String c : ORDEN_CATEGORIAS) grupos.put(c, new GrupoCortes(c));

        int n = 0;
        for (Pedido p : items) {
            n++;
            String producto = etiquetaProducto(n, p);
            List<MaterialUsado> hist = historialPorPedido.getOrDefault(p.getId(), List.of());
            for (MaterialUsado m : hist) {
                String tipo = m.getTipoMaterial() != null ? m.getTipoMaterial() : "";
                String categoria = categoria(m);
                String material = nombres != null && nombres.get(tipo) != null ? nombres.get(tipo) : bonito(tipo);
                String fuente = m.getFuenteDescripcion() != null ? m.getFuenteDescripcion() : "";
                String pieza = fuente.contains("(") ? fuente.substring(0, fuente.indexOf('(')).trim() : fuente.trim();
                String detalle = fuente.contains("(") ? fuente.substring(fuente.indexOf('(')).trim() : "";
                String unidad = unidad(m);
                grupos.get(categoria).agregar(new LineaCorte(producto, material, pieza, detalle,
                        num(m.getMetrosUsados()), unidad, num(m.getMetrosSobrantes())));
            }
        }
        List<GrupoCortes> r = new ArrayList<>();
        for (GrupoCortes g : grupos.values()) if (!g.getLineas().isEmpty()) r.add(g);
        return r;
    }

    static String categoria(MaterialUsado m) {
        String t = m.getTipoMaterial() != null ? m.getTipoMaterial().toUpperCase(Locale.ROOT) : "";
        if (t.equals("EXTRA")) return EXTRAS;
        if (t.equals("TELA") || t.equals("RETAZO")) return TELAS;
        boolean porMedida = m.getPiezaInsumoId() != null || m.getMetrosCuadrados() != null;
        if (!porMedida) return UNIDADES;
        if (t.startsWith("TUBO")) return TUBOS;
        if (t.startsWith("PERFIL") || t.startsWith("PESA")) return PERFILES;
        if (t.startsWith("CADENILLA") || t.startsWith("CUERDA") || t.startsWith("CORDON") || t.startsWith("CORDÓN")) return CADENILLAS;
        if (t.startsWith("CABEZAL")) return CABEZALES;
        if (t.startsWith("RIEL") || t.equals("ROACHINA") || t.equals("RIATA")) return RIELES;
        return OTROS;
    }

    static String unidad(MaterialUsado m) {
        String t = m.getTipoMaterial() != null ? m.getTipoMaterial() : "";
        if (m.getMetrosCuadrados() != null) return "m²";
        if (m.getPiezaInsumoId() != null || "TELA".equals(t) || "RETAZO".equals(t)) return "m";
        return "und.";
    }

    /** "1. H1 (1/3) · 2,30 × 2,87 m". */
    public static String etiquetaProducto(int n, Pedido p) {
        String desc = p.getDescripcion() != null && !p.getDescripcion().isBlank() ? p.getDescripcion().trim()
                : (p.isVentaDirecta() ? "Venta directa" : (p.isRielOndaSerena() ? "Riel" : "Persiana"));
        if (p.isVentaDirecta()) return n + ". " + desc;
        double ancho = num(p.getAncho()), alto = num(p.getAltura());
        return n + ". " + desc + " · " + medida(ancho) + (alto > 0 ? " × " + medida(alto) : "") + " m";
    }

    // ═══════════════════════════════════════════════════════════════
    // ETIQUETAS (impresora de etiquetas): una de identificación por producto
    // y una por cada corte (tela, tubo, perfil, cabezal, riel, roachina, riata, cordón)
    // ═══════════════════════════════════════════════════════════════

    /**
     * Etiquetas de un producto. Cada una es un mapa con:
     *  tipo ("ID" o "CORTE"), titulo, grande (la medida en grande), detalle (líneas pequeñas),
     *  pedido, producto (ej. "H1-H2 (1/2)"), numero ("1/5"), cliente.
     * @param fila la fila de filaOrdenPedido(...) de ese producto
     */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> etiquetasDe(int n, int total, Pedido p, Map<String, Object> fila,
                                                        int ordenNumero) {
        List<Map<String, Object>> r = new ArrayList<>();
        String producto = p.getDescripcion() != null && !p.getDescripcion().isBlank() ? p.getDescripcion().trim()
                : tipoProducto(p);
        String cliente = texto(p.getNombreClienteFinal());
        String distribuidor = texto(p.getNombreDecorador());

        // ── Identificación del producto ──
        List<String> det = new ArrayList<>();
        det.add(tipoProducto(p));
        if (!p.isVentaDirecta()) {
            if (!"—".equals(fila.get("color"))) det.add("Color: " + fila.get("color"));
            List<String> mando = (List<String>) fila.get("mando");
            if (mando != null && !mando.isEmpty() && !"—".equals(mando.get(0)))
            {
                String m = String.join(" · ", mando);
                det.add(p.isRielOndaSerena() || m.toLowerCase().startsWith("mando") ? m : "Mando: " + m);
            }
        } else {
            List<String> lineas = (List<String>) fila.get("detalle");
            if (lineas != null) det.addAll(lineas);
        }
        if (!distribuidor.equals(cliente) && !"—".equals(distribuidor)) det.add("Distribuidor: " + distribuidor);
        String medidaFinal = p.isVentaDirecta() ? "" :
                fila.get("ancho") + ("—".equals(fila.get("alto")) ? "" : " × " + fila.get("alto")) + " m";
        r.add(etiqueta("ID", "IDENTIFICACIÓN", medidaFinal, det, ordenNumero, producto, n, total, cliente));
        // El QR de la etiqueta de identificación es de ESTE producto (Producción: se finaliza producto por producto)
        r.get(0).put("pedidoId", p.getId());
        r.get(0).put("ventaDirecta", p.isVentaDirecta());

        if (p.isVentaDirecta()) return r;

        // ── Un corte por etiqueta ──
        if (!p.isRielOndaSerena()) {
            String rollo = String.valueOf(fila.get("rollo"));
            r.add(etiqueta("CORTE", "✂ TELA", String.valueOf(fila.get("corteTela")),
                    List.of(rollo, "Color: " + fila.get("color")), ordenNumero, producto, n, total, cliente));
            List<String> tubos = (List<String>) fila.get("tuberia");
            List<String> perfiles = (List<String>) fila.get("perfil");
            agregarCorte(r, "TUBO", tubos, 0, ordenNumero, producto, n, total, cliente);
            agregarCorte(r, "PERFIL (PESA)", perfiles, 0, ordenNumero, producto, n, total, cliente);
            agregarCorte(r, "CABEZAL", perfiles, 1, ordenNumero, producto, n, total, cliente);
        } else {
            List<String> rieles = (List<String>) fila.get("tuberia");
            List<String> otros = (List<String>) fila.get("perfil");
            agregarCorte(r, "RIEL", rieles, 0, ordenNumero, producto, n, total, cliente);
            agregarCorte(r, "ROACHINA", otros, 0, ordenNumero, producto, n, total, cliente);
            agregarCorte(r, "RIATA", otros, 1, ordenNumero, producto, n, total, cliente);
            agregarCorte(r, "CORDÓN", otros, 2, ordenNumero, producto, n, total, cliente);
        }
        return r;
    }

    /** "Tubo R8 #1047 · 1,275 m" → etiqueta con "1,275 m" en grande y la pieza abajo. */
    private static void agregarCorte(List<Map<String, Object>> r, String titulo, List<String> lista, int i,
                                     int orden, String producto, int n, int total, String cliente) {
        if (lista == null || lista.size() <= i) return;
        String linea = lista.get(i);
        if (linea == null || linea.isBlank() || "—".equals(linea.trim())) return;
        String grande = linea, pieza = "";
        int k = linea.lastIndexOf(" · ");
        if (k >= 0) { pieza = linea.substring(0, k).trim(); grande = linea.substring(k + 3).trim(); }
        r.add(etiqueta("CORTE", titulo, grande, pieza.isEmpty() ? List.of() : List.of(pieza),
                orden, producto, n, total, cliente));
    }

    private static Map<String, Object> etiqueta(String tipo, String titulo, String grande, List<String> detalle,
                                                int orden, String producto, int n, int total, String cliente) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("tipo", tipo);
        e.put("titulo", titulo);
        e.put("grande", grande);
        e.put("detalle", detalle);
        e.put("pedido", orden);
        e.put("producto", producto);
        e.put("numero", n + "/" + total);
        e.put("cliente", cliente);
        return e;
    }

    /** "Persiana blackout", "Riel con polea", "Venta directa". */
    public static String tipoProducto(Pedido p) {
        if (p.isVentaDirecta()) return "Venta directa";
        if (p.isRielOndaSerena()) return Boolean.TRUE.equals(p.getUsaPolea()) ? "Riel con polea" : "Riel con bastón";
        return "Persiana " + (Boolean.TRUE.equals(p.getUsaCabezal()) ? "con cabezal" : "sin cabezal");
    }

    static String medida(double v) {
        return String.format(Locale.of("es", "CO"), "%.2f", v);
    }

    static String bonito(String codigo) {
        if (codigo == null || codigo.isBlank()) return "";
        String s = codigo.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static double num(Object o) {
        return o instanceof Number x ? x.doubleValue() : 0.0;
    }

    // ═══════════════════════════════════════════════════════════════
    // IMPRESIÓN: filas de la ORDEN DE PEDIDO (como la hoja de papel)
    // ═══════════════════════════════════════════════════════════════

    private static final Pattern NUMERO_PIEZA = Pattern.compile("\\(#(\\d+)");

    /**
     * Una fila de la orden de pedido impresa. Columnas: tipo, ancho, alto, color, mando, rollo,
     * corte de tela, tubería, perfil, insumos adicionales y valor. Las que tienen varias líneas
     * (mando, tubería, perfil, insumos) son listas.
     *
     * @param hoja lo que arma PedidoControlador.armarHoja para ese producto (material usado, venta…)
     */
    public static Map<String, Object> filaOrdenPedido(int n, Pedido p, Map<String, Object> hoja) {
        return filaOrdenPedido(n, p, hoja, true);
    }

    /** @param conExtras false = los insumos adicionales no van en esta fila (van en su propia fila de la orden) */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> filaOrdenPedido(int n, Pedido p, Map<String, Object> hoja, boolean conExtras) {
        Map<String, Object> f = new LinkedHashMap<>();
        boolean venta = p.isVentaDirecta();
        boolean riel = p.isRielOndaSerena();
        boolean persiana = !venta && !riel;
        double ancho = num(p.getAncho()), alto = num(p.getAltura());
        String desc = p.getDescripcion() != null ? p.getDescripcion().trim() : "";

        f.put("numero", n);
        f.put("tipo", tipoProducto(p));
        f.put("descripcion", desc);
        f.put("ancho", venta || ancho <= 0 ? "—" : medida(ancho));
        f.put("alto", venta || alto <= 0 ? "—" : medida(alto));
        f.put("color", persiana ? texto(p.getColorTelaDeseado()) : "—");

        List<String> mando = new ArrayList<>();
        List<String> tuberia = new ArrayList<>();
        List<String> perfil = new ArrayList<>();
        List<String> insumos = new ArrayList<>();
        String rollo = "—", corteTela = "—";

        if (persiana) {
            // En la orden solo va el lado del mando (derecho / izquierdo); el mecanismo sale en la hoja
            mando.add(texto(p.getLadoControl()));
            if (Boolean.TRUE.equals(p.getEnrolladoContrario())) mando.add("🔄 Al contrario");

            MaterialUsado tela = (MaterialUsado) hoja.get("materialTela");
            rollo = tela != null ? pieza(tela) : texto(p.getRolloTela()) + " (teórico)";
            corteTela = corte(p.getCorteTelaAncho()) + " × " + corte(p.getCorteTelaAlto()) + " m";

            MaterialUsado tubo = (MaterialUsado) hoja.get("materialTubo");
            tuberia.add((tubo != null ? pieza(tubo) : "Tubo " + texto(p.getTuboRecomendado()))
                    + " · " + corte(p.getCorteTuberia()) + " m");

            MaterialUsado pesa = (MaterialUsado) hoja.get("materialPesa");
            perfil.add((pesa != null ? pieza(pesa) : texto(p.getTextoPerfil()))
                    + " · " + corte(p.getCorteTuberia()) + " m");
            if (Boolean.TRUE.equals(p.getUsaCabezal())) {
                MaterialUsado cab = (MaterialUsado) hoja.get("materialCabezal");
                perfil.add((cab != null ? pieza(cab) : "Cabezal") + " · " + corte(p.getMedidaCabezal()) + " m");
            }
        } else if (riel) {
            mando.add("Abre: " + texto(p.getLadoApertura()));
            MaterialUsado mr = (MaterialUsado) hoja.get("materialRiel");
            tuberia.add((mr != null ? pieza(mr) : "Riel") + " · " + corte(p.getCorteRiel()) + " m");
            MaterialUsado roachina = (MaterialUsado) hoja.get("materialRielPines");
            perfil.add((roachina != null ? pieza(roachina) : "Roachina") + " · " + corte(p.getCorteRielPines()) + " m");
            MaterialUsado riata = (MaterialUsado) hoja.get("materialRiata");
            perfil.add((riata != null ? pieza(riata) : "Riata") + " · " + corte(p.getMedidaRiata()) + " m");
            if (Boolean.TRUE.equals(p.getUsaPolea())) {
                MaterialUsado cordon = (MaterialUsado) hoja.get("materialCuerdaOnda");
                perfil.add((cordon != null ? pieza(cordon) : "Cordón") + " · " + corte(p.getCorteCuerdaOnda()) + " m");
            }
        } else {
            mando.add("—");
            Object lineas = hoja.get("lineasVenta");
            if (lineas instanceof List<?> l) {
                for (Object o : l) {
                    if (!(o instanceof VentaDirectaLinea v)) continue;
                    String medidaVenta = v.getMedida() != null && !v.getMedida().isBlank() ? " " + v.getMedida() : "";
                    insumos.add(texto(v.getDescripcion()) + medidaVenta + " · " + cantidad(v.getCantidad(), v.getUnidad()));
                }
            }
        }
        if (tuberia.isEmpty()) tuberia.add("—");
        if (perfil.isEmpty()) perfil.add("—");

        // Los extras de la venta directa son sus líneas "otro", que ya salen en sus líneas de venta
        Object extras = conExtras && !p.isVentaDirecta() ? hoja.get("extrasHistorial") : null;
        if (extras instanceof List<?> l) {
            for (Object o : l) {
                if (!(o instanceof MaterialUsado m)) continue;
                insumos.add(pieza(m) + " · " + cantidad(num(m.getMetrosUsados()), unidad(m)));
            }
        }
        // Lo que se vende en una venta directa va debajo del tipo de producto
        f.put("detalle", venta ? new ArrayList<>(insumos) : new ArrayList<String>());
        if (insumos.isEmpty()) insumos.add("—");

        f.put("mando", mando);
        f.put("rollo", rollo);
        f.put("corteTela", corteTela);
        f.put("tuberia", tuberia);
        f.put("perfil", perfil);
        f.put("insumos", insumos);
        f.put("valor", p.getPrecioVenta());
        return f;
    }

    /** "Tubo R16 #2" a partir de "Tubo R16 (#2, pieza original de 5.8 m) · tenía…". */
    static String pieza(MaterialUsado m) {
        String fuente = m.getFuenteDescripcion() != null ? m.getFuenteDescripcion() : "";
        String nombre = fuente;
        if (nombre.contains("(")) nombre = nombre.substring(0, nombre.indexOf('('));
        if (nombre.contains(" · ")) nombre = nombre.substring(0, nombre.indexOf(" · "));
        nombre = nombre.trim();
        Matcher mt = NUMERO_PIEZA.matcher(fuente);
        return mt.find() ? nombre + " #" + mt.group(1) : nombre;
    }

    /** Medida de corte con 3 decimales: "1,465". */
    static String corte(double v) {
        return String.format(Locale.of("es", "CO"), "%.3f", v);
    }

    /** "3 und." o "1,25 m". */
    static String cantidad(double c, String unidad) {
        String u = unidad != null ? unidad : "";
        boolean entero = Math.abs(c - Math.rint(c)) < 0.0005;
        String n = entero ? String.valueOf(Math.round(c)) : medida(c);
        return u.isBlank() ? n : n + " " + u;
    }

    static String texto(String s) {
        return s != null && !s.isBlank() ? s.trim() : "—";
    }

    /** Una categoría del resumen de cortes (ej: Tuberías), con sus cortes y el total por material. */
    public static class GrupoCortes {
        private final String titulo;
        private final List<LineaCorte> lineas = new ArrayList<>();
        private final Map<String, double[]> totales = new LinkedHashMap<>();   // material → {cantidad, cortes}
        private final Map<String, String> unidades = new LinkedHashMap<>();

        GrupoCortes(String titulo) { this.titulo = titulo; }

        void agregar(LineaCorte l) {
            lineas.add(l);
            double[] t = totales.computeIfAbsent(l.getMaterial(), k -> new double[2]);
            t[0] += l.getCantidad();
            t[1] += 1;
            unidades.putIfAbsent(l.getMaterial(), l.getUnidad());
        }

        public String getTitulo() { return titulo; }
        public List<LineaCorte> getLineas() { return lineas; }

        /** "Tubo R16: 3 cortes · 4,52 m en total". */
        public List<String> getTotales() {
            List<String> r = new ArrayList<>();
            for (Map.Entry<String, double[]> e : totales.entrySet()) {
                String u = unidades.get(e.getKey());
                int veces = (int) e.getValue()[1];
                String cant = "und.".equals(u) ? String.valueOf(Math.round(e.getValue()[0])) : medida(e.getValue()[0]);
                r.add(e.getKey() + ": " + cant + " " + u
                        + ("und.".equals(u) ? "" : " en " + veces + (veces == 1 ? " corte" : " cortes")));
            }
            return r;
        }
    }

    /** Un corte (o unas unidades) de un producto de la orden. */
    public static class LineaCorte {
        private final String producto;
        private final String material;
        private final String pieza;
        private final String detalle;
        private final double cantidad;
        private final String unidad;
        private final double sobrante;

        LineaCorte(String producto, String material, String pieza, String detalle, double cantidad, String unidad,
                   double sobrante) {
            this.producto = producto;
            this.material = material;
            this.pieza = pieza;
            this.detalle = detalle;
            this.cantidad = cantidad;
            this.unidad = unidad;
            this.sobrante = sobrante;
        }

        public String getProducto() { return producto; }
        public String getMaterial() { return material; }
        public String getPieza() { return pieza; }
        public String getDetalle() { return detalle; }
        public double getCantidad() { return cantidad; }
        public String getCantidadTexto() { return "und.".equals(unidad) ? String.valueOf(Math.round(cantidad)) : medida(cantidad); }
        public String getUnidad() { return unidad; }
        public double getSobrante() { return sobrante; }
        public String getSobranteTexto() { return "und.".equals(unidad) ? String.valueOf(Math.round(sobrante)) : medida(sobrante); }
    }
}