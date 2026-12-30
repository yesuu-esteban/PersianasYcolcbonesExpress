package Colcones_Persinas.proyecto_express.controlador.fabrica;

import Colcones_Persinas.proyecto_express.modelo.fabrica.Insumo;
import Colcones_Persinas.proyecto_express.modelo.fabrica.MaterialUsado;
import Colcones_Persinas.proyecto_express.modelo.fabrica.OrdenPedido;
import Colcones_Persinas.proyecto_express.modelo.fabrica.Pedido;
import Colcones_Persinas.proyecto_express.modelo.fabrica.PiezaInsumo;
import Colcones_Persinas.proyecto_express.modelo.fabrica.VentaDirectaLinea;
import Colcones_Persinas.proyecto_express.repository.fabrica.InsumoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.MaterialUsadoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.PedidoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.PiezaInsumoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.VentaDirectaLineaRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.PrecioItemFabricacionRepository;
import Colcones_Persinas.proyecto_express.servicio.fabrica.CalculadoraCostoFabricacionServicio;
import Colcones_Persinas.proyecto_express.servicio.fabrica.InventarioServicio;
import Colcones_Persinas.proyecto_express.servicio.fabrica.OrdenServicio;
import Colcones_Persinas.proyecto_express.servicio.fabrica.ConsumoOrdenServicio;
import Colcones_Persinas.proyecto_express.servicio.fabrica.PrecioVentaServicio;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/taller")
public class PedidoControlador {

    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private InventarioServicio inventarioServicio;
    @Autowired private InsumoRepository insumoRepository;
    @Autowired private MaterialUsadoRepository materialUsadoRepository;
    @Autowired private PiezaInsumoRepository piezaInsumoRepository;
    @Autowired private CalculadoraCostoFabricacionServicio calculadoraCostoFabricacionServicio;
    @Autowired private PrecioVentaServicio precioVentaServicio;
    @Autowired private VentaDirectaLineaRepository ventaDirectaLineaRepository;
    // Precios de fábrica (🧮 Precios fabricación): para el costo de cada insumo en la orden de pedido
    @Autowired private PrecioItemFabricacionRepository precioItemFabricacionRepository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private OrdenServicio ordenServicio;
    @Autowired private ConsumoOrdenServicio consumoOrdenServicio;   // cuadro "lo que se gastó y lo que queda"
    @Autowired private org.thymeleaf.ITemplateEngine motorPlantillas;   // para armar la impresión aquí mismo

    /**
     * Vista previa al EDITAR un pedido: calcula como si el material que ya tiene ese
     * pedido hubiera vuelto al inventario (igual que pasa al guardar). Se hace dentro de
     * una transacción que siempre se deshace, así no se cambia nada de verdad.
     */
    private <T> T conMaterialDelPedidoDevuelto(Integer pedidoId, java.util.function.Supplier<T> calculo) {
        if (pedidoId == null || pedidoId <= 0 || !pedidoRepository.existsById(pedidoId)) return calculo.get();
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        return tt.execute(status -> {
            status.setRollbackOnly();   // nunca se guarda: solo es para calcular
            inventarioServicio.revertirMaterialDe(pedidoId);
            return calculo.get();
        });
    }

    // ─── Ver lista de pedidos ─────────────────────────────────────────────
    @GetMapping("/pedidos")
    public String verProduccion(
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "desde", required = false) String desde,
            @RequestParam(name = "hasta", required = false) String hasta,
            @RequestParam(name = "anio", required = false) Integer anio,
            @RequestParam(name = "buscar", required = false) String buscar,
            @RequestParam(name = "distribuidor", required = false) String distribuidor,
            @RequestParam(name = "tipo", required = false) String tipoFiltro,
            @RequestParam(name = "sistema", required = false) String sistemaFiltro,
            @RequestParam(name = "pagina", required = false, defaultValue = "0") int pagina,
            Model model) {
        try {
            // El orden SIEMPRE es por fecha de creación descendente (lo más
            // nuevo primero). Ningún filtro ni parámetro cambia este orden;
            // los filtros solo acotan qué pedidos se muestran, nunca en qué
            // secuencia aparecen.
            List<Pedido> todos = pedidoRepository.findAll(
                 Sort.by(Sort.Direction.DESC, "fechaCreacion")
                    .and(Sort.by(Sort.Direction.DESC, "id"))
            );
            if (todos == null) todos = new ArrayList<>();

            long totalTodos      = todos.size();
            long totalPendiente  = todos.stream().filter(p -> "Pendiente".equals(p.getEstado())).count();
            long totalFinalizado = todos.stream().filter(p -> "Finalizado".equals(p.getEstado())).count();
            long totalDespachado = todos.stream().filter(p -> "Despachado".equals(p.getEstado())).count();

            model.addAttribute("totalTodos",      totalTodos);
            model.addAttribute("totalPendiente",  totalPendiente);
            model.addAttribute("totalFinalizado", totalFinalizado);
            model.addAttribute("totalDespachado", totalDespachado);

            TreeSet<Integer> aniosDisponibles = new TreeSet<>(Collections.reverseOrder());
            for (Pedido p : todos) {
                if (p.getFechaCreacion() != null) {
                    aniosDisponibles.add(p.getFechaCreacion().getYear());
                }
            }
            aniosDisponibles.add(LocalDate.now().getYear());
            model.addAttribute("aniosDisponibles", aniosDisponibles);

            // Lista de distribuidores para el filtro desplegable.
            TreeSet<String> distribuidoresDisponibles = new TreeSet<>();
            for (Pedido p : todos) {
                if (p.getNombreDecorador() != null && !p.getNombreDecorador().isBlank()) {
                    distribuidoresDisponibles.add(p.getNombreDecorador());
                }
            }
            model.addAttribute("distribuidoresDisponibles", distribuidoresDisponibles);

            final String estadoFiltro = (estado == null || estado.isBlank() || "Todos".equalsIgnoreCase(estado))
                    ? "Todos" : estado;

            List<Pedido> pedidosEstado = "Todos".equals(estadoFiltro) ? todos : todos.stream()
                    .filter(p -> estadoFiltro.equals(p.getEstado())).collect(Collectors.toList());

            LocalDate fechaDesde = (desde != null && !desde.isBlank()) ? LocalDate.parse(desde) : null;
            LocalDate fechaHasta = (hasta != null && !hasta.isBlank()) ? LocalDate.parse(hasta) : null;

            final String buscarNorm = (buscar != null) ? buscar.trim().toLowerCase() : "";
            final String distribuidorFiltro = (distribuidor != null && !distribuidor.isBlank()
                    && !"Todos".equalsIgnoreCase(distribuidor)) ? distribuidor : null;
            final String tipoFiltroNorm = (tipoFiltro != null && !tipoFiltro.isBlank()
                    && !"Todos".equalsIgnoreCase(tipoFiltro)) ? tipoFiltro : null;
            final String sistemaFiltroNorm = (sistemaFiltro != null && !sistemaFiltro.isBlank()
                    && !"Todos".equalsIgnoreCase(sistemaFiltro)) ? sistemaFiltro : null;

            // El .stream() sobre "todos" (ya ordenado por fecha desc desde
            // el repositorio) conserva ese orden durante todo el filtrado:
            // ningún filter() reordena la lista, solo descarta elementos.
            List<Pedido> pedidosFiltrados = pedidosEstado.stream()
                    .filter(p -> fechaDesde == null
                            || (p.getFechaCreacion() != null && !p.getFechaCreacion().toLocalDate().isBefore(fechaDesde)))
                    .filter(p -> fechaHasta == null
                            || (p.getFechaCreacion() != null && !p.getFechaCreacion().toLocalDate().isAfter(fechaHasta)))
                    .filter(p -> anio == null
                            || (p.getFechaCreacion() != null && p.getFechaCreacion().getYear() == anio))
                    .filter(p -> buscarNorm.isEmpty() || coincideBusqueda(p, buscarNorm))
                    .filter(p -> distribuidorFiltro == null || distribuidorFiltro.equalsIgnoreCase(p.getNombreDecorador()))
                    .filter(p -> coincideProducto(p, tipoFiltroNorm))
                    .filter(p -> coincideSistema(p, sistemaFiltroNorm))
                    .collect(Collectors.toList());

            // Una tarjeta por ORDEN (lo que se guardó junto: persianas, rieles y venta directa).
            // Se pagina por orden, así una orden nunca queda partida entre dos páginas.
            List<OrdenServicio.OrdenVista> ordenes = OrdenServicio.agrupar(pedidosFiltrados, OrdenServicio.porOrden(todos));

            int tamanoPagina = 15;
            int totalFiltrados = ordenes.size();
            int totalPaginas = (int) Math.ceil((double) totalFiltrados / tamanoPagina);
            if (totalPaginas == 0) totalPaginas = 1;
            int paginaActual = Math.max(0, Math.min(pagina, totalPaginas - 1));
            int desdeIdx = paginaActual * tamanoPagina;
            int hastaIdx = Math.min(desdeIdx + tamanoPagina, totalFiltrados);
            List<OrdenServicio.OrdenVista> ordenesPagina = (desdeIdx < hastaIdx)
                    ? ordenes.subList(desdeIdx, hastaIdx)
                    : new ArrayList<>();
            ordenServicio.ponerDatos(ordenesPagina);   // descuento, precio mayorista y teléfono de cada orden
            List<Pedido> pedidosPagina = new ArrayList<>();
            for (OrdenServicio.OrdenVista o : ordenesPagina) pedidosPagina.addAll(o.getItems());
            model.addAttribute("ordenes", ordenesPagina);

            for (Pedido pr : pedidosPagina) {
                if (ponerPrecioRiel(pr, false)) pedidoRepository.save(pr);   // rieles viejos sin precio
            }
            model.addAttribute("pedidos",         pedidosPagina);
            model.addAttribute("estadoActivo",    estadoFiltro);
            model.addAttribute("desde",           desde != null ? desde : "");
            model.addAttribute("hasta",           hasta != null ? hasta : "");
            model.addAttribute("anio",            anio);
            model.addAttribute("buscar",          buscar != null ? buscar : "");
            model.addAttribute("distribuidor",    distribuidor != null ? distribuidor : "");
            model.addAttribute("tipoFiltro",      tipoFiltro != null ? tipoFiltro : "");
            model.addAttribute("sistemaFiltro",   sistemaFiltro != null ? sistemaFiltro : "");
            model.addAttribute("paginaActual",    paginaActual);
            model.addAttribute("totalPaginas",    totalPaginas);
            model.addAttribute("totalFiltrados",  totalFiltrados);

            Map<String, Long> conteoPorDecorador = pedidosPagina.stream()
                    .collect(Collectors.groupingBy(Pedido::getNombreDecorador, Collectors.counting()));
            model.addAttribute("conteoPorDecorador", conteoPorDecorador);

            Map<Integer, String> telaUsadaPorPedido = new HashMap<>();
            for (Pedido p : pedidosPagina) {
                inventarioServicio.getHistorialDePedido(p.getId()).stream()
                        .filter(m -> "TELA".equals(m.getTipoMaterial()) || "RETAZO".equals(m.getTipoMaterial()))
                        .findFirst()
                        .ifPresent(m -> telaUsadaPorPedido.put(p.getId(), m.getFuenteDescripcion()));
            }
            model.addAttribute("telaUsadaPorPedido", telaUsadaPorPedido);

            Map<Integer, BigDecimal> costoFabricacionRealPorPedido = new HashMap<>();
            for (Pedido p : pedidosPagina) {
                if (!p.isVentaDirecta() && !p.isRielOndaSerena()) {
                    costoFabricacionRealPorPedido.put(p.getId(),
                            calculadoraCostoFabricacionServicio.calcular(p).getTotal());
                }
            }
            model.addAttribute("costoFabricacionRealPorPedido", costoFabricacionRealPorPedido);

        } catch (Exception e) {
            System.err.println("Error al cargar pedidos: " + e.getMessage());
            model.addAttribute("pedidos",            new ArrayList<Pedido>());
            model.addAttribute("ordenes",            new ArrayList<OrdenServicio.OrdenVista>());
            model.addAttribute("estadoActivo",       "Todos");
            model.addAttribute("telaUsadaPorPedido", new HashMap<>());
            model.addAttribute("conteoPorDecorador", new HashMap<>());
            model.addAttribute("aniosDisponibles",   new TreeSet<Integer>());
            model.addAttribute("distribuidoresDisponibles", new TreeSet<String>());
            model.addAttribute("paginaActual", 0);
            model.addAttribute("totalPaginas", 1);
            model.addAttribute("totalFiltrados", 0);
            model.addAttribute("desde", "");
            model.addAttribute("hasta", "");
            model.addAttribute("buscar", "");
            model.addAttribute("distribuidor", "");
            model.addAttribute("tipoFiltro", "");
            model.addAttribute("sistemaFiltro", "");
            model.addAttribute("costoFabricacionRealPorPedido", new HashMap<>());
        }
        return "fabrica/pedidos";
    }

    /** Filtro "Producto": FABRICACION = persianas, RIEL_ONDA_SERENA = rieles, VENTA_DIRECTA = venta directa. */
    private static boolean coincideProducto(Pedido p, String tipo) {
        if (tipo == null) return true;
        switch (tipo.toUpperCase(java.util.Locale.ROOT)) {
            case "RIEL_ONDA_SERENA": return p.isRielOndaSerena();
            case "VENTA_DIRECTA":    return p.isVentaDirecta();
            case "FABRICACION":      return !p.isRielOndaSerena() && !p.isVentaDirecta();
            default:                 return true;
        }
    }

    /**
     * Filtro "Sistema": con/sin cabezal es de las persianas y con polea/con bastón de los rieles.
     * Si se escoge uno, solo salen los productos que lo tienen (ya no se cuelan los de otro tipo).
     */
    private static boolean coincideSistema(Pedido p, String sistema) {
        if (sistema == null) return true;
        boolean persiana = !p.isRielOndaSerena() && !p.isVentaDirecta();
        switch (sistema.toLowerCase(java.util.Locale.ROOT)) {
            case "con_cabezal": return persiana && Boolean.TRUE.equals(p.getUsaCabezal());
            case "sin_cabezal": return persiana && !Boolean.TRUE.equals(p.getUsaCabezal());
            case "con_polea":   return p.isRielOndaSerena() && Boolean.TRUE.equals(p.getUsaPolea());
            case "con_baston":  return p.isRielOndaSerena() && !Boolean.TRUE.equals(p.getUsaPolea());
            default:            return true;
        }
    }

    private boolean coincideBusqueda(Pedido p, String buscarNorm) {
        return contiene(p.getNombreDecorador(), buscarNorm)
                || contiene(p.getNombreClienteFinal(), buscarNorm)
                || contiene(p.getDescripcion(), buscarNorm)
                || contiene(p.getColorTelaDeseado(), buscarNorm);
    }

    private boolean contiene(String valor, String buscarNorm) {
        return valor != null && valor.toLowerCase().contains(buscarNorm);
    }

    // ─── Formulario nuevo pedido ──────────────────────────────────────────
    @GetMapping("/nuevo")
    public String mostrarFormularioNuevo(Model model) {
        model.addAttribute("pedido",            new Pedido());
        model.addAttribute("listaColores",       Arrays.asList("Blanco", "Gris", "Fawn", "Vainilla"));
        model.addAttribute("rollosDisponibles",  inventarioServicio.getTodosLosRollos());
        model.addAttribute("piezasDisponibles",  inventarioServicio.getTodasLasPiezas());
        model.addAttribute("retazosDisponibles", inventarioServicio.getTodosLosRetazos());
        model.addAttribute("catalogoInsumos",    insumoRepository.findAllByOrderByNombreAsc());
        model.addAttribute("opcionesControl",    opcionesControl());
        model.addAttribute("preciosVenta",       precioVentaServicio.mapa());
        return "fabrica/nuevo_pedido";
    }

    // ─── Previsualización AJAX — Fabricación ────────────────────────────────
    @GetMapping("/previsualizar-material")
    @ResponseBody
    public InventarioServicio.PrevisualizacionMaterial previsualizarMaterial(
            @RequestParam double ancho,
            @RequestParam double altura,
            @RequestParam String color,
            @RequestParam(required = false, defaultValue = "false") boolean usaCabezal,
            @RequestParam(required = false, defaultValue = "true")  boolean usaPitilloPesa,
            @RequestParam(required = false, defaultValue = "true")  boolean usaConectorTope,
            @RequestParam(required = false) String tipoTuboManual,
            @RequestParam(required = false) String tipoControlManual,
            @RequestParam(required = false) String colorPerfil,
            @RequestParam(required = false) String colorCadenilla,
            @RequestParam(required = false, defaultValue = "0") int soportesUnion,
            @RequestParam(required = false) Integer pedidoId) {

        Pedido p = new Pedido();
        p.setAncho(ancho);
        p.setAltura(altura);
        p.setColorTelaDeseado(color);
        p.setUsaCabezal(usaCabezal);
        p.setUsaPitilloPesa(usaPitilloPesa);
        p.setUsaConectorTope(usaConectorTope);
        p.setTuboManualElegido(normalizarTuboManual(tipoTuboManual));
        p.setControlManualElegido(normalizarTuboManual(tipoControlManual));
        p.setColorPerfil(Pedido.normalizarColor(colorPerfil, Pedido.COLORES_PERFIL));
        p.setColorCadenilla(Pedido.normalizarColor(colorCadenilla, Pedido.COLORES_CADENILLA));
        p.setSoportesUnionIntermedio(limitarSoportesUnion(soportesUnion));
        p.calcularFichaTecnica();
        return conMaterialDelPedidoDevuelto(pedidoId, () -> inventarioServicio.previsualizar(p));
    }

    // ─── Previsualización AJAX — Riel de Onda Serena ───────────────────────
    @GetMapping("/previsualizar-material-riel")
    @ResponseBody
    public InventarioServicio.PrevisualizacionMaterial previsualizarMaterialRiel(
            @RequestParam double ancho,
            @RequestParam(required = false) Double altura,
            @RequestParam(required = false, defaultValue = "false") boolean usaPolea,
            @RequestParam(required = false) String bastonElegido,
            @RequestParam(required = false) String ladoApertura,
            @RequestParam(required = false) Integer pedidoId) {

        Pedido p = new Pedido();
        p.setTipo("RIEL_ONDA_SERENA");
        p.setAncho(ancho);
        p.setAltura(altura != null ? altura : 0.0);
        p.setUsaPolea(usaPolea);
        p.setBastonElegido(bastonElegido);
        p.setLadoApertura(ladoApertura);
        return conMaterialDelPedidoDevuelto(pedidoId, () -> inventarioServicio.previsualizarRiel(p));
    }

    // ─── Previsualización AJAX — TODA la orden (cada línea y cada unidad) ──
    /**
     * Una línea del formulario tal como la manda nuevo_pedido.js.
     * Los campos manuales vienen como texto ("auto" o el id).
     */
    public static class LineaPrevia {
        public double ancho;
        public double altura;
        public String color;
        public String descripcion;
        public int cantidad = 1;
        public boolean usaCabezal;
        public boolean usaPitilloPesa = true;
        public boolean usaConectorTope = true;
        public String tipoTuboManual;
        public String tipoControlManual;
        public String colorPerfil;
        public String colorCadenilla;
        public int soportesUnion;
        public String rolloManual;
        public String retazoManual;
        public String tuboManual;
        public String cabezalManual;
        public String pesaManual;
        public String cuerdaManual;
        public String pitilloManual;
    }

    /**
     * Calcula el material de toda la orden contando lo que ya gastan las líneas
     * y unidades anteriores, así la vista previa muestra cómo se va rebajando
     * cada tubo, rollo o pesa. No descuenta nada.
     */
    @PostMapping("/previsualizar-lote")
    @ResponseBody
    public InventarioServicio.VistaLote previsualizarLote(@RequestBody List<LineaPrevia> lineas) {
        List<List<Pedido>> pedidosPorLinea = new ArrayList<>();
        List<InventarioServicio.SeleccionManual> selecciones = new ArrayList<>();
        if (lineas != null) {
            for (LineaPrevia l : lineas) {
                int cantidad = Math.max(1, Math.min(l.cantidad, 50));
                List<Pedido> copias = new ArrayList<>();
                for (int j = 0; j < cantidad; j++) {
                    Pedido p = new Pedido();
                    p.setDescripcion(l.descripcion != null ? l.descripcion : "");
                    p.setAncho(l.ancho);
                    p.setAltura(l.altura);
                    p.setColorTelaDeseado(l.color != null ? l.color : "");
                    p.setUsaCabezal(l.usaCabezal);
                    p.setUsaPitilloPesa(l.usaPitilloPesa);
                    p.setUsaConectorTope(l.usaConectorTope);
                    p.setTuboManualElegido(normalizarTuboManual(l.tipoTuboManual));
                    p.setControlManualElegido(normalizarTuboManual(l.tipoControlManual));
                    p.setColorPerfil(Pedido.normalizarColor(l.colorPerfil, Pedido.COLORES_PERFIL));
                    p.setColorCadenilla(Pedido.normalizarColor(l.colorCadenilla, Pedido.COLORES_CADENILLA));
                    p.setSoportesUnionIntermedio(limitarSoportesUnion(l.soportesUnion));
                    p.calcularFichaTecnica();
                    copias.add(p);
                }
                pedidosPorLinea.add(copias);

                InventarioServicio.SeleccionManual sel = new InventarioServicio.SeleccionManual();
                sel.rolloTelaId    = parsearIdManual(l.rolloManual);
                sel.retazoTelaId   = parsearIdManual(l.retazoManual);
                sel.piezaTuboId    = parsearIdManual(l.tuboManual);
                sel.piezaCabezalId = l.usaCabezal ? parsearIdManual(l.cabezalManual) : null;
                sel.piezaPesaId    = parsearIdManual(l.pesaManual);
                sel.piezaCuerdaId  = parsearIdManual(l.cuerdaManual);
                sel.piezaPitilloId = l.usaPitilloPesa ? parsearIdManual(l.pitilloManual) : null;
                if (sel.rolloTelaId != null && sel.retazoTelaId != null) sel.retazoTelaId = null;
                selecciones.add(sel);
            }
        }
        return inventarioServicio.previsualizarLote(pedidosPorLinea, selecciones);
    }

    // ─── Guardar lista de pedidos ─────────────────────────────────────────
    /**
     * Cada línea se separa en sus unidades (cantidad 3 = 3 pedidos) y TODAS se
     * planean juntas: cada unidad corta de lo que dejó la anterior. Si algo no
     * alcanza no se guarda ningún pedido ni se descuenta nada.
     */
    @PostMapping("/guardar-lista")
    @org.springframework.transaction.annotation.Transactional
    public String guardarListaPedidos(
            @RequestParam String nombreDecorador,
            @RequestParam String nombreClienteFinal,
            @RequestParam List<String> descripciones,
            @RequestParam List<Integer> cantidades,
            @RequestParam List<Double> anchos,
            @RequestParam List<Double> alturas,
            @RequestParam List<String> colores,
            @RequestParam List<String> mandos,
            @RequestParam(required = false) String fechaInicio,
            @RequestParam Map<String, String> allParams,
            RedirectAttributes redirectAttributes) {

        LocalDateTime fechaInicioElegida = parsearFechaInicio(fechaInicio);

        List<Pedido> pedidosDelLote = new ArrayList<>();
        List<InventarioServicio.SeleccionManual> seleccionesDelLote = new ArrayList<>();
        try {
            armarPersianas(nombreDecorador, nombreClienteFinal, fechaInicioElegida, descripciones, cantidades,
                    anchos, alturas, colores, mandos, allParams, pedidosDelLote, seleccionesDelLote);
        } catch (ErrorFormulario e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/taller/nuevo";
        }

        // 1) Plan de corte de TODA la orden (todavía no se toca el inventario)
        List<InventarioServicio.PlanPedido> planes;
        try {
            planes = inventarioServicio.planificarLote(pedidosDelLote, seleccionesDelLote);
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/taller/nuevo";
        }

        // 2) Se guardan los pedidos y se descuenta siguiendo el plan
        try {
            for (Pedido p : pedidosDelLote) {
                pedidoRepository.save(p);
            }
            inventarioServicio.aplicarPlanes(planes);
            asignarOrden(pedidosDelLote);
            if (!pedidosDelLote.isEmpty()) {
                procesarExtras(pedidosDelLote.get(0), allParams);
            }
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            deshacerTransaccion();
            redirectAttributes.addFlashAttribute("error",
                    "No se guardó nada: " + e.getMessage());
            return "redirect:/taller/nuevo";
        }

        redirectAttributes.addFlashAttribute("mensaje",
            pedidosDelLote.size() + " pedido(s) creados correctamente. El material de cada uno quedó descontado.");
        return "redirect:/taller/pedidos";
    }

    // ═══════════════════════════════════════════════════════════════
    // PEDIDO COMPLETO: persianas + rieles + venta directa en UNA sola orden
    // ═══════════════════════════════════════════════════════════════

    /** Error al leer el formulario: se muestra tal cual y no se guarda nada. */
    private static class ErrorFormulario extends RuntimeException {
        ErrorFormulario(String mensaje) { super(mensaje); }
    }

    /**
     * Un solo pedido para el mismo cliente con todo lo que lleve: persianas, rieles de onda serena
     * y venta directa (tela sola e insumos). Queda como UNA orden: en la lista sale junta con su
     * resumen y se imprime todo en una sola hoja.
     *
     *  - Todo o nada: si algo no alcanza en el inventario, no se guarda NADA de la orden.
     *  - Persianas y rieles se planean juntos (cada uno corta de lo que dejó el anterior). La venta
     *    directa se planea después de descontar lo anterior, así nunca dos cosas usan la misma pieza.
     *  - Los insumos extra van una sola vez para toda la orden.
     */
    @PostMapping("/guardar-orden")
    @org.springframework.transaction.annotation.Transactional
    public String guardarOrden(
            @RequestParam(required = false) String nombreDecorador,
            @RequestParam(required = false) String nombreClienteFinal,
            @RequestParam(required = false) String fechaInicio,
            @RequestParam(required = false) String telefono,
            // Precio mayorista y descuento de todo el pedido
            @RequestParam(required = false, defaultValue = "false") boolean mayorista,
            @RequestParam(required = false, defaultValue = "false") boolean hacerDescuento,
            @RequestParam(required = false) String descuentoTipo,
            @RequestParam(required = false) String descuentoValor,
            // Las listas de persianas (descripciones, anchos…) y de rieles (rielDescripciones, rielAltura…)
            // se leen directo de "request": así una casilla vacía (el alto del riel, que es opcional) o una
            // descripción con coma no descuadran las filas. (Spring, cuando llega un solo valor, lo parte por
            // las comas y un valor vacío lo vuelve una lista vacía.)
            HttpServletRequest request,
            // Venta directa
            @RequestParam(required = false) String ventaDescripcion,
            @RequestParam(required = false, defaultValue = "false") boolean guardarPrecios,
            @RequestParam Map<String, String> allParams,
            RedirectAttributes redirectAttributes) {

        if (nombreDecorador == null || nombreDecorador.isBlank()
                || nombreClienteFinal == null || nombreClienteFinal.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Escribe el distribuidor y el cliente del pedido.");
            return "redirect:/taller/nuevo";
        }
        String decorador = nombreDecorador.trim();
        String cliente = nombreClienteFinal.trim();
        LocalDateTime fechaInicioElegida = parsearFechaInicio(fechaInicio);

        // ── Leer todo ──
        List<Pedido> fabricados = new ArrayList<>();                     // persianas primero, luego rieles
        List<InventarioServicio.SeleccionManual> selecciones = new ArrayList<>();   // solo de las persianas
        int persianas;
        try {
            armarPersianas(decorador, cliente, fechaInicioElegida,
                    textos(request, "descripciones"), enteros(request, "cantidades"),
                    decimales(request, "anchos", "El ancho de la persiana"),
                    decimales(request, "alturas", "El alto de la persiana"),
                    textos(request, "colores"), textos(request, "mandos"),
                    allParams, fabricados, selecciones);
            persianas = fabricados.size();
            armarRieles(decorador, cliente, fechaInicioElegida,
                    textos(request, "rielDescripciones"), enteros(request, "rielCantidades"),
                    textos(request, "rielAnchos"), textos(request, "rielAlturas"),
                    allParams, "riel", fabricados);
        } catch (ErrorFormulario e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/taller/nuevo";
        }
        int rieles = fabricados.size() - persianas;
        // Precio de cada persiana (con o sin cabezal) y de cada riel, normal o mayorista
        ponerPreciosVenta(fabricados, mayorista);

        // Datos de todo el pedido: teléfono, precio mayorista y descuento
        OrdenPedido datos = new OrdenPedido();
        datos.setTelefono(telefono != null && !telefono.isBlank() ? telefono.trim() : null);
        datos.setMayorista(mayorista);
        if (hacerDescuento) {
            Double valorDescuento = numeroONulo(descuentoValor);
            boolean porcentaje = !OrdenPedido.DESCUENTO_VALOR.equals(descuentoTipo);
            if (valorDescuento == null || valorDescuento <= 0) {
                redirectAttributes.addFlashAttribute("error", "Marcaste descuento pero no escribiste cuánto. No se guardó nada.");
                return "redirect:/taller/nuevo";
            }
            if (porcentaje && valorDescuento > 100) {
                redirectAttributes.addFlashAttribute("error", "El descuento no puede pasar del 100 %. No se guardó nada.");
                return "redirect:/taller/nuevo";
            }
            datos.setDescuentoTipo(porcentaje ? OrdenPedido.DESCUENTO_PORCENTAJE : OrdenPedido.DESCUENTO_VALOR);
            datos.setDescuentoValor(valorDescuento);
        }

        VentaLeida venta = leerVentaDirecta(allParams);
        boolean hayVenta = !(venta.telas.isEmpty() && venta.insumos.isEmpty() && venta.libres.isEmpty());
        List<InventarioServicio.ExtraInsumo> extras = leerExtrasComoLista(allParams);

        if (fabricados.isEmpty() && !hayVenta) {
            redirectAttributes.addFlashAttribute("error",
                    "El pedido está vacío: agrega al menos una persiana, un riel o algo de venta directa.");
            return "redirect:/taller/nuevo";
        }

        // ── 1) Plan de persianas y rieles juntos (todavía no se toca el inventario) ──
        List<InventarioServicio.PlanPedido> planes = new ArrayList<>();
        try {
            if (!fabricados.isEmpty()) planes = inventarioServicio.planificarLote(fabricados, selecciones);
            inventarioServicio.verificarExtras(extras);
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            redirectAttributes.addFlashAttribute("error", "No se guardó nada: " + e.getMessage());
            return "redirect:/taller/nuevo";
        }

        // ── 2) Guardar y descontar. Si algo falla, se deshace TODO ──
        List<Pedido> todos = new ArrayList<>(fabricados);
        try {
            for (Pedido p : fabricados) pedidoRepository.save(p);
            inventarioServicio.aplicarPlanes(planes);
            if (hayVenta) {
                String desc = ventaDescripcion != null && !ventaDescripcion.isBlank() ? ventaDescripcion.trim() : "Venta directa";
                todos.add(crearVentaDirecta(decorador, cliente, desc, venta, fechaInicioElegida));
            }
            asignarOrden(todos);
            inventarioServicio.procesarExtras(todos.get(0), extras);
            ponerPreciosExtras(datos, extras);
            datos.setId(todos.get(0).getOrdenClave());
            ordenServicio.guardarDatos(datos);
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            deshacerTransaccion();
            redirectAttributes.addFlashAttribute("error", "No se guardó nada: " + e.getMessage());
            return "redirect:/taller/nuevo";
        }

        int preciosNuevos = (hayVenta && guardarPrecios) ? guardarPreciosVenta(venta, mayorista) : 0;
        double subtotal = OrdenServicio.totalVenta(todos) + datos.getValorExtras();
        double total = subtotal - datos.descuentoSobre(subtotal);

        List<String> partes = new ArrayList<>();
        if (persianas > 0) partes.add(persianas + (persianas == 1 ? " persiana" : " persianas"));
        if (rieles > 0) partes.add(rieles + (rieles == 1 ? " riel" : " rieles"));
        if (hayVenta) partes.add("venta directa");
        redirectAttributes.addFlashAttribute("mensaje", "Pedido #" + todos.get(0).getOrdenClave() + " guardado: "
                + unirConY(partes) + (mayorista ? " (precio distribuidor)" : "")
                + ". Valor total: " + plata(total)
                + (datos.isTieneDescuento() ? " (con " + datos.getTextoDescuento() + " de descuento)" : "")
                + ". Todo el material quedó descontado."
                + (preciosNuevos > 0 ? " Se guardaron " + preciosNuevos + " precio(s) nuevo(s) como estándar." : ""));
        return "redirect:/taller/pedidos";
    }

    /** Arma las persianas (sin guardar). Agrega a "salida" un pedido por unidad y su selección manual. */
    private void armarPersianas(String nombreDecorador, String nombreClienteFinal, LocalDateTime fechaInicioElegida,
                                List<String> descripciones, List<Integer> cantidades, List<Double> anchos,
                                List<Double> alturas, List<String> colores, List<String> mandos,
                                Map<String, String> allParams, List<Pedido> salida,
                                List<InventarioServicio.SeleccionManual> selecciones) {
        int n = anchos.size();
        if (cantidades.size() != n || alturas.size() != n ||
            colores.size()   != n || mandos.size()   != n ||
            descripciones.size() != n) {
            throw new ErrorFormulario("Error al leer el formulario: verifica que todas las persianas estén completas.");
        }

        for (int i = 0; i < n; i++) {
            boolean tieneCabezal    = leerBooleanoFila(allParams, "cabezales",       i, false);
            boolean usaPitilloPesa  = leerBooleanoFila(allParams, "usaPitilloPesa",  i, true);
            boolean usaConectorTope = leerBooleanoFila(allParams, "usaConectorTope", i, true);
            String tipoTuboManual   = leerTextoOpcionalFila(allParams, "tipoTuboManual", i);
            String tipoControlManual = leerTextoOpcionalFila(allParams, "tipoControlManual", i);
            String colorPerfil = Pedido.normalizarColor(leerTextoOpcionalFila(allParams, "colorPerfil", i), Pedido.COLORES_PERFIL);
            String colorCadenilla = Pedido.normalizarColor(leerTextoOpcionalFila(allParams, "colorCadenilla", i), Pedido.COLORES_CADENILLA);
            boolean enrolladoContrario = leerBooleanoFila(allParams, "enrolladoContrario", i, false);
            Integer idSoportesUnion = leerIdOpcionalFila(allParams, "soportesUnion", i);
            int soportesUnion = limitarSoportesUnion(idSoportesUnion != null ? idSoportesUnion : 0);

            InventarioServicio.SeleccionManual seleccion = new InventarioServicio.SeleccionManual();
            seleccion.rolloTelaId    = leerIdOpcionalFila(allParams, "rolloManual",   i);
            seleccion.retazoTelaId   = leerIdOpcionalFila(allParams, "retazoManual",  i);
            seleccion.piezaTuboId    = leerIdOpcionalFila(allParams, "tuboManual",    i);
            seleccion.piezaCabezalId = tieneCabezal ? leerIdOpcionalFila(allParams, "cabezalManual", i) : null;
            seleccion.piezaPesaId    = leerIdOpcionalFila(allParams, "pesaManual",    i);
            seleccion.piezaCuerdaId  = leerIdOpcionalFila(allParams, "cuerdaManual",  i);
            seleccion.piezaPitilloId = usaPitilloPesa ? leerIdOpcionalFila(allParams, "pitilloManual", i) : null;

            if (seleccion.rolloTelaId != null && seleccion.retazoTelaId != null) {
                seleccion.retazoTelaId = null;
            }

            int cantidad = Math.max(1, cantidades.get(i) != null ? cantidades.get(i) : 1);
            for (int j = 0; j < cantidad; j++) {
                Pedido p = new Pedido();
                p.setNombreDecorador(nombreDecorador);
                p.setNombreClienteFinal(nombreClienteFinal);
                p.setDescripcion(cantidad > 1
                    ? descripciones.get(i) + " (" + (j + 1) + "/" + cantidad + ")"
                    : descripciones.get(i));
                p.setAncho(anchos.get(i));
                p.setAltura(alturas.get(i));
                p.setColorTelaDeseado(colores.get(i));
                p.setLadoControl(mandos.get(i));
                p.setCantidad(1);
                p.setUsaCabezal(tieneCabezal);
                p.setUsaPitilloPesa(usaPitilloPesa);
                p.setUsaConectorTope(usaConectorTope);
                p.setTuboManualElegido(tipoTuboManual);
                p.setControlManualElegido(tipoControlManual);
                p.setColorPerfil(colorPerfil);
                p.setColorCadenilla(colorCadenilla);
                p.setEnrolladoContrario(enrolladoContrario);
                p.setSoportesUnionIntermedio(soportesUnion);
                if (fechaInicioElegida != null) {
                    p.setFechaCreacion(fechaInicioElegida);
                }
                p.calcularFichaTecnica();
                p.calcularEstadoGeneral();
                p.setPrecioVentaM2(precioVentaServicio.precioPersianaM2(p.getAnchoComercialUsado(), tieneCabezal, false));
                salida.add(p);
                selecciones.add(seleccion);
            }
        }
    }

    /**
     * Arma los rieles de onda serena (sin guardar).
     * prefijo "" = formulario viejo (usaPolea[0], bastonElegido[0]…); "riel" = pedido completo
     * (rielUsaPolea[0], rielBastonElegido[0]…), para que no se crucen con los campos de las persianas.
     */
    private void armarRieles(String nombreDecorador, String nombreClienteFinal, LocalDateTime fechaInicioElegida,
                             List<String> descripciones, List<Integer> cantidades, List<String> anchos,
                             List<String> alturas, Map<String, String> allParams, String prefijo,
                             List<Pedido> salida) {
        int n = anchos.size();
        if (cantidades.size() != n || alturas.size() != n || descripciones.size() != n) {
            throw new ErrorFormulario("Error al leer el formulario: verifica que todos los rieles estén completos.");
        }
        for (int i = 0; i < n; i++) {
            double ancho;
            try {
                ancho = Double.parseDouble(anchos.get(i).trim().replace(',', '.'));
            } catch (Exception e) {
                throw new ErrorFormulario("El ancho del riel #" + (i + 1) + " no es válido.");
            }
            if (ancho <= 0) {
                throw new ErrorFormulario("El ancho del riel #" + (i + 1) + " debe ser mayor a 0.");
            }
            double altura = parsearDoubleSeguro(alturas.get(i), 0.0);

            boolean usaPolea = leerBooleanoFila(allParams, campo(prefijo, "usaPolea"), i, false);
            String bastonElegido = leerTextoOpcionalFila(allParams, campo(prefijo, "bastonElegido"), i);
            String ladoApertura = leerTextoOpcionalFila(allParams, campo(prefijo, "ladoApertura"), i);

            int cantidad = cantidades.get(i) != null ? cantidades.get(i) : 1;
            for (int j = 0; j < Math.max(cantidad, 1); j++) {
                Pedido p = new Pedido();
                p.setTipo("RIEL_ONDA_SERENA");
                p.setNombreDecorador(nombreDecorador);
                p.setNombreClienteFinal(nombreClienteFinal);
                p.setDescripcion(cantidad > 1
                        ? descripciones.get(i) + " (" + (j + 1) + "/" + cantidad + ")"
                        : descripciones.get(i));
                p.setAncho(ancho);
                p.setAltura(altura);
                p.setUsaPolea(usaPolea);
                p.setUsaCabezal(false);
                p.setUsaPitilloPesa(false);
                p.setUsaConectorTope(false);
                if (fechaInicioElegida != null) {
                    p.setFechaCreacion(fechaInicioElegida);
                }
                p.calcularFichaTecnica();
                p.calcularEstadoGeneral();
                p.setBastonElegido(bastonElegido);
                p.setLadoApertura(ladoApertura);
                ponerPrecioRiel(p, true);   // precio por metro de ancho (Precios de venta)
                salida.add(p);
            }
        }
    }

    /**
     * Todos los productos guardados juntos quedan con el MISMO número de pedido, y ese número es
     * CONSECUTIVO (954, 955, 956…): ya no salta según cuántas persianas lleve cada pedido.
     * (Los pedidos viejos conservan su número de siempre.)
     */
    private void asignarOrden(List<Pedido> pedidos) {
        if (pedidos.isEmpty()) return;
        synchronized (OrdenServicio.class) {
            List<Integer> ids = new ArrayList<>();
            for (Pedido p : pedidos) ids.add(p.getId());
            int orden = ordenServicio.siguienteNumeroPedido(ids);
            for (Pedido p : pedidos) {
                p.setOrdenId(orden);
                pedidoRepository.save(p);
            }
        }
    }

    /**
     * Precio de venta de cada persiana (valor del m² según rollo y si lleva cabezal) y de cada riel
     * (valor por metro, con polea o con bastón), de la lista normal o de la mayorista.
     */
    private void ponerPreciosVenta(List<Pedido> pedidos, boolean mayorista) {
        for (Pedido p : pedidos) {
            if (p.isVentaDirecta()) continue;
            if (p.isRielOndaSerena()) {
                ponerPrecioRiel(p, true, mayorista);
            } else {
                p.setPrecioVentaM2(precioVentaServicio.precioPersianaM2(p.getAnchoComercialUsado(),
                        Boolean.TRUE.equals(p.getUsaCabezal()), mayorista));
            }
        }
    }

    /** 1234567 → "$1.234.567". */
    private static String plata(double v) {
        return "$" + String.format(java.util.Locale.of("es", "CO"), "%,.0f", v);
    }

    /** "usaPolea" con prefijo "riel" → "rielUsaPolea". */
    private static String campo(String prefijo, String nombre) {
        if (prefijo == null || prefijo.isEmpty()) return nombre;
        return prefijo + Character.toUpperCase(nombre.charAt(0)) + nombre.substring(1);
    }

    private static <T> List<T> vacia(List<T> lista) {
        return lista != null ? lista : new ArrayList<>();
    }

    /** Todos los valores del campo, tal cual llegaron (también los vacíos), en orden. */
    private static List<String> textos(HttpServletRequest request, String nombre) {
        String[] v = request.getParameterValues(nombre);
        List<String> r = new ArrayList<>();
        if (v != null) for (String x : v) r.add(x != null ? x.trim() : "");
        return r;
    }

    /** Cantidades: vacío o malo = null (se toma como 1). */
    private static List<Integer> enteros(HttpServletRequest request, String nombre) {
        List<Integer> r = new ArrayList<>();
        for (String x : textos(request, nombre)) {
            try {
                r.add(x.isEmpty() ? null : Integer.parseInt(x));
            } catch (NumberFormatException e) {
                r.add(null);
            }
        }
        return r;
    }

    /** Medidas obligatorias ("1,5" o "1.5"). Si una está vacía o mala, avisa cuál. */
    private static List<Double> decimales(HttpServletRequest request, String nombre, String queEs) {
        List<Double> r = new ArrayList<>();
        int i = 0;
        for (String x : textos(request, nombre)) {
            i++;
            Double v = numeroONulo(x);
            if (v == null || v <= 0) throw new ErrorFormulario(queEs + " #" + i + " está vacío o no es válido.");
            r.add(v);
        }
        return r;
    }

    /** "a, b y c". */
    private static String unirConY(List<String> partes) {
        if (partes.isEmpty()) return "";
        if (partes.size() == 1) return partes.get(0);
        return String.join(", ", partes.subList(0, partes.size() - 1)) + " y " + partes.get(partes.size() - 1);
    }

    /**
     * Marca la transacción para que se deshaga todo lo que se alcanzó a hacer
     * (pedidos guardados, material descontado). Se usa cuando algo falla a mitad
     * de camino y la respuesta igual es un redirect normal.
     */
    private void deshacerTransaccion() {
        try {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        } catch (Exception sinTransaccion) {
            // No hay transacción activa: no hay nada que deshacer.
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // VENTA DIRECTA
    // ═══════════════════════════════════════════════════════════════

    /**
     * Venta directa: tela por ancho × alto e insumos, cada uno con su precio.
     *  - Todo se planea junto antes de tocar el inventario: si algo no alcanza no se guarda nada.
     *  - La tela busca primero un retazo que sirva y si no, el rollo más gastado que alcance.
     *  - Los insumos por medida se cortan de una pieza que alcance, o de varias si ninguna alcanza sola.
     *  - Si "guardarPrecios" viene marcado, los precios escritos quedan como el nuevo estándar.
     */
    @PostMapping("/guardar-venta-directa")
    @org.springframework.transaction.annotation.Transactional
    public String guardarVentaDirecta(
            @RequestParam String nombreClienteFinal,
            @RequestParam(required = false) String descripcion,
            @RequestParam(required = false, defaultValue = "false") boolean guardarPrecios,
            @RequestParam Map<String, String> allParams,
            RedirectAttributes redirectAttributes) {

        if (nombreClienteFinal == null || nombreClienteFinal.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Debes indicar el cliente de la venta directa.");
            return "redirect:/taller/nuevo";
        }

        VentaLeida venta = leerVentaDirecta(allParams);
        if (venta.telas.isEmpty() && venta.insumos.isEmpty() && venta.libres.isEmpty()) {
            redirectAttributes.addFlashAttribute("error",
                    "Agrega al menos una tela o un insumo para registrar la venta.");
            return "redirect:/taller/nuevo";
        }

        Pedido pedido;
        try {
            pedido = crearVentaDirecta("Venta Directa", nombreClienteFinal.trim(),
                    descripcion != null ? descripcion.trim() : "", venta, null);
            asignarOrden(List.of(pedido));
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            deshacerTransaccion();
            redirectAttributes.addFlashAttribute("error", "No se guardó la venta: " + e.getMessage());
            return "redirect:/taller/nuevo";
        }

        int preciosNuevos = guardarPrecios ? guardarPreciosVenta(venta, false) : 0;

        redirectAttributes.addFlashAttribute("mensaje", "Venta directa registrada correctamente."
                + (preciosNuevos > 0 ? " Se guardaron " + preciosNuevos + " precio(s) nuevo(s) como estándar." : ""));
        return "redirect:/taller/imprimir/" + pedido.getId();
    }

    /**
     * Guarda una venta directa: planea con el inventario COMO ESTÁ AHORA (si ya se descontaron
     * persianas o rieles de la misma orden, ya no cuentan), descuenta y guarda lo vendido con precio.
     * Si algo no alcanza lanza MaterialInsuficienteException (y quien la llama deshace todo).
     */
    private Pedido crearVentaDirecta(String decorador, String cliente, String descripcion,
                                     VentaLeida venta, LocalDateTime fechaInicio) {
        InventarioServicio.PlanVenta plan = inventarioServicio.planificarVentaDirecta(venta.telas, venta.insumos, true);

        Pedido pedido = new Pedido();
        pedido.setTipo("VENTA_DIRECTA");
        pedido.setNombreDecorador(decorador);
        pedido.setNombreClienteFinal(cliente);
        pedido.setDescripcion(descripcion != null ? descripcion : "");
        pedido.setUsaCabezal(false);
        pedido.setUsaPitilloPesa(false);
        pedido.setUsaConectorTope(false);
        pedido.setEnsamblado(true);
        pedido.setDespachado(true);
        if (fechaInicio != null) pedido.setFechaCreacion(fechaInicio);
        pedido.calcularEstadoGeneral();

        pedidoRepository.save(pedido);
        inventarioServicio.aplicarVentaDirecta(pedido, plan);
        inventarioServicio.procesarExtras(pedido, venta.libres);

        // Lo vendido, con precio
        double total = 0;
        for (VentaDirectaLinea l : construirLineasVenta(pedido.getId(), venta)) {
            ventaDirectaLineaRepository.save(l);
            total += l.getTotal();
        }
        pedido.setTotalVenta(total);
        pedidoRepository.save(pedido);
        return pedido;
    }

    /**
     * Precio del riel: valor por metro de ancho de "Precios de venta" (con polea o con bastón).
     * Devuelve true si cambió (para guardar). Si todavía no hay precio puesto, no toca nada.
     */
    private boolean ponerPrecioRiel(Pedido p, boolean aunqueYaTenga) {
        return ponerPrecioRiel(p, aunqueYaTenga, false);
    }

    /** Igual, pero de la lista mayorista si "mayorista" (si el mayorista está vacío, el normal). */
    private boolean ponerPrecioRiel(Pedido p, boolean aunqueYaTenga, boolean mayorista) {
        if (!p.isRielOndaSerena()) return false;
        if (!aunqueYaTenga && p.getPrecioRielMetro() != null && p.getPrecioRielMetro() > 0) return false;
        Double v = precioVentaServicio.precioRielMetro(Boolean.TRUE.equals(p.getUsaPolea()), mayorista);
        if (v == null || v <= 0) return false;
        if (v.equals(p.getPrecioRielMetro())) return false;
        p.setPrecioRielMetro(v);
        return true;
    }

    /** Vista previa de la venta directa: qué se corta de dónde y cómo queda el inventario. No descuenta nada. */
    @PostMapping("/previsualizar-venta-directa")
    @ResponseBody
    public InventarioServicio.VistaVenta previsualizarVentaDirecta(@RequestParam Map<String, String> allParams) {
        VentaLeida venta = leerVentaDirecta(allParams);
        return inventarioServicio.previsualizarVentaDirecta(venta.telas, venta.insumos);
    }

    /** Lo que trae el formulario de venta directa, ya separado. */
    static class VentaLeida {
        final List<InventarioServicio.ItemTelaVenta> telas = new ArrayList<>();
        /** Insumos del catálogo (se descuentan). */
        final List<InventarioServicio.ExtraInsumo> insumos = new ArrayList<>();
        /** Insumos escritos a mano (no se descuentan, solo quedan registrados). */
        final List<InventarioServicio.ExtraInsumo> libres = new ArrayList<>();
        /** Nombre y forma de venta de cada insumo del catálogo, por id. */
        final Map<Integer, Insumo> catalogo = new HashMap<>();
    }

    VentaLeida leerVentaDirecta(Map<String, String> allParams) {
        VentaLeida v = new VentaLeida();

        // Telas: ventaTelaColor[i], ventaTelaAnchoCorte[i], ventaTelaAltoCorte[i], ventaTelaFuente[i], ventaTelaPrecioMetro[i]
        for (int i = 0; i < 200; i++) {
            if (!allParams.containsKey("ventaTelaAnchoCorte[" + i + "]")) {
                if (i > 0 && !allParams.containsKey("ventaTelaAnchoCorte[" + (i + 1) + "]")) break;
                continue;
            }
            double ancho = numero(allParams.get("ventaTelaAnchoCorte[" + i + "]"));
            double alto = numero(allParams.get("ventaTelaAltoCorte[" + i + "]"));
            if (ancho <= 0 && alto <= 0) continue;

            InventarioServicio.ItemTelaVenta it = new InventarioServicio.ItemTelaVenta();
            it.color = allParams.getOrDefault("ventaTelaColor[" + i + "]", "").trim();
            it.anchoCorte = ancho;
            it.altoCorte = alto;
            String fuente = allParams.getOrDefault("ventaTelaFuente[" + i + "]", "auto").trim();
            if (fuente.startsWith("rollo-")) it.rolloId = parsearIdManual(fuente.substring(6));
            if (fuente.startsWith("retazo-")) it.retazoId = parsearIdManual(fuente.substring(7));
            it.precioM2 = numeroONulo(allParams.get("ventaTelaPrecioMetro[" + i + "]"));
            v.telas.add(it);
        }

        // Insumos: ventaInsumoId[i], ventaInsumoCantidad[i], ventaInsumoPieza[i], ventaInsumoNombreLibre[i], ventaInsumoPrecio[i]
        for (int i = 0; i < 200; i++) {
            if (!allParams.containsKey("ventaInsumoCantidad[" + i + "]")) {
                if (i > 0 && !allParams.containsKey("ventaInsumoCantidad[" + (i + 1) + "]")) break;
                continue;
            }
            double cantidad = numero(allParams.get("ventaInsumoCantidad[" + i + "]"));
            if (cantidad <= 0) continue;

            InventarioServicio.ExtraInsumo ex = new InventarioServicio.ExtraInsumo();
            ex.cantidad = cantidad;
            ex.precio = numeroONulo(allParams.get("ventaInsumoPrecio[" + i + "]"));
            String idTexto = allParams.getOrDefault("ventaInsumoId[" + i + "]", "").trim();
            Integer insumoId = "libre".equalsIgnoreCase(idTexto) ? null : parsearIdManual(idTexto);
            if (insumoId == null) {
                ex.nombreLibre = allParams.getOrDefault("ventaInsumoNombreLibre[" + i + "]", "").trim();
                v.libres.add(ex);
                continue;
            }
            Insumo insumo = v.catalogo.computeIfAbsent(insumoId, k -> insumoRepository.findById(k).orElse(null));
            ex.insumoId = insumoId;
            if (insumo != null && Boolean.TRUE.equals(insumo.getTieneMedida())) {
                ex.piezaId = parsearIdManual(allParams.get("ventaInsumoPieza[" + i + "]"));
            }
            v.insumos.add(ex);
        }
        return v;
    }

    /** Una línea por cada cosa vendida, con su precio y su total. */
    private List<VentaDirectaLinea> construirLineasVenta(int pedidoId, VentaLeida v) {
        List<VentaDirectaLinea> lineas = new ArrayList<>();
        int orden = 0;
        for (InventarioServicio.ItemTelaVenta it : v.telas) {
            VentaDirectaLinea l = new VentaDirectaLinea();
            l.setPedidoId(pedidoId);
            l.setOrden(orden++);
            l.setTipo("TELA");
            l.setDescripcion("Tela " + it.color);
            l.setMedida(dos(it.anchoCorte) + " × " + dos(it.altoCorte) + " m");
            l.setCantidad(Math.round(it.anchoCorte * it.altoCorte * 1000.0) / 1000.0);
            l.setUnidad("m²");
            double precio = it.precioM2 != null ? it.precioM2 : 0.0;
            l.setPrecioUnitario(precio);
            l.setTotal(Math.round(l.getCantidad() * precio));
            lineas.add(l);
        }
        for (InventarioServicio.ExtraInsumo ex : v.insumos) {
            Insumo insumo = v.catalogo.get(ex.insumoId);
            boolean porMedida = insumo != null && Boolean.TRUE.equals(insumo.getTieneMedida());
            VentaDirectaLinea l = new VentaDirectaLinea();
            l.setPedidoId(pedidoId);
            l.setOrden(orden++);
            l.setTipo("INSUMO");
            l.setDescripcion(insumo != null ? insumo.getNombre() : "Insumo #" + ex.insumoId);
            l.setCantidad(ex.cantidad);
            l.setUnidad(porMedida ? "m" : "und.");
            l.setMedida("");
            double precio = ex.precio != null ? ex.precio : 0.0;
            l.setPrecioUnitario(precio);
            l.setTotal(Math.round(ex.cantidad * precio));
            lineas.add(l);
        }
        for (InventarioServicio.ExtraInsumo ex : v.libres) {
            VentaDirectaLinea l = new VentaDirectaLinea();
            l.setPedidoId(pedidoId);
            l.setOrden(orden++);
            l.setTipo("LIBRE");
            l.setDescripcion(ex.nombreLibre != null && !ex.nombreLibre.isBlank() ? ex.nombreLibre : "Otro");
            l.setCantidad(ex.cantidad);
            l.setUnidad("und.");
            l.setMedida("");
            double precio = ex.precio != null ? ex.precio : 0.0;
            l.setPrecioUnitario(precio);
            l.setTotal(Math.round(ex.cantidad * precio));
            lineas.add(l);
        }
        return lineas;
    }

    /**
     * Guarda como nuevo estándar los precios de tela (por ancho de rollo) e insumos que se escribieron.
     * Si el pedido es a precio mayorista, se guardan en la lista mayorista.
     */
    private int guardarPreciosVenta(VentaLeida v, boolean mayorista) {
        String usuario = usuarioActual();
        int cambiados = 0;
        for (InventarioServicio.ItemTelaVenta it : v.telas) {
            if (it.precioM2 == null || it.precioM2 <= 0) continue;
            // El alto va a lo ancho del rollo (si no cabe, se corta girado)
            double altoEnRollo = it.altoCorte <= 3.0 + 0.001 ? it.altoCorte : it.anchoCorte;
            double anchoRollo = PrecioVentaServicio.anchoComercialPara(altoEnRollo);
            if (precioVentaServicio.guardar(PrecioVentaServicio.clave(PrecioVentaServicio.claveTela(anchoRollo), mayorista),
                    PrecioVentaServicio.nombre(PrecioVentaServicio.nombreTela(anchoRollo), mayorista), it.precioM2, usuario)) cambiados++;
        }
        for (InventarioServicio.ExtraInsumo ex : v.insumos) {
            if (ex.precio == null || ex.precio <= 0) continue;
            Insumo insumo = v.catalogo.get(ex.insumoId);
            String nombre = insumo != null
                    ? insumo.getNombre() + (Boolean.TRUE.equals(insumo.getTieneMedida()) ? " (por metro)" : " (por unidad)")
                    : "Insumo #" + ex.insumoId;
            if (precioVentaServicio.guardar(PrecioVentaServicio.clave(PrecioVentaServicio.claveInsumo(ex.insumoId), mayorista),
                    PrecioVentaServicio.nombre(nombre, mayorista), ex.precio, usuario)) cambiados++;
        }
        return cambiados;
    }

    private String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "";
    }

    /** "1,5" o "1.5" → 1.5; vacío o malo → 0. */
    private static double numero(String texto) {
        Double v = numeroONulo(texto);
        return v != null ? v : 0.0;
    }

    private static Double numeroONulo(String texto) {
        if (texto == null) return null;
        String t = texto.replace("$", "").replace(" ", "").trim();
        if (t.isEmpty()) return null;
        if (t.contains(",") && !t.contains(".")) t = t.replace(',', '.');
        try {
            double v = Double.parseDouble(t);
            return Double.isNaN(v) || Double.isInfinite(v) ? null : v;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String dos(double v) {
        return String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    private List<InventarioServicio.ExtraInsumo> leerExtrasComoLista(Map<String, String> allParams) {
        List<InventarioServicio.ExtraInsumo> lista = new ArrayList<>();
        int i = 0;
        while (allParams.containsKey("extraCantidad[" + i + "]")) {
            String cantidadStr = allParams.getOrDefault("extraCantidad[" + i + "]", "").trim();
            String insumoIdStr = allParams.getOrDefault("extraInsumoId[" + i + "]", "").trim();
            String nombreLibre = allParams.getOrDefault("extraNombreLibre[" + i + "]", "").trim();
            String piezaIdStr  = allParams.getOrDefault("extraPiezaId[" + i + "]", "auto").trim();
            Double precio      = numeroONulo(allParams.get("extraPrecio[" + i + "]"));
            i++;
            if (cantidadStr.isEmpty()) continue;
            double cantidad;
            try { cantidad = Double.parseDouble(cantidadStr.replace(',', '.')); } catch (NumberFormatException e) { continue; }
            if (cantidad <= 0) continue;

            InventarioServicio.ExtraInsumo ex = new InventarioServicio.ExtraInsumo();
            ex.cantidad = cantidad;
            ex.nombreLibre = nombreLibre;
            if (!insumoIdStr.isEmpty() && !insumoIdStr.equals("libre")) {
                try { ex.insumoId = Integer.parseInt(insumoIdStr); } catch (NumberFormatException ignored) {}
            }
            ex.piezaId = parsearIdManual(piezaIdStr);
            ex.precio = precio != null && precio > 0 ? precio : null;
            lista.add(ex);
        }
        return lista;
    }

    /** Lo que se cobra por los insumos adicionales: suma de cantidad × precio. */
    private static double totalDeExtras(List<InventarioServicio.ExtraInsumo> extras) {
        double t = 0;
        if (extras != null) for (InventarioServicio.ExtraInsumo ex : extras) {
            if (ex.precio != null && ex.precio > 0) t += Math.round(ex.cantidad * ex.precio);
        }
        return t;
    }

    /** Guarda en la orden el total y el precio de cada insumo adicional. */
    private static void ponerPreciosExtras(OrdenPedido datos, List<InventarioServicio.ExtraInsumo> extras) {
        StringBuilder sb = new StringBuilder();
        if (extras != null) for (InventarioServicio.ExtraInsumo ex : extras) {
            if (ex.precio == null || ex.precio <= 0) continue;
            if (sb.length() > 0) sb.append(';');
            sb.append(OrdenPedido.claveExtra(ex.insumoId, ex.nombreLibre)).append('=').append(ex.precio);
        }
        String texto = sb.toString();
        datos.setPreciosExtras(texto.isEmpty() ? null : (texto.length() > 2000 ? texto.substring(0, 2000) : texto));
        double total = totalDeExtras(extras);
        datos.setTotalExtras(total > 0 ? total : null);
    }

    private double parsearDoubleSeguro(String texto, double porDefecto) {
        if (texto == null || texto.isBlank()) return porDefecto;
        try { return Double.parseDouble(texto.trim().replace(',', '.')); } catch (NumberFormatException e) { return porDefecto; }
    }

    // ═══════════════════════════════════════════════════════════════
    // RIEL DE ONDA SERENA — creación (MULTI-FILA: varios rieles distintos
    // en una sola orden, cada uno con su propio ancho/alto/polea/bastón)
    // ═══════════════════════════════════════════════════════════════

    @PostMapping("/guardar-riel-onda")
    @org.springframework.transaction.annotation.Transactional
    public String guardarRielOnda(
            @RequestParam String nombreDecorador,
            @RequestParam String nombreClienteFinal,
            @RequestParam List<String> descripciones,
            @RequestParam List<Integer> cantidades,
            @RequestParam List<String> anchos,
            @RequestParam List<String> alturas,
            @RequestParam(required = false) String fechaInicio,
            @RequestParam Map<String, String> allParams,
            RedirectAttributes redirectAttributes) {

        LocalDateTime fechaInicioElegida = parsearFechaInicio(fechaInicio);

        if (nombreDecorador == null || nombreDecorador.isBlank()
                || nombreClienteFinal == null || nombreClienteFinal.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Debes indicar distribuidor y cliente.");
            return "redirect:/taller/nuevo";
        }

        List<Pedido> pedidosDelLote = new ArrayList<>();
        try {
            armarRieles(nombreDecorador, nombreClienteFinal, fechaInicioElegida, descripciones, cantidades,
                    anchos, alturas, allParams, "", pedidosDelLote);
        } catch (ErrorFormulario e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/taller/nuevo";
        }

        if (pedidosDelLote.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Agrega al menos un riel para guardar.");
            return "redirect:/taller/nuevo";
        }

        // Plan de corte de todos los rieles juntos: cada uno corta de lo que dejó el anterior.
        List<InventarioServicio.PlanPedido> planes;
        try {
            planes = inventarioServicio.planificarLote(pedidosDelLote, null);
            List<InventarioServicio.ExtraInsumo> extras = leerExtrasComoLista(allParams);
            inventarioServicio.verificarExtras(extras);
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/taller/nuevo";
        }

        try {
            for (Pedido p : pedidosDelLote) {
                pedidoRepository.save(p);
            }
            inventarioServicio.aplicarPlanes(planes);
            asignarOrden(pedidosDelLote);
            procesarExtras(pedidosDelLote.get(0), allParams);
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            deshacerTransaccion();
            redirectAttributes.addFlashAttribute("error", "No se guardó nada: " + e.getMessage());
            return "redirect:/taller/nuevo";
        }

        redirectAttributes.addFlashAttribute("mensaje",
                pedidosDelLote.size() + " pedido(s) de Riel de Onda Serena creados correctamente.");
        return "redirect:/taller/pedidos";
    }

    // ─── Editar un producto ──────────────────────────────────────────────
    // Las pantallas viejas de editar un solo producto (editar_pedido / editar_pedido_riel) ya no existen:
    // todo se edita junto en "Editar pedido". Si alguien llega con un enlace viejo, se le lleva ahí.
    @GetMapping("/editar/{id}")
    public String mostrarFormularioEditar(@PathVariable("id") int id, RedirectAttributes redirectAttributes) {
        Pedido pedido = pedidoRepository.findById(id).orElse(null);
        if (pedido == null) {
            redirectAttributes.addFlashAttribute("error", "Ese pedido ya no existe.");
            return "redirect:/taller/pedidos";
        }
        return "redirect:/taller/editar-orden/" + pedido.getOrdenClave();
    }

    // ═══════════════════════════════════════════════════════════════
    // INSUMOS EXTRAS
    // ═══════════════════════════════════════════════════════════════

    /**
     * Insumos extra del formulario: se descuentan con el servicio, que los deja anotados
     * con su insumo y su pieza. Así, al editar o eliminar el pedido, vuelven al inventario.
     */
    private void procesarExtras(Pedido pedido, Map<String, String> allParams) {
        inventarioServicio.procesarExtras(pedido, leerExtrasComoLista(allParams));
    }

    // ─── Helpers de lectura de formulario ────────────────────────────────
    private boolean leerBooleanoFila(Map<String, String> allParams, String nombreCampo, int indice, boolean porDefecto) {
        String clave = nombreCampo + "[" + indice + "]";
        if (!allParams.containsKey(clave)) return porDefecto;
        return "true".equals(allParams.get(clave));
    }

    private String leerTextoOpcionalFila(Map<String, String> allParams, String nombreCampo, int indice) {
        String clave = nombreCampo + "[" + indice + "]";
        String texto = allParams.get(clave);
        if (texto == null || texto.isBlank() || "auto".equalsIgnoreCase(texto)) return null;
        return texto.trim();
    }

    private Integer leerIdOpcionalFila(Map<String, String> allParams, String nombreCampo, int indice) {
        String clave = nombreCampo + "[" + indice + "]";
        String texto = allParams.get(clave);
        if (texto == null || texto.isBlank() || "auto".equalsIgnoreCase(texto)) return null;
        try { return Integer.parseInt(texto.trim()); } catch (NumberFormatException e) { return null; }
    }

    private Integer parsearIdManual(String valor) {
        if (valor == null || valor.isBlank() || "auto".equalsIgnoreCase(valor.trim())) return null;
        try { return Integer.parseInt(valor.trim()); } catch (NumberFormatException e) { return null; }
    }

    /**
     * Controles que se pueden escoger a mano: los de siempre más cualquier otro
     * insumo del catálogo cuyo nombre empiece por "Control".
     * "Control R24" significa el Paquete de Control R24 completo.
     */
    /**
     * Controles que se pueden escoger a mano en el blackout.
     *  - "Mecanismo R8 A": va solo con tubo R8 (y con tubo R8 siempre va este).
     *  - "Control R8 B" y "Control R16": con tubo R16 o R24 (más Terminal R16).
     *  - "Control R24": el Paquete de Control R24 completo.
     */
    private List<String> opcionesControl() {
        return new ArrayList<>(Arrays.asList("Mecanismo R8 A", "Control R8 B", "Control R16", "Control R24"));
    }

    /** Soportes de unión intermedio: entre 0 y 20. */
    private static int limitarSoportesUnion(int n) {
        return Math.max(0, Math.min(n, 20));
    }

    private String normalizarTuboManual(String valor) {
        if (valor == null || valor.isBlank() || "auto".equalsIgnoreCase(valor.trim())) return null;
        return valor.trim();
    }

    /**
     * Convierte el valor de un <input type="datetime-local"> (formato
     * "yyyy-MM-ddTHH:mm") en LocalDateTime. Si viene vacío o mal formado,
     * devuelve null y el pedido usa la fecha/hora actual como siempre.
     */
    private LocalDateTime parsearFechaInicio(String valor) {
        if (valor == null || valor.isBlank()) return null;
        try {
            return LocalDateTime.parse(valor.trim());
        } catch (Exception e) {
            return null;
        }
    }

    // ─── Actualizar estado ────────────────────────────────────────────────
    @PostMapping("/actualizar/{id}/{accion}")
    public String actualizarEstado(
            @PathVariable("id") int id,
            @PathVariable("accion") String accion,
            @RequestParam(required = false, defaultValue = "Todos") String estadoFiltro,
            RedirectAttributes redirectAttributes) {
        Pedido pedido = pedidoRepository.findById(id).orElseThrow();
        switch (accion.toLowerCase()) {
            case "ensamblado":
                pedido.setEnsamblado(!pedido.getEnsamblado());
                if (!Boolean.TRUE.equals(pedido.getEnsamblado())) {
                    pedido.setDespachado(false);
                }
                break;
            case "despachado":
                if (Boolean.TRUE.equals(pedido.getEnsamblado())) {
                    pedido.setDespachado(!pedido.getDespachado());
                } else {
                    redirectAttributes.addFlashAttribute("error",
                            "¡Error! Primero debes finalizar (ensamblar) el pedido.");
                }
                break;
        }
        pedido.calcularEstadoGeneral();
        pedidoRepository.save(pedido);
        return "redirect:/taller/pedidos?estado=" + estadoFiltro;
    }

    // ─── Imprimir ─────────────────────────────────────────────────────────
    @GetMapping("/imprimir/{id}")
    public String imprimirPedido(@PathVariable("id") int id, Model model) {
        Pedido p = pedidoRepository.findById(id).orElseThrow();
        Map<String, Object> hoja = armarHoja(p, construirNombresAmigables());
        model.addAllAttributes(hoja);
        // Arriba: la orden de pedido con solo este producto. El descuento es de toda la orden,
        // así que solo se aplica si el producto es lo único que tiene su orden.
        int orden = p.getOrdenClave();
        boolean unicoDeSuOrden = ordenServicio.productosDeOrden(orden).size() <= 1;
        ponerOrdenDePedido(model, orden, List.of(p), List.of(hoja), ordenServicio.datosDe(orden), unicoDeSuOrden);
        return "fabrica/imprimir_pedido";
    }

    /**
     * Lo que necesita la "Orden de pedido" impresa (templates/fabrica/imprimir_orden.html, parte
     * "ordenDePedido"): encabezado (distribuidor, cliente, teléfono, fecha), una fila por producto como
     * la hoja de papel, subtotal, descuento, VALOR TOTAL al cliente y el COSTO DE FABRICACIÓN de todo junto.
     *
     * @param ordenCompleta true = son todos los productos de la orden (se aplica el descuento)
     */
    private void ponerOrdenDePedido(Model model, int ordenNumero, List<Pedido> items, List<Map<String, Object>> hojas,
                                    OrdenPedido datos, boolean ordenCompleta) {
        List<Map<String, Object>> filas = new ArrayList<>();
        List<Map<String, Object>> costos = new ArrayList<>();
        BigDecimal costoTotal = BigDecimal.ZERO;
        int sinCosto = 0;
        double sumaInsumosLineas = 0.0;
        boolean hayInsumos = false;
        boolean faltanPrecios = false;
        double ventaEnInsumos = 0.0;   // lo de las ventas directas: va en las columnas de insumos
        double costoInsumos = 0.0;
        List<String> insumosSinCosto = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Pedido p = items.get(i);
            Map<String, Object> hoja = hojas.get(i);
            // Los insumos adicionales van en sus propias columnas (no dentro de la fila del producto)
            Map<String, Object> fila = OrdenServicio.filaOrdenPedido(i + 1, p, hoja, false);
            fila.put("etiqueta", OrdenServicio.etiquetaProducto(i + 1, p));

            // ── Costo de fabricación de ESTE producto ──
            Object resultado = hoja.get("resultadoCostoFabricacion");
            Double costoFila = null;
            if (resultado != null) {
                var calculo = calculadoraCostoFabricacionServicio.calcular(p);
                BigDecimal t = calculo.getTotal();
                if (t != null) {
                    costoTotal = costoTotal.add(t);
                    costoFila = t.doubleValue();
                }
                if (!calculo.isCompleto()) faltanPrecios = true;
                Map<String, Object> c = new HashMap<>();
                c.put("producto", fila.get("etiqueta"));
                c.put("resultado", resultado);
                costos.add(c);
            } else {
                sinCosto++;
            }
            fila.put("costo", costoFila);

            // ── Insumos adicionales de este producto: uno por línea, con su valor (precio × cantidad) ──
            List<Map<String, Object>> lineas = new ArrayList<>();
            if (p.isVentaDirecta()) {
                // ── Venta directa: cada cosa vendida (insumo, tela, otro) va en las columnas de insumos,
                //    con su valor; su "Valor total" queda en "—" para no contarla dos veces ──
                Object lv = hoja.get("lineasVenta");
                double sumaLineas = 0.0;
                if (lv instanceof List<?> lista) {
                    for (Object o : lista) {
                        if (!(o instanceof VentaDirectaLinea v)) continue;
                        String medidaVenta = v.getMedida() != null && !v.getMedida().isBlank() ? " " + v.getMedida() : "";
                        String unidad = v.getUnidad() != null && !v.getUnidad().isBlank() ? " " + v.getUnidad() : "";
                        double c = v.getCantidad();
                        String cant = (Math.abs(c - Math.rint(c)) < 0.0005 ? String.valueOf(Math.round(c))
                                : String.format(java.util.Locale.of("es", "CO"), "%.2f", c)) + unidad;
                        Map<String, Object> l = new HashMap<>();
                        l.put("texto", (v.getDescripcion() != null ? v.getDescripcion().trim() : "") + medidaVenta + " · " + cant);
                        l.put("valor", v.getTotal() > 0 ? (Double) v.getTotal() : null);
                        sumaLineas += Math.max(0, v.getTotal());
                        // Costo de fábrica: la tela con el precio "Tela" (por m²); lo demás por su nombre
                        String nombreCosto = "TELA".equalsIgnoreCase(v.getTipo()) ? "Tela" : v.getDescripcion();
                        Double costoL = costoFabricaInsumo(nombreCosto, c);
                        l.put("costo", costoL);
                        if (costoL != null) costoInsumos += costoL;
                        else if (!insumosSinCosto.contains(nombreCosto)) insumosSinCosto.add(nombreCosto);
                        lineas.add(l);
                    }
                }
                double valorVenta = p.getPrecioVenta() > 0 ? p.getPrecioVenta() : sumaLineas;
                ventaEnInsumos += valorVenta;
                fila.put("detalle", new ArrayList<String>());
                fila.put("valorEnInsumos", true);
            } else {
                for (InventarioServicio.ExtraExistente e : inventarioServicio.extrasParaEditar(p.getId())) {
                    boolean porMetro = e.insumoId != null && insumoRepository.findById(e.insumoId)
                            .map(x -> Boolean.TRUE.equals(x.getTieneMedida())).orElse(false);
                    Double precio = datos != null ? datos.precioExtra(e.insumoId, e.insumoId == null ? e.nombre : null) : null;
                    String cant = (Math.abs(e.cantidad - Math.rint(e.cantidad)) < 0.0005 ? String.valueOf(Math.round(e.cantidad))
                            : String.format(java.util.Locale.of("es", "CO"), "%.2f", e.cantidad)) + (porMetro ? " m" : " und.");
                    Map<String, Object> l = new HashMap<>();
                    l.put("texto", e.nombre + " · " + cant);
                    Double valor = precio != null && precio > 0 ? (double) Math.round(precio * e.cantidad) : null;
                    l.put("valor", valor);
                    if (valor != null) sumaInsumosLineas += valor;
                    Double costoL = costoFabricaInsumo(e.nombre, e.cantidad);
                    l.put("costo", costoL);
                    if (costoL != null) costoInsumos += costoL;
                    else if (e.nombre != null && !insumosSinCosto.contains(e.nombre)) insumosSinCosto.add(e.nombre);
                    lineas.add(l);
                }
            }
            if (!lineas.isEmpty()) hayInsumos = true;
            fila.put("insumosLineas", lineas);
            filas.add(fila);
        }

        // Valor de los insumos: el que quedó guardado en la orden (igual al del formulario);
        // si no hay, la suma de lo que se ve en la tabla.
        double extrasValor;
        if (ordenCompleta && datos != null && datos.getValorExtras() > 0) extrasValor = datos.getValorExtras();
        else extrasValor = sumaInsumosLineas;
        if (extrasValor > 0) hayInsumos = true;

        if (ventaEnInsumos > 0) hayInsumos = true;
        double totalProductos = OrdenServicio.totalVenta(items) - ventaEnInsumos;
        double subtotal = totalProductos + ventaEnInsumos + extrasValor;
        double descuento = (ordenCompleta && datos != null) ? datos.descuentoSobre(subtotal) : 0.0;

        model.addAttribute("ordenNumero", ordenNumero);
        model.addAttribute("ordenItems", items);
        model.addAttribute("ordenDatos", datos);
        model.addAttribute("ordenCompleta", ordenCompleta);
        model.addAttribute("ordenTexto", OrdenServicio.resumenProductos(items));
        model.addAttribute("ordenFilas", filas);
        model.addAttribute("ordenHayInsumos", hayInsumos);
        model.addAttribute("ordenTotalProductos", totalProductos);
        model.addAttribute("ordenSubtotal", subtotal);
        model.addAttribute("ordenExtras", extrasValor + ventaEnInsumos);
        model.addAttribute("ordenDescuento", descuento);
        model.addAttribute("ordenTextoDescuento", datos != null && descuento > 0 ? datos.getTextoDescuento() : "");
        model.addAttribute("ordenTotal", subtotal - descuento);
        model.addAttribute("ordenCosto", costoTotal.doubleValue());
        model.addAttribute("ordenCostos", costos);
        model.addAttribute("ordenSinCosto", sinCosto);
        model.addAttribute("ordenFaltanPrecios", faltanPrecios);
        model.addAttribute("ordenCostoInsumos", costoInsumos);
        model.addAttribute("ordenCostoTotal", costoTotal.doubleValue() + costoInsumos);
        model.addAttribute("ordenInsumosSinCosto", insumosSinCosto);
    }

    /**
     * Lo que le cuesta a la FÁBRICA un insumo (no lo que se le cobra al cliente): el "Precio unitario" del
     * ítem de 🧮 Precios fabricación que se llame igual que el insumo (sin importar mayúsculas), por la
     * cantidad (unidades, metros o m²). null = ese insumo todavía no tiene precio de fábrica.
     */
    private Double costoFabricaInsumo(String nombre, double cantidad) {
        if (nombre == null || nombre.isBlank() || cantidad <= 0) return null;
        try {
            return precioItemFabricacionRepository.findByNombreIgnoreCase(nombre.trim())
                    .map(it -> it.getPrecioUnitario())
                    .filter(pu -> pu != null && pu.signum() > 0)
                    .map(pu -> (double) Math.round(pu.doubleValue() * cantidad))
                    .orElse(null);
        } catch (Exception ex) {
            return null;
        }
    }

    /**
     * Todo lo que necesita la hoja de UN producto (templates/fabrica/imprimir_pedido.html, parte "hoja"):
     * el pedido, su material usado y los cortes principales. Se usa para imprimir un producto solo
     * y para imprimir la orden completa (una hoja por producto).
     */
    private Map<String, Object> armarHoja(Pedido p, Map<String, String> nombresAmigables) {
        Map<String, Object> h = new HashMap<>();
        int id = p.getId();
        // Rieles guardados antes de tener precio: toman el precio de venta actual
        if (ponerPrecioRiel(p, false)) pedidoRepository.save(p);
        p.calcularFichaTecnica();
        h.put("pedido", p);
        h.put("nombresAmigables", nombresAmigables);

        if (!p.isVentaDirecta() && !p.isRielOndaSerena()) {
            h.put("resultadoCostoFabricacion", calculadoraCostoFabricacionServicio.calcular(p));
        }

        List<MaterialUsado> historial = inventarioServicio.getHistorialDePedido(id);
        h.put("historialMaterial", historial);

        if (p.isVentaDirecta()) {
            List<VentaDirectaLinea> lineas = ventaDirectaLineaRepository.findByPedidoIdOrderByOrdenAsc(id);
            h.put("lineasVenta", lineas);
            h.put("totalVenta", lineas.stream().mapToDouble(VentaDirectaLinea::getTotal).sum());
            // Cuadros de corte de la venta: cada tela vendida (de qué rollo o retazo sale) y los
            // insumos por metro (de qué pieza). Los registros de tela van en el mismo orden que las telas.
            List<VentaDirectaLinea> lineasTela = lineas.stream().filter(l -> "TELA".equals(l.getTipo())).collect(Collectors.toList());
            List<Map<String, Object>> cortesTela = new ArrayList<>();
            List<Map<String, Object>> cortesInsumo = new ArrayList<>();
            int t = 0;
            for (MaterialUsado m : historial) {
                String tipo = m.getTipoMaterial() != null ? m.getTipoMaterial() : "";
                String fuente = m.getFuenteDescripcion() != null ? m.getFuenteDescripcion() : "";
                Map<String, Object> c = new HashMap<>();
                c.put("fuente", fuente.contains("(") ? fuente.substring(0, fuente.indexOf('(')).trim() : fuente);
                c.put("detalle", fuente.contains("(") ? fuente.substring(fuente.indexOf('(')).trim() : "");
                c.put("usado", m.getMetrosUsados());
                c.put("sobrante", m.getMetrosSobrantes());
                if ("TELA".equals(tipo) || "RETAZO".equals(tipo)) {
                    VentaDirectaLinea l = t < lineasTela.size() ? lineasTela.get(t) : null;
                    t++;
                    c.put("tela", l != null ? l.getDescripcion() : "Tela");
                    c.put("medida", l != null && l.getMedida() != null ? l.getMedida() : "");
                    c.put("esRetazo", "RETAZO".equals(tipo));
                    c.put("m2", m.getMetrosCuadrados());
                    cortesTela.add(c);
                } else if (m.getPiezaInsumoId() != null && !InventarioServicio.esExtra(m)) {
                    c.put("material", nombresAmigables != null && nombresAmigables.get(tipo) != null
                            ? nombresAmigables.get(tipo) : (String) c.get("fuente"));
                    cortesInsumo.add(c);
                }
            }
            h.put("cortesTelaVenta", cortesTela);
            h.put("cortesInsumoVenta", cortesInsumo);
            return h;
        }

        if (p.isRielOndaSerena()) {
            h.put("materialRiel", historial.stream()
                    .filter(m -> "RIEL".equals(m.getTipoMaterial()) || "RIEL_ONDA_SERENA".equals(m.getTipoMaterial()))
                    .findFirst().orElse(null));
            h.put("materialRielPines", historial.stream()
                    .filter(m -> "ROACHINA".equals(m.getTipoMaterial()))
                    .findFirst().orElse(null));
            h.put("materialRiata", historial.stream()
                    .filter(m -> "RIATA".equals(m.getTipoMaterial()))
                    .findFirst().orElse(null));
            h.put("materialCuerdaOnda", historial.stream()
                    .filter(m -> "CORDÓN".equals(m.getTipoMaterial()) || "CORDON".equals(m.getTipoMaterial())
                            || "CUERDA_ONDA_SERENA".equals(m.getTipoMaterial()))
                    .findFirst().orElse(null));
        } else {
            MaterialUsado materialTela = historial.stream()
                    .filter(m -> "TELA".equals(m.getTipoMaterial()) || "RETAZO".equals(m.getTipoMaterial()))
                    .findFirst().orElse(null);
            h.put("materialTela", materialTela);
            h.put("esRetazo", materialTela != null && "RETAZO".equals(materialTela.getTipoMaterial()));

            h.put("materialTubo", historial.stream()
                    .filter(m -> m.getFuenteDescripcion() != null
                            && m.getFuenteDescripcion().toLowerCase().startsWith("tubo"))
                    .findFirst().orElse(null));
            h.put("materialPesa", historial.stream()
                    .filter(m -> m.getFuenteDescripcion() != null
                            && (m.getFuenteDescripcion().toLowerCase().startsWith("perfil plano")
                                || m.getFuenteDescripcion().toLowerCase().startsWith("pesa")))
                    .findFirst().orElse(null));
            h.put("materialCadenilla", historial.stream()
                    .filter(m -> m.getFuenteDescripcion() != null
                            && (m.getFuenteDescripcion().toLowerCase().startsWith("cadenilla")
                                || m.getFuenteDescripcion().toLowerCase().startsWith("cuerda (")))
                    .findFirst().orElse(null));
            h.put("materialCabezal", historial.stream()
                    .filter(m -> m.getFuenteDescripcion() != null
                            && m.getFuenteDescripcion().toLowerCase().startsWith("cabezal"))
                    .findFirst().orElse(null));
        }

        h.put("extrasHistorial", historial.stream()
                .filter(InventarioServicio::esExtra)
                .collect(Collectors.toList()));
        return h;
    }

    /**
     * Imprimir TODA la orden en una sola impresión: resumen de lo que lleva, todos los cortes
     * juntos (telas, tuberías, perfilería, cadenillas, rieles…) y después la hoja de cada producto.
     */
    @GetMapping(value = "/imprimir-orden/{ordenId}", produces = "text/html;charset=UTF-8")
    @ResponseBody
    public String imprimirOrden(@PathVariable("ordenId") int ordenId, HttpServletRequest request,
                                jakarta.servlet.http.HttpServletResponse response) {
        // La página se arma aquí mismo (y no dejando que Spring la arme después) para que, si algo
        // falla, se vea el motivo en pantalla. Si no, Spring manda a la página de error y, como esa
        // página pide sesión, parecía que "se cerraba la sesión".
        try {
            List<Pedido> items = ordenServicio.productosDeOrden(ordenId);
            if (items.isEmpty()) return paginaAviso("Ese pedido (#" + ordenId + ") ya no existe.");
            Map<String, String> nombres = construirNombresAmigables();
            List<Map<String, Object>> hojas = new ArrayList<>();
            Map<Integer, List<MaterialUsado>> historialPorPedido = new HashMap<>();
            for (Pedido p : items) {
                Map<String, Object> h = armarHoja(p, nombres);
                hojas.add(h);
                @SuppressWarnings("unchecked")
                List<MaterialUsado> hist = (List<MaterialUsado>) h.get("historialMaterial");
                historialPorPedido.put(p.getId(), hist);
            }
            org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
            ponerOrdenDePedido(model, items.get(0).getOrdenClave(), items, hojas,
                    ordenServicio.datosDe(items.get(0).getOrdenClave()), true);
            model.addAttribute("hojas", hojas);   // los cuadros de cada producto (corte de tela, perfilería, despacho)
            // Cuadro de lo que se gastó del inventario, material por material, y lo que queda hoy
            List<List<MaterialUsado>> historiales = new ArrayList<>();
            for (Pedido p : items) historiales.add(historialPorPedido.get(p.getId()));
            try {
                model.addAttribute("consumoOrden", consumoOrdenServicio.armar(items, historiales));
            } catch (Exception ex) {
                // Si algo falla aquí, la orden se imprime igual (sin este cuadro)
                System.err.println("[Imprimir pedido " + ordenId + "] cuadro de consumo: " + ex);
                model.addAttribute("consumoOrden", null);
            }
            // Contexto "web" (como el que usa Spring), así funcionan también los enlaces @{...} de la plantilla
            org.thymeleaf.web.servlet.IServletWebExchange exchange = org.thymeleaf.web.servlet.JakartaServletWebApplication
                    .buildApplication(request.getServletContext()).buildExchange(request, response);
            return motorPlantillas.process("fabrica/imprimir_orden",
                    new org.thymeleaf.context.WebContext(exchange, java.util.Locale.of("es", "CO"), model));
        } catch (Exception e) {
            Throwable causa = e;
            while (causa.getCause() != null && causa.getCause() != causa) causa = causa.getCause();
            System.err.println("[Imprimir pedido " + ordenId + "] " + causa);
            e.printStackTrace();
            return paginaAviso("No se pudo armar la impresión del pedido #" + ordenId + ". Motivo: "
                    + causa.getClass().getSimpleName() + (causa.getMessage() != null ? " — " + causa.getMessage() : ""));
        }
    }

    /**
     * RESUMEN PARA EL CLIENTE de uno o varios pedidos (los que se escogieron en la lista):
     * productos, medidas, color, mando, insumos, valores, descuento y total de cada pedido, y el
     * TOTAL GENERAL. NUNCA lleva costos de fabricación: es para mandarle al comprador
     * (imprimir / guardar en PDF / WhatsApp). Plantilla: templates/fabrica/resumen_cliente.html
     * Ej: /taller/resumen-cliente?ordenes=931,937
     */
    @GetMapping(value = "/resumen-cliente", produces = "text/html;charset=UTF-8")
    @ResponseBody
    public String resumenCliente(HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response) {
        try {
            // Los números se leen a mano (vienen "931,937" o repetidos ?ordenes=931&ordenes=937)
            java.util.LinkedHashSet<Integer> numeros = new java.util.LinkedHashSet<>();
            String[] valores = request.getParameterValues("ordenes");
            if (valores != null) {
                for (String v : valores) for (String parte : v.split(",")) {
                    try { numeros.add(Integer.parseInt(parte.trim().replace("#", ""))); } catch (NumberFormatException ignorada) { }
                }
            }
            if (numeros.isEmpty()) return paginaAviso("Escoge uno o varios pedidos en la lista para ver su resumen.");

            Map<String, String> nombres = construirNombresAmigables();
            List<Map<String, Object>> resumenes = new ArrayList<>();
            double granTotal = 0.0;
            StringBuilder wa = new StringBuilder();
            for (int n : numeros) {
                List<Pedido> items = ordenServicio.productosDeOrden(n);
                if (items.isEmpty()) continue;
                List<Map<String, Object>> hojas = new ArrayList<>();
                for (Pedido p : items) hojas.add(armarHoja(p, nombres));
                OrdenPedido datos = ordenServicio.datosDe(items.get(0).getOrdenClave());
                org.springframework.ui.ExtendedModelMap m = new org.springframework.ui.ExtendedModelMap();
                ponerOrdenDePedido(m, items.get(0).getOrdenClave(), items, hojas, datos, true);

                // Solo lo que ve el cliente (nada de costos)
                Map<String, Object> r = new HashMap<>();
                r.put("numero", items.get(0).getOrdenClave());
                r.put("distribuidor", items.get(0).getNombreDecorador());
                r.put("cliente", items.get(0).getNombreClienteFinal());
                r.put("telefono", datos != null && datos.getTelefono() != null ? datos.getTelefono() : "");
                r.put("fecha", items.get(0).getFechaCreacionFormateada());
                r.put("mayorista", datos != null && datos.isEsMayorista());
                r.put("filas", m.get("ordenFilas"));
                r.put("hayIns", m.get("ordenHayInsumos"));
                r.put("totalProductos", m.get("ordenTotalProductos"));
                r.put("extras", m.get("ordenExtras"));
                r.put("subtotal", m.get("ordenSubtotal"));
                r.put("descuento", m.get("ordenDescuento"));
                r.put("textoDescuento", m.get("ordenTextoDescuento"));
                r.put("total", m.get("ordenTotal"));
                resumenes.add(r);
                granTotal += ((Number) m.get("ordenTotal")).doubleValue();
                textoWhatsappDe(wa, r);
            }
            if (resumenes.isEmpty()) return paginaAviso("Esos pedidos ya no existen.");
            if (resumenes.size() > 1) wa.append("💰 *TOTAL GENERAL (").append(resumenes.size()).append(" pedidos): ")
                    .append(plata(granTotal)).append("*");
            else if (wa.length() > 0) wa.setLength(wa.length() - 1);   // sin la línea en blanco del final

            org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
            model.addAttribute("resumenes", resumenes);
            model.addAttribute("granTotal", granTotal);
            model.addAttribute("hoy", java.time.LocalDate.now(java.time.ZoneId.of("America/Bogota"))
                    .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")));
            model.addAttribute("textoWhatsapp", wa.toString().trim());
            model.addAttribute("urlWhatsapp", "https://api.whatsapp.com/send?text="
                    + java.net.URLEncoder.encode(wa.toString().trim(), java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20"));
            org.thymeleaf.web.servlet.IServletWebExchange exchange = org.thymeleaf.web.servlet.JakartaServletWebApplication
                    .buildApplication(request.getServletContext()).buildExchange(request, response);
            return motorPlantillas.process("fabrica/resumen_cliente",
                    new org.thymeleaf.context.WebContext(exchange, java.util.Locale.of("es", "CO"), model));
        } catch (Exception e) {
            Throwable causa = e;
            while (causa.getCause() != null && causa.getCause() != causa) causa = causa.getCause();
            System.err.println("[Resumen para el cliente] " + causa);
            e.printStackTrace();
            return paginaAviso("No se pudo armar el resumen. Motivo: " + causa.getClass().getSimpleName()
                    + (causa.getMessage() != null ? " — " + causa.getMessage() : ""));
        }
    }

    /** El texto del resumen para mandar por WhatsApp (sin costos). */
    @SuppressWarnings("unchecked")
    private static void textoWhatsappDe(StringBuilder wa, Map<String, Object> r) {
        wa.append("🧾 *Pedido #").append(r.get("numero")).append("*");
        if (Boolean.TRUE.equals(r.get("mayorista"))) wa.append(" (precio distribuidor)");
        wa.append("\n");
        String quien = String.valueOf(r.get("distribuidor") != null ? r.get("distribuidor") : "").trim();
        String cliente = String.valueOf(r.get("cliente") != null ? r.get("cliente") : "").trim();
        if (!cliente.isEmpty() && !cliente.equalsIgnoreCase(quien)) quien = quien.isEmpty() ? cliente : quien + " · " + cliente;
        if (!quien.isEmpty()) wa.append("👤 ").append(quien).append("\n");
        List<Map<String, Object>> filas = (List<Map<String, Object>>) r.get("filas");
        if (filas != null) {
            for (Map<String, Object> f : filas) {
                StringBuilder l = new StringBuilder();
                l.append(f.get("numero")).append(". ").append(f.get("tipo"));
                Object desc = f.get("descripcion");
                if (desc != null && !String.valueOf(desc).isBlank()) l.append(" ").append(desc);
                String ancho = String.valueOf(f.get("ancho")), alto = String.valueOf(f.get("alto"));
                if (!"—".equals(ancho)) l.append(" · ").append(ancho).append("—".equals(alto) ? "" : " × " + alto).append(" m");
                Object color = f.get("color");
                if (color != null && !"—".equals(color) && !String.valueOf(color).isBlank()) l.append(" · ").append(color);
                Object mando = f.get("mando");
                if (mando instanceof List<?> lm && !lm.isEmpty()) l.append(" · ").append(String.join(", ", (List<String>) lm));
                if (!Boolean.TRUE.equals(f.get("valorEnInsumos"))) {
                    double v = f.get("valor") instanceof Number num ? num.doubleValue() : 0;
                    l.append(" — ").append(v > 0 ? plata(v) : "sin precio");
                }
                wa.append(l).append("\n");
                Object ins = f.get("insumosLineas");
                if (ins instanceof List<?> li) {
                    for (Object o : li) {
                        Map<String, Object> x = (Map<String, Object>) o;
                        wa.append("   ➕ ").append(x.get("texto"));
                        if (x.get("valor") instanceof Number nv) wa.append(" — ").append(plata(nv.doubleValue()));
                        wa.append("\n");
                    }
                }
            }
        }
        double desc = r.get("descuento") instanceof Number d ? d.doubleValue() : 0;
        if (desc > 0) {
            wa.append("Subtotal: ").append(plata(((Number) r.get("subtotal")).doubleValue())).append("\n");
            wa.append("Descuento").append(r.get("textoDescuento") != null && !String.valueOf(r.get("textoDescuento")).isBlank()
                    ? " (" + r.get("textoDescuento") + ")" : "").append(": − ").append(plata(desc)).append("\n");
        }
        wa.append("*Total: ").append(plata(((Number) r.get("total")).doubleValue())).append("*\n\n");
    }

    /**
     * IMPRESIÓN DE ETIQUETAS (para la impresora de etiquetas): una etiqueta de identificación por
     * producto y una por cada corte (tela, tubo, perfil, cabezal, riel…), cada una en su propia hoja
     * del tamaño de la etiqueta. Plantilla: templates/fabrica/etiquetas.html
     */
    @GetMapping(value = "/etiquetas-orden/{ordenId}", produces = "text/html;charset=UTF-8")
    @ResponseBody
    public String imprimirEtiquetas(@PathVariable("ordenId") int ordenId, HttpServletRequest request,
                                    jakarta.servlet.http.HttpServletResponse response) {
        try {
            List<Pedido> items = ordenServicio.productosDeOrden(ordenId);
            if (items.isEmpty()) return paginaAviso("Ese pedido (#" + ordenId + ") ya no existe.");
            Map<String, String> nombres = construirNombresAmigables();
            int orden = items.get(0).getOrdenClave();
            List<Map<String, Object>> etiquetas = new ArrayList<>();
            for (int i = 0; i < items.size(); i++) {
                Pedido p = items.get(i);
                Map<String, Object> hoja = armarHoja(p, nombres);
                Map<String, Object> fila = OrdenServicio.filaOrdenPedido(i + 1, p, hoja, false);
                etiquetas.addAll(OrdenServicio.etiquetasDe(i + 1, items.size(), p, fila, orden));
            }
            org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
            model.addAttribute("ordenNumero", orden);
            model.addAttribute("cliente", items.get(0).getNombreClienteFinal());
            model.addAttribute("etiquetas", etiquetas);
            org.thymeleaf.web.servlet.IServletWebExchange exchange = org.thymeleaf.web.servlet.JakartaServletWebApplication
                    .buildApplication(request.getServletContext()).buildExchange(request, response);
            return motorPlantillas.process("fabrica/etiquetas",
                    new org.thymeleaf.context.WebContext(exchange, java.util.Locale.of("es", "CO"), model));
        } catch (Exception e) {
            Throwable causa = e;
            while (causa.getCause() != null && causa.getCause() != causa) causa = causa.getCause();
            System.err.println("[Etiquetas pedido " + ordenId + "] " + causa);
            e.printStackTrace();
            return paginaAviso("No se pudieron armar las etiquetas del pedido #" + ordenId + ". Motivo: "
                    + causa.getClass().getSimpleName() + (causa.getMessage() != null ? " — " + causa.getMessage() : ""));
        }
    }

    /** Pagina sencilla con un aviso y el botón para volver (sin plantilla, así siempre se puede mostrar). */
    private static String paginaAviso(String texto) {
        String t = texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title>Imprimir pedido</title></head>"
                + "<body style=\"font-family:sans-serif;padding:24px\">"
                + "<div style=\"background:#fbe9eb;border:1px solid #dc3545;border-radius:6px;padding:14px;color:#842029;max-width:900px\">"
                + "⚠ " + t + "</div>"
                + "<p><a href=\"/taller/pedidos\">← Volver a pedidos</a></p>"
                + "<script src=\"/js/token-nav.js\"></script></body></html>";
    }

    /**
     * Traduce los códigos técnicos de MaterialUsado.tipoMaterial (derivados del
     * nombre del insumo en mayúsculas con guiones bajos) a nombres amigables
     * para la impresión, alineados con los nombres que usa el desglose de costo
     * de fabricación. Los accesorios que ya están incluidos dentro del precio
     * fijo de "Mecanismo" (Control, Terminal, Acople, Conector, Tope Control)
     * quedan marcados como tal para que se entienda por qué no tienen su propia
     * línea en el desglose de costos.
     *
     * NOTA: "TOPE_PESA" se mantiene aquí solo como compatibilidad con pedidos
     * HISTÓRICOS que ya tenían ese registro guardado antes de la fusión de
     * "Tope Pesa" con "Tapa Perfil". Los pedidos nuevos ya no generan este
     * código — el insumo "Tope Pesa" ya no existe en el catálogo.
     *
     * NOTA sobre "PAQUETE_DE_CONTROL_R24": cuando el pedido usa Control R24,
     * ya no se descuentan Control/Terminal/Acople/Soporte por separado — se
     * descuenta 1 unidad de este paquete combinado. Este nombre amigable es
     * el que aparece en el registro de material utilizado para ese caso.
     */
    private Map<String, String> construirNombresAmigables() {
        Map<String, String> m = new HashMap<>();
        m.put("TELA", "Tela");
        m.put("RETAZO", "Tela (retazo)");
        m.put("TUBO_R16", "Tubo R16");
        m.put("TUBO_R24", "Tubo R24");
        m.put("TUBO_R8", "Tubo R8");
        m.put("PESA", "Pesa");
        m.put("PERFIL_PLANO_BLANCO", "Pesa");
        m.put("PERFIL_PLANO_IVORY", "Pesa");
        m.put("PERFIL_PLANO_GRIS", "Pesa");
        m.put("CUERDA", "Cuerda / Cadenilla (Blackout)");
        m.put("CADENILLA_DE_ENROLLABLE_BLANCA", "Cuerda / Cadenilla (Blackout)");
        m.put("CADENILLA_DE_ENROLLABLE_NEGRA", "Cuerda / Cadenilla (Blackout)");
        m.put("CADENILLA_NEGRA", "Cuerda / Cadenilla (Blackout)");
        m.put("CADENILLA_DE_ENROLLABLE_GRIS", "Cuerda / Cadenilla (Blackout)");
        m.put("CADENILLA_DE_ENROLLABLE_IVORY", "Cuerda / Cadenilla (Blackout)");
        m.put("CONTROL_R16", "Mecanismo (Control y accesorios)");
        m.put("CONTROL_R16_GRIS", "Mecanismo (Control y accesorios)");
        m.put("CONTROL_R16_NEGRO", "Mecanismo (Control y accesorios)");
        m.put("CONTROL_R24", "Mecanismo (Control y accesorios) R24");
        m.put("PAQUETE_DE_CONTROL_R24", "Paquete de Control R24 (control + terminal + acoples + soportes)");
        m.put("CONTROL_R8_A", "Mecanismo (Control y accesorios)");
        m.put("MECANISMO_R8_A", "Mecanismo (Control y accesorios)");
        m.put("CONTROL_R8_B", "Mecanismo (Control y accesorios)");
        m.put("TERMINAL", "Terminal · incluido en Mecanismo");
        m.put("TERMINAL_R16", "Terminal R16 · incluido en Mecanismo");
        m.put("TERMINAL_GRIS", "Terminal Gris · incluido en Mecanismo");
        m.put("TERMINAL_NEGRO", "Terminal Negro · incluido en Mecanismo");
        m.put("ACOPLE", "Acople · incluido en Mecanismo");
        m.put("CONECTOR", "Conector · incluido en Mecanismo");
        m.put("TOPE_CONTROL", "Tope Control · incluido en Mecanismo");
        m.put("TOPE_DE_CADENILLA", "Tope de Cadenilla · incluido en Mecanismo");
        m.put("CABEZAL", "Cabezal");
        m.put("PITILLO", "Pitillo");
        m.put("SOPORTE", "Soporte · accesorio de instalación");
        m.put("SOPORTE_DE_UNIÓN_INTERMEDIO", "Soporte de Unión Intermedio · accesorio de instalación");
        m.put("TAPA_CABEZAL", "Tapa Cabezal");
        m.put("TAPA_PERFIL", "Tapa Perfil (Pesa)");
        m.put("TAPA_PERFIL_BLANCO", "Tapa Perfil (Pesa)");
        m.put("TAPA_PERFIL_IVORY", "Tapa Perfil (Pesa)");
        m.put("TAPA_PERFIL_GRIS", "Tapa Perfil (Pesa)");
        m.put("TOPE_PESA", "Tope Pesa (histórico) · fusionado con Tapa Perfil");
        m.put("TORNILLO", "Tornillo · accesorio de instalación");
        m.put("TORNILLO_PERFORANTE", "Tornillo Perforante · accesorio de instalación");
        m.put("EXTRA", "Extra");
        m.put("RIEL_ONDA_SERENA", "Riel Onda Serena");
        m.put("ROACHINA", "Roachina");
        m.put("RIATA", "Riata");
        m.put("CUERDA_ONDA_SERENA", "Cordón");
        m.put("CORDÓN", "Cordón");
        m.put("RIEL", "Riel");
        m.put("POLEA", "Polea");
        m.put("CRUSADOR", "Crusador");
        m.put("TAPA_RIEL", "Tapa Riel");
        m.put("SOPORTE_RIEL", "Soporte Riel");
        m.put("TENSOR", "Tensor");
        m.put("FRENO_LATERAL", "Freno Lateral");
        // Nombres viejos (rieles hechos antes del cambio de nombre)
        m.put("PESA_RIEL", "Tensor");
        m.put("TOPE_RIEL", "Freno Lateral");
        m.put("BASTÓN_0.80", "Bastón 0.80");
        m.put("BASTÓN_1.20", "Bastón 1.20");
        m.put("BASTÓN_1.50", "Bastón 1.50");
        return m;
    }

    // ─── Eliminar pedido ──────────────────────────────────────────────────
    /**
     * Elimina un pedido. Si viene "devolverMaterial=true", después de borrarlo devuelve
     * al inventario lo que ese pedido había descontado (tela, tubo, perfil, insumos…).
     * Si no se puede borrar, no se toca el inventario y se muestra la causa real del error.
     */
    @PostMapping("/eliminar/{id}")
    public String eliminarPedido(@PathVariable("id") int id,
                                 @RequestParam(required = false, defaultValue = "false") boolean devolverMaterial,
                                 RedirectAttributes redirectAttributes) {
        try {
            if (!pedidoRepository.existsById(id)) {
                redirectAttributes.addFlashAttribute("error", "Ese pedido ya no existe.");
                return "redirect:/taller/pedidos";
            }
            // Primero se borra el pedido: si eso falla, no se toca el inventario.
            pedidoRepository.deleteById(id);
            ventaDirectaLineaRepository.deleteByPedidoId(id);
            if (devolverMaterial) {
                inventarioServicio.revertirMaterialDe(id);
            }
            redirectAttributes.addFlashAttribute("mensaje", devolverMaterial
                    ? "Pedido eliminado. El material que había usado volvió al inventario."
                    : "Pedido eliminado correctamente.");
        } catch (Exception e) {
            Throwable causa = e;
            while (causa.getCause() != null && causa.getCause() != causa) causa = causa.getCause();
            System.err.println("[Eliminar pedido " + id + "] " + causa);
            redirectAttributes.addFlashAttribute("error", "No se pudo eliminar el pedido #" + id + ": "
                    + (causa.getMessage() != null ? causa.getMessage() : causa.getClass().getSimpleName()));
        }
        return "redirect:/taller/pedidos";
    }

    /** Elimina TODOS los productos de una orden (y si se pide, devuelve su material al inventario). */
    @PostMapping("/eliminar-orden/{ordenId}")
    @org.springframework.transaction.annotation.Transactional
    public String eliminarOrden(@PathVariable("ordenId") int ordenId,
                                @RequestParam(required = false, defaultValue = "false") boolean devolverMaterial,
                                RedirectAttributes redirectAttributes) {
        List<Pedido> items = ordenServicio.productosDeOrden(ordenId);
        if (items.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Esa orden ya no existe.");
            return "redirect:/taller/pedidos";
        }
        try {
            for (Pedido p : items) {
                int id = p.getId();
                pedidoRepository.deleteById(id);
                ventaDirectaLineaRepository.deleteByPedidoId(id);
                if (devolverMaterial) inventarioServicio.revertirMaterialDe(id);
            }
            ordenServicio.borrarDatos(ordenId);
            redirectAttributes.addFlashAttribute("mensaje", "Orden #" + ordenId + " eliminada (" + items.size()
                    + " productos)." + (devolverMaterial ? " El material que había usado volvió al inventario." : ""));
        } catch (Exception e) {
            deshacerTransaccion();
            Throwable causa = e;
            while (causa.getCause() != null && causa.getCause() != causa) causa = causa.getCause();
            System.err.println("[Eliminar orden " + ordenId + "] " + causa);
            redirectAttributes.addFlashAttribute("error", "No se pudo eliminar la orden #" + ordenId + ": "
                    + (causa.getMessage() != null ? causa.getMessage() : causa.getClass().getSimpleName()));
        }
        return "redirect:/taller/pedidos";
    }

    // ═══════════════════════════════════════════════════════════════
    // TODA LA ORDEN: finalizar / despachar de una vez y EDITAR TODO EN UNA PANTALLA
    // ═══════════════════════════════════════════════════════════════

    /**
     * Finalizar o despachar TODA la orden con un solo botón (en vez de producto por producto).
     * Si todos ya estaban así, el botón los devuelve (igual que el de cada producto).
     * La venta directa nace finalizada y despachada: no se toca.
     */
    @PostMapping("/orden/{ordenId}/{accion}")
    @org.springframework.transaction.annotation.Transactional
    public String actualizarEstadoOrden(@PathVariable("ordenId") int ordenId,
                                        @PathVariable("accion") String accion,
                                        @RequestParam(required = false, defaultValue = "Todos") String estadoFiltro,
                                        RedirectAttributes redirectAttributes) {
        List<Pedido> fabricados = new ArrayList<>();
        for (Pedido p : ordenServicio.productosDeOrden(ordenId)) if (!p.isVentaDirecta()) fabricados.add(p);
        if (fabricados.isEmpty()) return "redirect:/taller/pedidos?estado=" + estadoFiltro;

        boolean todosFinalizados = fabricados.stream().allMatch(p -> Boolean.TRUE.equals(p.getEnsamblado()));
        boolean todosDespachados = fabricados.stream().allMatch(p -> Boolean.TRUE.equals(p.getDespachado()));
        switch (accion.toLowerCase()) {
            case "ensamblado":
                for (Pedido p : fabricados) {
                    p.setEnsamblado(!todosFinalizados);
                    if (todosFinalizados) p.setDespachado(false);   // se devolvió: ya no puede estar despachado
                }
                break;
            case "despachado":
                if (!todosFinalizados) {
                    redirectAttributes.addFlashAttribute("error",
                            "Primero debes finalizar el pedido #" + ordenId + " completo.");
                    return "redirect:/taller/pedidos?estado=" + estadoFiltro;
                }
                for (Pedido p : fabricados) p.setDespachado(!todosDespachados);
                break;
            default:
                return "redirect:/taller/pedidos?estado=" + estadoFiltro;
        }
        for (Pedido p : fabricados) {
            p.calcularEstadoGeneral();
            pedidoRepository.save(p);
        }
        return "redirect:/taller/pedidos?estado=" + estadoFiltro;
    }

    /** Pantalla para editar TODO el pedido: datos, precios, descuento y cada producto. */
    @GetMapping("/editar-orden/{ordenId}")
    public String editarOrden(@PathVariable("ordenId") int ordenId, Model model, RedirectAttributes redirectAttributes) {
        try {
            return armarEdicionOrden(ordenId, model, redirectAttributes);
        } catch (Exception e) {
            // Si algo falla al armar la pantalla, se avisa en la lista (con la causa) en vez de una página de error
            Throwable causa = e;
            while (causa.getCause() != null && causa.getCause() != causa) causa = causa.getCause();
            System.err.println("[Editar pedido " + ordenId + "] " + causa);
            e.printStackTrace();
            redirectAttributes.addFlashAttribute("error", "No se pudo abrir la edición del pedido #" + ordenId + ": "
                    + (causa.getMessage() != null ? causa.getMessage() : causa.getClass().getSimpleName()));
            return "redirect:/taller/pedidos";
        }
    }

    private String armarEdicionOrden(int ordenId, Model model, RedirectAttributes redirectAttributes) {
        List<Pedido> items = ordenServicio.productosDeOrden(ordenId);
        if (items.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Ese pedido ya no existe.");
            return "redirect:/taller/pedidos";
        }
        List<Pedido> persianas = new ArrayList<>();
        List<Pedido> rieles = new ArrayList<>();
        List<Map<String, Object>> ventas = new ArrayList<>();
        // Insumos adicionales de la orden (de todos sus productos, menos la venta directa, cuyas
        // líneas "otro" también se anotan como extra), sumados por insumo para poder editarlos
        Map<String, InventarioServicio.ExtraExistente> extras = new java.util.LinkedHashMap<>();
        for (Pedido p : items) {
            if (!p.isVentaDirecta()) {
                for (InventarioServicio.ExtraExistente e : inventarioServicio.extrasParaEditar(p.getId())) {
                    String clave = e.insumoId != null ? "INS#" + e.insumoId : "NOM#" + p.getId() + "#" + extras.size();
                    InventarioServicio.ExtraExistente ya = extras.get(clave);
                    if (ya == null) extras.put(clave, e);
                    else ya.cantidad = Math.round((ya.cantidad + e.cantidad) * 1000.0) / 1000.0;
                }
            }
            if (p.isVentaDirecta()) {
                Map<String, Object> v = new HashMap<>();
                v.put("pedido", p);
                v.put("lineas", ventaDirectaLineaRepository.findByPedidoIdOrderByOrdenAsc(p.getId()));
                ventas.add(v);
            } else if (p.isRielOndaSerena()) {
                rieles.add(p);
            } else {
                persianas.add(p);
            }
        }
        // Colores: los de siempre y los que ya tengan las persianas de este pedido
        List<String> colores = new ArrayList<>(Arrays.asList("Blanco", "Gris", "Fawn", "Vainilla"));
        for (Pedido p : persianas) {
            String c = p.getColorTelaDeseado();
            if (c != null && !c.isBlank() && colores.stream().noneMatch(x -> x.equalsIgnoreCase(c))) colores.add(c);
        }
        // Las filas van como datos sencillos: editar_orden.js las dibuja (y también las nuevas)
        List<Map<String, Object>> filasPersianas = new ArrayList<>();
        for (Pedido p : persianas) {
            Map<String, Object> f = new HashMap<>();
            f.put("id", p.getId());
            f.put("descripcion", p.getDescripcion() != null ? p.getDescripcion() : "");
            f.put("ancho", p.getAncho());
            f.put("alto", p.getAltura());
            f.put("color", p.getColorTelaDeseado() != null ? p.getColorTelaDeseado() : "");
            f.put("mando", p.getLadoControl() != null ? p.getLadoControl() : "");
            f.put("cabezal", Boolean.TRUE.equals(p.getUsaCabezal()));
            f.put("pitillo", Boolean.TRUE.equals(p.getUsaPitilloPesa()));
            f.put("colorPerfil", p.getColorPerfil() != null ? p.getColorPerfil() : "auto");
            f.put("colorCadenilla", p.getColorCadenilla() != null ? p.getColorCadenilla() : "auto");
            f.put("enrollado", Boolean.TRUE.equals(p.getEnrolladoContrario()));
            f.put("soportes", p.getSoportesUnionIntermedio() != null ? p.getSoportesUnionIntermedio() : 0);
            f.put("tipoTubo", p.getTuboManualElegido() != null ? p.getTuboManualElegido() : "auto");
            f.put("tipoControl", p.getControlManualElegido() != null && !p.getControlManualElegido().isBlank()
                    ? p.getControlManualElegido() : "auto");
            f.put("tuboActual", p.getTuboRecomendado());
            f.put("controlActual", p.getTipoControl());
            f.put("precioM2", p.getPrecioVentaM2());
            f.put("precio", p.getPrecioVenta());
            f.put("estado", p.getEstado());
            filasPersianas.add(f);
        }
        List<Map<String, Object>> filasRieles = new ArrayList<>();
        for (Pedido p : rieles) {
            Map<String, Object> f = new HashMap<>();
            f.put("id", p.getId());
            f.put("descripcion", p.getDescripcion() != null ? p.getDescripcion() : "");
            f.put("ancho", p.getAncho());
            f.put("alto", p.getAltura());
            f.put("polea", Boolean.TRUE.equals(p.getUsaPolea()));
            f.put("baston", p.getBastonElegido() != null ? p.getBastonElegido() : "Bastón 0.80");
            f.put("apertura", p.getLadoApertura() != null ? p.getLadoApertura() : "Izquierda");
            f.put("precioMetro", p.getPrecioRielMetro());
            f.put("precio", p.getPrecioVenta());
            f.put("estado", p.getEstado());
            filasRieles.add(f);
        }
        OrdenPedido datos = ordenServicio.datosDe(items.get(0).getOrdenClave());
        model.addAttribute("ordenNumero", items.get(0).getOrdenClave());
        model.addAttribute("primero", items.get(0));
        model.addAttribute("datos", datos != null ? datos : new OrdenPedido());
        model.addAttribute("filasPersianas", filasPersianas);
        model.addAttribute("filasRieles", filasRieles);
        model.addAttribute("ventas", ventas);
        OrdenPedido datosExtras = ordenServicio.datosDe(items.get(0).getOrdenClave());
        List<Map<String, Object>> extrasConPrecio = new ArrayList<>();
        for (InventarioServicio.ExtraExistente e : extras.values()) {
            Map<String, Object> m = new HashMap<>();
            m.put("insumoId", e.insumoId);
            m.put("nombre", e.nombre);
            m.put("cantidad", e.cantidad);
            m.put("precio", datosExtras != null ? datosExtras.precioExtra(e.insumoId, e.insumoId == null ? e.nombre : null) : null);
            extrasConPrecio.add(m);
        }
        model.addAttribute("extrasExistentes", extrasConPrecio);
        model.addAttribute("listaColores", colores);
        model.addAttribute("preciosVenta", precioVentaServicio.mapa());
        // Para la selección manual de material y los insumos adicionales (igual que en "Registrar pedido")
        model.addAttribute("rollosDisponibles",  inventarioServicio.getTodosLosRollos());
        model.addAttribute("piezasDisponibles",  inventarioServicio.getTodasLasPiezas());
        model.addAttribute("retazosDisponibles", inventarioServicio.getTodosLosRetazos());
        model.addAttribute("catalogoInsumos",    insumoRepository.findAllByOrderByNombreAsc());
        model.addAttribute("opcionesControl",    opcionesControl());
        return "fabrica/editar_orden";
    }

    /**
     * Guarda la edición de TODO el pedido. Todo o nada: si al recalcular algo no alcanza el material,
     * no se cambia nada.
     *  - Datos de la orden: distribuidor, cliente, teléfono, venta normal o mayorista y descuento.
     *  - Persianas y rieles: si cambia algo que afecta el material (medidas, color, cabezal, polea…)
     *    se devuelve su material y se vuelve a calcular. Los insumos extra de la orden no se tocan.
     *  - Precio: se vuelve a poner si cambia el ancho del rollo, el cabezal, la polea o el tipo de venta.
     *  - "Quitar": el producto sale del pedido y su material vuelve al inventario.
     *  - Filas nuevas: se agregan al pedido y descuentan su material.
     * Los campos de cada fila se leen directo de "request" (listas del mismo largo, una por fila).
     */
    @PostMapping("/editar-orden/{ordenId}")
    @org.springframework.transaction.annotation.Transactional
    public String guardarEdicionOrden(@PathVariable("ordenId") int ordenId,
                                      @RequestParam(required = false) String nombreDecorador,
                                      @RequestParam(required = false) String nombreClienteFinal,
                                      @RequestParam(required = false) String telefono,
                                      @RequestParam(required = false, defaultValue = "false") boolean mayorista,
                                      @RequestParam(required = false, defaultValue = "false") boolean hacerDescuento,
                                      @RequestParam(required = false) String descuentoTipo,
                                      @RequestParam(required = false) String descuentoValor,
                                      @RequestParam(required = false, defaultValue = "false") boolean editarExtras,
                                      @RequestParam(required = false) String ventaDescripcion,
                                      @RequestParam(required = false, defaultValue = "false") boolean guardarPrecios,
                                      @RequestParam Map<String, String> allParams,
                                      HttpServletRequest request,
                                      RedirectAttributes redirectAttributes) {
        String volver = "redirect:/taller/editar-orden/" + ordenId;
        List<Pedido> items = ordenServicio.productosDeOrden(ordenId);
        if (items.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Ese pedido ya no existe.");
            return "redirect:/taller/pedidos";
        }
        if (nombreDecorador == null || nombreDecorador.isBlank() || nombreClienteFinal == null || nombreClienteFinal.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Escribe el distribuidor y el cliente del pedido.");
            return volver;
        }
        int numero = items.get(0).getOrdenClave();
        String decorador = nombreDecorador.trim();
        String cliente = nombreClienteFinal.trim();
        Map<Integer, Pedido> porId = new HashMap<>();
        for (Pedido p : items) porId.put(p.getId(), p);

        // ── Datos de la orden ──
        OrdenPedido datos = ordenServicio.datosDe(numero);
        if (datos == null) {
            datos = new OrdenPedido();
            datos.setId(numero);
        }
        boolean eraMayorista = datos.isEsMayorista();
        boolean cambioTipoVenta = eraMayorista != mayorista;
        datos.setTelefono(telefono != null && !telefono.isBlank() ? telefono.trim() : null);
        datos.setMayorista(mayorista);
        if (hacerDescuento) {
            Double v = numeroONulo(descuentoValor);
            boolean porcentaje = !OrdenPedido.DESCUENTO_VALOR.equals(descuentoTipo);
            if (v == null || v <= 0) {
                redirectAttributes.addFlashAttribute("error", "Marcaste descuento pero no escribiste cuánto. No se cambió nada.");
                return volver;
            }
            if (porcentaje && v > 100) {
                redirectAttributes.addFlashAttribute("error", "El descuento no puede pasar del 100 %. No se cambió nada.");
                return volver;
            }
            datos.setDescuentoTipo(porcentaje ? OrdenPedido.DESCUENTO_PORCENTAJE : OrdenPedido.DESCUENTO_VALOR);
            datos.setDescuentoValor(v);
        } else {
            datos.setDescuentoTipo(null);
            datos.setDescuentoValor(null);
        }

        List<Pedido> quitar = new ArrayList<>();
        List<Pedido> recalcular = new ArrayList<>();   // existentes cuyo material cambia
        List<Pedido> nuevos = new ArrayList<>();
        // Selección manual de material de cada persiana que se vuelve a calcular (rollo, retazo, piezas)
        Map<Pedido, InventarioServicio.SeleccionManual> seleccionPorPedido = new java.util.IdentityHashMap<>();
        try {
            // ── Persianas (una fila por persiana; pId vacío = nueva) ──
            List<String> pId = textos(request, "pId");
            List<String> pDesc = textos(request, "pDescripcion");
            List<String> pAncho = textos(request, "pAncho");
            List<String> pAlto = textos(request, "pAlto");
            List<String> pColor = textos(request, "pColor");
            List<String> pMando = textos(request, "pMando");
            List<String> pCabezal = textos(request, "pCabezal");
            List<String> pPitillo = textos(request, "pPitillo");
            List<String> pPerfil = textos(request, "pColorPerfil");
            List<String> pCadenilla = textos(request, "pColorCadenilla");
            List<String> pEnrollado = textos(request, "pEnrollado");
            List<String> pSoportes = textos(request, "pSoportes");
            List<String> pQuitar = textos(request, "pQuitar");
            List<String> pTipoTubo = textos(request, "pTipoTubo");
            List<String> pTipoControl = textos(request, "pTipoControl");
            List<String> pRetazo = textos(request, "pRetazo");
            List<String> pRollo = textos(request, "pRollo");
            List<String> pPiezaTubo = textos(request, "pPiezaTubo");
            List<String> pPiezaCabezal = textos(request, "pPiezaCabezal");
            List<String> pPiezaPerfil = textos(request, "pPiezaPerfil");
            List<String> pPiezaCadenilla = textos(request, "pPiezaCadenilla");
            List<String> pPiezaPitillo = textos(request, "pPiezaPitillo");
            int n = pId.size();
            for (List<String> l : List.of(pDesc, pAncho, pAlto, pColor, pMando, pCabezal, pPitillo, pPerfil,
                    pCadenilla, pEnrollado, pSoportes, pQuitar, pTipoTubo, pTipoControl, pRetazo, pRollo,
                    pPiezaTubo, pPiezaCabezal, pPiezaPerfil, pPiezaCadenilla, pPiezaPitillo)) {
                if (l.size() != n) throw new ErrorFormulario("Error al leer las persianas del formulario. Recarga la página e intenta de nuevo.");
            }
            for (int i = 0; i < n; i++) {
                Integer id = parsearIdManual(pId.get(i));
                Pedido p = id != null ? porId.get(id) : null;
                if (id != null && (p == null || p.isVentaDirecta() || p.isRielOndaSerena())) {
                    throw new ErrorFormulario("Una de las persianas ya no es de este pedido. Recarga la página.");
                }
                if ("true".equals(pQuitar.get(i))) {
                    if (p != null) quitar.add(p);
                    continue;   // una fila nueva quitada simplemente no se crea
                }
                Double ancho = numeroONulo(pAncho.get(i)), alto = numeroONulo(pAlto.get(i));
                if (ancho == null || ancho <= 0 || alto == null || alto <= 0) {
                    throw new ErrorFormulario("La persiana #" + (i + 1) + " tiene el ancho o el alto vacío o malo.");
                }
                boolean cabezal = "true".equals(pCabezal.get(i));
                boolean pitillo = "true".equals(pPitillo.get(i));
                String perfil = Pedido.normalizarColor(pPerfil.get(i), Pedido.COLORES_PERFIL);
                String cadenilla = Pedido.normalizarColor(pCadenilla.get(i), Pedido.COLORES_CADENILLA);
                int soportes = limitarSoportesUnion((int) Math.round(numero(pSoportes.get(i))));
                String tipoTubo = normalizarTuboManual(pTipoTubo.get(i));
                String tipoControl = normalizarTuboManual(pTipoControl.get(i));
                InventarioServicio.SeleccionManual sel = new InventarioServicio.SeleccionManual();
                sel.retazoTelaId   = parsearIdManual(pRetazo.get(i));
                sel.rolloTelaId    = sel.retazoTelaId != null ? null : parsearIdManual(pRollo.get(i));
                sel.piezaTuboId    = parsearIdManual(pPiezaTubo.get(i));
                sel.piezaCabezalId = cabezal ? parsearIdManual(pPiezaCabezal.get(i)) : null;
                sel.piezaPesaId    = parsearIdManual(pPiezaPerfil.get(i));
                sel.piezaCuerdaId  = parsearIdManual(pPiezaCadenilla.get(i));
                sel.piezaPitilloId = pitillo ? parsearIdManual(pPiezaPitillo.get(i)) : null;
                boolean hayManual = sel.retazoTelaId != null || sel.rolloTelaId != null || sel.piezaTuboId != null
                        || sel.piezaCabezalId != null || sel.piezaPesaId != null || sel.piezaCuerdaId != null
                        || sel.piezaPitilloId != null;
                boolean nueva = p == null;
                if (nueva) {
                    p = new Pedido();
                    p.setCantidad(1);
                    p.setUsaConectorTope(false);
                    p.setOrdenId(numero);
                }
                double anchoRolloAntes = nueva ? -1 : p.getAnchoComercialUsado();
                boolean cambiaMaterial = nueva
                        || Math.abs(p.getAncho() - ancho) > 0.0005 || Math.abs(p.getAltura() - alto) > 0.0005
                        || !mismoTexto(p.getColorTelaDeseado(), pColor.get(i))
                        || Boolean.TRUE.equals(p.getUsaCabezal()) != cabezal
                        || Boolean.TRUE.equals(p.getUsaPitilloPesa()) != pitillo
                        || !mismoTexto(p.getColorPerfil(), perfil) || !mismoTexto(p.getColorCadenilla(), cadenilla)
                        || (p.getSoportesUnionIntermedio() != null ? p.getSoportesUnionIntermedio() : 0) != soportes
                        || !mismoTexto(p.getTuboManualElegido(), tipoTubo)
                        || !mismoTexto(p.getControlManualElegido(), tipoControl)
                        || hayManual;   // se escogió a mano de qué rollo o pieza cortar
                boolean cabezalAntes = Boolean.TRUE.equals(p.getUsaCabezal());
                p.setDescripcion(pDesc.get(i));
                p.setAncho(ancho);
                p.setAltura(alto);
                p.setColorTelaDeseado(pColor.get(i));
                p.setLadoControl(pMando.get(i));
                p.setUsaCabezal(cabezal);
                p.setUsaPitilloPesa(pitillo);
                p.setColorPerfil(perfil);
                p.setColorCadenilla(cadenilla);
                p.setEnrolladoContrario("true".equals(pEnrollado.get(i)));
                p.setSoportesUnionIntermedio(soportes);
                p.setTuboManualElegido(tipoTubo);
                p.setControlManualElegido(tipoControl);
                p.calcularFichaTecnica();
                if (nueva) p.calcularEstadoGeneral();
                seleccionPorPedido.put(p, sel);
                if (nueva || cambioTipoVenta || cabezalAntes != cabezal
                        || Math.abs(p.getAnchoComercialUsado() - anchoRolloAntes) > 0.001) {
                    p.setPrecioVentaM2(precioVentaServicio.precioPersianaM2(p.getAnchoComercialUsado(), cabezal, mayorista));
                }
                if (nueva) nuevos.add(p);
                else if (cambiaMaterial) recalcular.add(p);
            }

            // ── Rieles (rId vacío = nuevo) ──
            List<String> rId = textos(request, "rId");
            List<String> rDesc = textos(request, "rDescripcion");
            List<String> rAncho = textos(request, "rAncho");
            List<String> rAlto = textos(request, "rAlto");
            List<String> rPolea = textos(request, "rPolea");
            List<String> rBaston = textos(request, "rBaston");
            List<String> rApertura = textos(request, "rApertura");
            List<String> rQuitar = textos(request, "rQuitar");
            int nr = rId.size();
            for (List<String> l : List.of(rDesc, rAncho, rAlto, rPolea, rBaston, rApertura, rQuitar)) {
                if (l.size() != nr) throw new ErrorFormulario("Error al leer los rieles del formulario. Recarga la página e intenta de nuevo.");
            }
            for (int i = 0; i < nr; i++) {
                Integer id = parsearIdManual(rId.get(i));
                Pedido p = id != null ? porId.get(id) : null;
                if (id != null && (p == null || !p.isRielOndaSerena())) {
                    throw new ErrorFormulario("Uno de los rieles ya no es de este pedido. Recarga la página.");
                }
                if ("true".equals(rQuitar.get(i))) {
                    if (p != null) quitar.add(p);
                    continue;
                }
                Double ancho = numeroONulo(rAncho.get(i));
                if (ancho == null || ancho <= 0) {
                    throw new ErrorFormulario("El riel #" + (i + 1) + " tiene el ancho vacío o malo.");
                }
                double alto = parsearDoubleSeguro(rAlto.get(i), 0.0);
                boolean polea = "true".equals(rPolea.get(i));
                String baston = rBaston.get(i).isBlank() ? null : rBaston.get(i);
                String apertura = rApertura.get(i).isBlank() ? null : rApertura.get(i);
                boolean nuevo = p == null;
                if (nuevo) {
                    p = new Pedido();
                    p.setTipo("RIEL_ONDA_SERENA");
                    p.setCantidad(1);
                    p.setUsaCabezal(false);
                    p.setUsaPitilloPesa(false);
                    p.setUsaConectorTope(false);
                    p.setOrdenId(numero);
                }
                boolean poleaAntes = Boolean.TRUE.equals(p.getUsaPolea());
                boolean cambiaMaterial = nuevo
                        || Math.abs(p.getAncho() - ancho) > 0.0005 || poleaAntes != polea
                        || (!polea && !mismoTexto(p.getBastonElegido(), baston))
                        || !mismoTexto(p.getLadoApertura(), apertura);
                p.setDescripcion(rDesc.get(i));
                p.setAncho(ancho);
                p.setAltura(alto);
                p.setUsaPolea(polea);
                p.calcularFichaTecnica();
                p.setBastonElegido(baston);
                p.setLadoApertura(apertura);
                if (nuevo) p.calcularEstadoGeneral();
                if (nuevo || cambioTipoVenta || poleaAntes != polea) ponerPrecioRiel(p, true, mayorista);
                if (nuevo) nuevos.add(p);
                else if (cambiaMaterial) recalcular.add(p);
            }

            // ── Venta directa: solo se puede quitar ──
            List<String> vId = textos(request, "vId");
            List<String> vQuitar = textos(request, "vQuitar");
            for (int i = 0; i < vId.size() && i < vQuitar.size(); i++) {
                Integer id = parsearIdManual(vId.get(i));
                Pedido p = id != null ? porId.get(id) : null;
                if (p != null && p.isVentaDirecta() && "true".equals(vQuitar.get(i))) quitar.add(p);
            }
        } catch (ErrorFormulario e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return volver;
        }

        // Venta directa nueva (tela sola e insumos) que se agrega a este pedido
        VentaLeida ventaNueva = leerVentaDirecta(allParams);
        boolean hayVentaNueva = !(ventaNueva.telas.isEmpty() && ventaNueva.insumos.isEmpty() && ventaNueva.libres.isEmpty());

        // Productos que quedan en el pedido
        List<Pedido> quedan = new ArrayList<>();
        for (Pedido p : items) if (!quitar.contains(p)) quedan.add(p);
        quedan.addAll(nuevos);
        if (quedan.isEmpty() && !hayVentaNueva) {
            redirectAttributes.addFlashAttribute("error",
                    "Quitaste todos los productos. Si quieres borrar el pedido completo usa 🗑️ en la lista de pedidos.");
            return volver;
        }

        try {
            // 1) Los que se quitan: su material vuelve; sus insumos extra pasan al primero que queda
            Pedido receptorExtras = null;
            for (Pedido p : items) if (!quitar.contains(p)) { receptorExtras = p; break; }
            for (Pedido p : quitar) {
                if (p.isVentaDirecta() || receptorExtras == null) {
                    // La venta directa devuelve todo lo suyo (sus líneas "otro" también se anotan como extra)
                    inventarioServicio.revertirMaterialDe(p.getId());
                } else {
                    inventarioServicio.revertirMaterialSinExtras(p.getId());
                    for (MaterialUsado m : inventarioServicio.getHistorialDePedido(p.getId())) {
                        m.setPedidoId(receptorExtras.getId());   // los extras de la orden siguen en la orden
                        materialUsadoRepository.save(m);
                    }
                }
                if (p.isVentaDirecta()) ventaDirectaLineaRepository.deleteByPedidoId(p.getId());
                pedidoRepository.deleteById(p.getId());
            }
            // 2) Insumos adicionales: si se editaron, se devuelven todos los de antes (se descuentan otra vez abajo)
            List<InventarioServicio.ExtraInsumo> extrasNuevos = editarExtras ? leerExtrasComoLista(allParams) : null;
            if (editarExtras) {
                for (Pedido p : items) {
                    if (!quitar.contains(p) && !p.isVentaDirecta()) inventarioServicio.revertirSoloExtras(p.getId());
                }
            }
            // 3) Los que cambian: se devuelve su material (menos los extras) y se calcula de nuevo, junto con los nuevos,
            //    respetando lo que se haya escogido a mano (rollo, retazo, piezas)
            for (Pedido p : recalcular) inventarioServicio.revertirMaterialSinExtras(p.getId());
            List<Pedido> aPlanear = new ArrayList<>(recalcular);
            aPlanear.addAll(nuevos);
            List<InventarioServicio.SeleccionManual> selecciones = new ArrayList<>();
            for (Pedido p : aPlanear) selecciones.add(seleccionPorPedido.get(p));   // null en los rieles
            List<InventarioServicio.PlanPedido> planes = aPlanear.isEmpty()
                    ? new ArrayList<>() : inventarioServicio.planificarLote(aPlanear, selecciones);
            // 3) Guardar todo
            for (Pedido p : quedan) {
                p.setNombreDecorador(decorador);
                p.setNombreClienteFinal(cliente);
                if (p.getOrdenId() == null) p.setOrdenId(numero);
                pedidoRepository.save(p);
            }
            inventarioServicio.aplicarPlanes(planes);
            // 4) La venta directa nueva: se planea con el inventario como quedó (todo o nada)
            if (hayVentaNueva) {
                String desc = ventaDescripcion != null && !ventaDescripcion.isBlank() ? ventaDescripcion.trim() : "Venta directa";
                Pedido venta = crearVentaDirecta(decorador, cliente, desc, ventaNueva, null);
                venta.setOrdenId(numero);
                pedidoRepository.save(venta);
                quedan.add(venta);
            }
            // 5) Los insumos adicionales quedan anotados al primer producto que se fabrica
            if (editarExtras) {
                Pedido receptor = null;
                for (Pedido p : quedan) if (!p.isVentaDirecta()) { receptor = p; break; }
                if (receptor == null) receptor = quedan.get(0);
                inventarioServicio.procesarExtras(receptor, extrasNuevos);
                ponerPreciosExtras(datos, extrasNuevos);
            }
            ordenServicio.guardarDatos(datos);
            if (hayVentaNueva && guardarPrecios) guardarPreciosVenta(ventaNueva, mayorista);
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            deshacerTransaccion();
            redirectAttributes.addFlashAttribute("error", "No se cambió nada: " + e.getMessage());
            return volver;
        }

        double subtotal = OrdenServicio.totalVenta(quedan) + datos.getValorExtras();
        double total = subtotal - datos.descuentoSobre(subtotal);
        List<String> partes = new ArrayList<>();
        if (!recalcular.isEmpty()) partes.add(recalcular.size() + " producto(s) recalculados");
        if (!nuevos.isEmpty()) partes.add(nuevos.size() + " agregado(s)");
        if (!quitar.isEmpty()) partes.add(quitar.size() + " quitado(s)");
        if (hayVentaNueva) partes.add("venta directa agregada");
        redirectAttributes.addFlashAttribute("mensaje", "Pedido #" + numero + " actualizado"
                + (partes.isEmpty() ? "" : ": " + String.join(", ", partes))
                + ". Valor total: " + plata(total) + (datos.isTieneDescuento() ? " (con " + datos.getTextoDescuento() + " de descuento)" : "")
                + ". El inventario quedó reajustado.");
        return "redirect:/taller/pedidos";
    }

    /** Igual sin importar mayúsculas; vacío, "auto" y null cuentan como lo mismo. */
    private static boolean mismoTexto(String a, String b) {
        String x = a == null || a.isBlank() || "auto".equalsIgnoreCase(a.trim()) ? "" : a.trim();
        String y = b == null || b.isBlank() || "auto".equalsIgnoreCase(b.trim()) ? "" : b.trim();
        return x.equalsIgnoreCase(y);
    }

    // ─── Reporte de materiales ────────────────────────────────────────────
    @GetMapping("/reporte-materiales")
    public String reporteMateriales(
            @RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta,
            Model model) {
        LocalDateTime fechaDesde = (desde != null && !desde.isBlank()) ? LocalDateTime.parse(desde + "T00:00:00") : null;
        LocalDateTime fechaHasta = (hasta != null && !hasta.isBlank()) ? LocalDateTime.parse(hasta + "T23:59:59") : null;
        model.addAttribute("resumen", inventarioServicio.obtenerResumenConsumo(fechaDesde, fechaHasta));
        model.addAttribute("desde", desde != null ? desde : "");
        model.addAttribute("hasta", hasta != null ? hasta : "");
        return "fabrica/reporte_materiales";
    }
}