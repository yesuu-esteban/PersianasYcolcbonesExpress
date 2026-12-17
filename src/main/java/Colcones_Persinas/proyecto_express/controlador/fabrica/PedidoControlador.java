package Colcones_Persinas.proyecto_express.controlador.fabrica;

import Colcones_Persinas.proyecto_express.modelo.fabrica.Insumo;
import Colcones_Persinas.proyecto_express.modelo.fabrica.MaterialUsado;
import Colcones_Persinas.proyecto_express.modelo.fabrica.Pedido;
import Colcones_Persinas.proyecto_express.modelo.fabrica.PiezaInsumo;
import Colcones_Persinas.proyecto_express.modelo.fabrica.VentaDirectaLinea;
import Colcones_Persinas.proyecto_express.repository.fabrica.InsumoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.MaterialUsadoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.PedidoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.PiezaInsumoRepository;
import Colcones_Persinas.proyecto_express.repository.fabrica.VentaDirectaLineaRepository;
import Colcones_Persinas.proyecto_express.servicio.fabrica.CalculadoraCostoFabricacionServicio;
import Colcones_Persinas.proyecto_express.servicio.fabrica.InventarioServicio;
import Colcones_Persinas.proyecto_express.servicio.fabrica.PrecioVentaServicio;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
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
                    .filter(p -> tipoFiltroNorm == null || tipoFiltroNorm.equalsIgnoreCase(p.getTipo()))
                    .filter(p -> sistemaFiltroNorm == null
                            || p.isRielOndaSerena() || p.isVentaDirecta()
                            || ("con_cabezal".equalsIgnoreCase(sistemaFiltroNorm) == Boolean.TRUE.equals(p.getUsaCabezal())))
                    .collect(Collectors.toList());

            int tamanoPagina = 15;
            int totalFiltrados = pedidosFiltrados.size();
            int totalPaginas = (int) Math.ceil((double) totalFiltrados / tamanoPagina);
            if (totalPaginas == 0) totalPaginas = 1;
            int paginaActual = Math.max(0, Math.min(pagina, totalPaginas - 1));
            int desdeIdx = paginaActual * tamanoPagina;
            int hastaIdx = Math.min(desdeIdx + tamanoPagina, totalFiltrados);
            List<Pedido> pedidosPagina = (desdeIdx < hastaIdx)
                    ? pedidosFiltrados.subList(desdeIdx, hastaIdx)
                    : new ArrayList<>();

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
            @RequestParam(required = false, defaultValue = "0") int soportesUnion) {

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
        return inventarioServicio.previsualizar(p);
    }

    // ─── Previsualización AJAX — Riel de Onda Serena ───────────────────────
    @GetMapping("/previsualizar-material-riel")
    @ResponseBody
    public InventarioServicio.PrevisualizacionMaterial previsualizarMaterialRiel(
            @RequestParam double ancho,
            @RequestParam(required = false) Double altura,
            @RequestParam(required = false, defaultValue = "false") boolean usaPolea,
            @RequestParam(required = false) String bastonElegido,
            @RequestParam(required = false) String ladoApertura) {

        Pedido p = new Pedido();
        p.setTipo("RIEL_ONDA_SERENA");
        p.setAncho(ancho);
        p.setAltura(altura != null ? altura : 0.0);
        p.setUsaPolea(usaPolea);
        p.setBastonElegido(bastonElegido);
        p.setLadoApertura(ladoApertura);
        return inventarioServicio.previsualizarRiel(p);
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

        int n = anchos.size();
        if (cantidades.size() != n || alturas.size() != n ||
            colores.size()   != n || mandos.size()   != n ||
            descripciones.size() != n) {
            redirectAttributes.addFlashAttribute("error",
                "Error al leer el formulario: verifica que todos los campos estén completos.");
            return "redirect:/taller/nuevo";
        }

        List<Pedido> pedidosDelLote = new ArrayList<>();
        List<InventarioServicio.SeleccionManual> seleccionesDelLote = new ArrayList<>();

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
                p.setPrecioVentaM2(precioVentaServicio.precioPersianaM2(p.getAnchoComercialUsado()));
                pedidosDelLote.add(p);
                seleccionesDelLote.add(seleccion);
            }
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

        InventarioServicio.PlanVenta plan;
        try {
            plan = inventarioServicio.planificarVentaDirecta(venta.telas, venta.insumos, true);
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            redirectAttributes.addFlashAttribute("error", "No se guardó la venta: " + e.getMessage());
            return "redirect:/taller/nuevo";
        }

        Pedido pedido = new Pedido();
        pedido.setTipo("VENTA_DIRECTA");
        pedido.setNombreDecorador("Venta Directa");
        pedido.setNombreClienteFinal(nombreClienteFinal.trim());
        pedido.setDescripcion(descripcion != null ? descripcion.trim() : "");
        pedido.setUsaCabezal(false);
        pedido.setUsaPitilloPesa(false);
        pedido.setUsaConectorTope(false);
        pedido.setEnsamblado(true);
        pedido.setDespachado(true);
        pedido.calcularEstadoGeneral();

        try {
            pedidoRepository.save(pedido);
            inventarioServicio.aplicarVentaDirecta(pedido, plan);
            inventarioServicio.procesarExtras(pedido, venta.libres);
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            deshacerTransaccion();
            redirectAttributes.addFlashAttribute("error", "No se guardó nada: " + e.getMessage());
            return "redirect:/taller/nuevo";
        }

        // Lo vendido, con precio
        double total = 0;
        for (VentaDirectaLinea l : construirLineasVenta(pedido.getId(), venta)) {
            ventaDirectaLineaRepository.save(l);
            total += l.getTotal();
        }
        pedido.setTotalVenta(total);
        pedidoRepository.save(pedido);

        int preciosNuevos = guardarPrecios ? guardarPreciosVenta(venta) : 0;

        redirectAttributes.addFlashAttribute("mensaje", "Venta directa registrada correctamente."
                + (preciosNuevos > 0 ? " Se guardaron " + preciosNuevos + " precio(s) nuevo(s) como estándar." : ""));
        return "redirect:/taller/imprimir/" + pedido.getId();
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

    /** Guarda como nuevo estándar los precios de tela (por ancho de rollo) e insumos que se escribieron. */
    private int guardarPreciosVenta(VentaLeida v) {
        String usuario = usuarioActual();
        int cambiados = 0;
        for (InventarioServicio.ItemTelaVenta it : v.telas) {
            if (it.precioM2 == null || it.precioM2 <= 0) continue;
            // El alto va a lo ancho del rollo (si no cabe, se corta girado)
            double altoEnRollo = it.altoCorte <= 3.0 + 0.001 ? it.altoCorte : it.anchoCorte;
            double anchoRollo = PrecioVentaServicio.anchoComercialPara(altoEnRollo);
            if (precioVentaServicio.guardar(PrecioVentaServicio.claveTela(anchoRollo),
                    PrecioVentaServicio.nombreTela(anchoRollo), it.precioM2, usuario)) cambiados++;
        }
        for (InventarioServicio.ExtraInsumo ex : v.insumos) {
            if (ex.precio == null || ex.precio <= 0) continue;
            Insumo insumo = v.catalogo.get(ex.insumoId);
            String nombre = insumo != null
                    ? insumo.getNombre() + (Boolean.TRUE.equals(insumo.getTieneMedida()) ? " (por metro)" : " (por unidad)")
                    : "Insumo #" + ex.insumoId;
            if (precioVentaServicio.guardar(PrecioVentaServicio.claveInsumo(ex.insumoId), nombre, ex.precio, usuario)) cambiados++;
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
            i++;
            if (cantidadStr.isEmpty()) continue;
            double cantidad;
            try { cantidad = Double.parseDouble(cantidadStr); } catch (NumberFormatException e) { continue; }
            if (cantidad <= 0) continue;

            InventarioServicio.ExtraInsumo ex = new InventarioServicio.ExtraInsumo();
            ex.cantidad = cantidad;
            if (!insumoIdStr.isEmpty() && !insumoIdStr.equals("libre")) {
                try { ex.insumoId = Integer.parseInt(insumoIdStr); } catch (NumberFormatException ignored) {}
            }
            lista.add(ex);
        }
        return lista;
    }

    private double parsearDoubleSeguro(String texto, double porDefecto) {
        if (texto == null || texto.isBlank()) return porDefecto;
        try { return Double.parseDouble(texto); } catch (NumberFormatException e) { return porDefecto; }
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

        int n = anchos.size();
        if (cantidades.size() != n || alturas.size() != n || descripciones.size() != n) {
            redirectAttributes.addFlashAttribute("error",
                    "Error al leer el formulario: verifica que todos los rieles estén completos.");
            return "redirect:/taller/nuevo";
        }

        List<Pedido> pedidosDelLote = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            double ancho;
            try {
                ancho = Double.parseDouble(anchos.get(i).trim());
            } catch (Exception e) {
                redirectAttributes.addFlashAttribute("error",
                        "El ancho del riel #" + (i + 1) + " no es válido.");
                return "redirect:/taller/nuevo";
            }
            if (ancho <= 0) {
                redirectAttributes.addFlashAttribute("error",
                        "El ancho del riel #" + (i + 1) + " debe ser mayor a 0.");
                return "redirect:/taller/nuevo";
            }
            double altura = parsearDoubleSeguro(alturas.get(i), 0.0);

            boolean usaPolea = leerBooleanoFila(allParams, "usaPolea", i, false);
            String bastonElegido = leerTextoOpcionalFila(allParams, "bastonElegido", i);
            String ladoApertura = leerTextoOpcionalFila(allParams, "ladoApertura", i);

            int cantidad = cantidades.get(i);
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
                pedidosDelLote.add(p);
            }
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

    // ─── Formulario editar ────────────────────────────────────────────────
    @GetMapping("/editar/{id}")
    public String mostrarFormularioEditar(@PathVariable("id") int id, Model model) {
        Pedido pedido = pedidoRepository.findById(id).orElseThrow();

        if (pedido.isRielOndaSerena()) {
            model.addAttribute("pedido", pedido);
            model.addAttribute("catalogoInsumos", insumoRepository.findAllByOrderByNombreAsc());
            model.addAttribute("piezasDisponibles", inventarioServicio.getTodasLasPiezas());

            List<MaterialUsado> extrasExistentes = inventarioServicio.getHistorialDePedido(id).stream()
                    .filter(m -> "EXTRA".equals(m.getTipoMaterial()))
                    .collect(Collectors.toList());
            model.addAttribute("extrasExistentes", extrasExistentes);

            return "fabrica/editar_pedido_riel";
        }

        model.addAttribute("pedido",            pedido);
        model.addAttribute("listaColores",       Arrays.asList("Blanco", "Gris", "Fawn", "Vainilla"));
        model.addAttribute("rollosDisponibles",  inventarioServicio.getTodosLosRollos());
        model.addAttribute("piezasDisponibles",  inventarioServicio.getTodasLasPiezas());
        model.addAttribute("retazosDisponibles", inventarioServicio.getTodosLosRetazos());
        model.addAttribute("catalogoInsumos",    insumoRepository.findAllByOrderByNombreAsc());
        model.addAttribute("opcionesControl",    opcionesControl());

        List<MaterialUsado> extrasExistentes = inventarioServicio.getHistorialDePedido(id).stream()
                .filter(m -> "EXTRA".equals(m.getTipoMaterial()))
                .collect(Collectors.toList());
        model.addAttribute("extrasExistentes", extrasExistentes);

        return "fabrica/editar_pedido";
    }

    // ─── Guardar edición (fabricación) ──────────────────────────────────────
    @PostMapping("/editar/{id}")
    @org.springframework.transaction.annotation.Transactional
    public String guardarEdicion(
            @PathVariable("id") int id,
            @RequestParam String nombreDecorador,
            @RequestParam String nombreClienteFinal,
            @RequestParam String descripcion,
            @RequestParam double ancho,
            @RequestParam double altura,
            @RequestParam String colorTelaDeseado,
            @RequestParam String ladoControl,
            @RequestParam String estado,
            @RequestParam(required = false, defaultValue = "false") boolean usaCabezal,
            @RequestParam(required = false, defaultValue = "true")  boolean usaPitilloPesa,
            @RequestParam(required = false, defaultValue = "true")  boolean usaConectorTope,
            @RequestParam(required = false) String tipoTuboManual,
            @RequestParam(required = false) String tipoControlManual,
            @RequestParam(required = false) String colorPerfil,
            @RequestParam(required = false) String colorCadenilla,
            @RequestParam(required = false, defaultValue = "false") boolean enrolladoContrario,
            @RequestParam(required = false, defaultValue = "0") int soportesUnion,
            @RequestParam(required = false) String rolloManual,
            @RequestParam(required = false) String retazoManual,
            @RequestParam(required = false) String tuboManual,
            @RequestParam(required = false) String cabezalManual,
            @RequestParam(required = false) String pesaManual,
            @RequestParam(required = false) String cuerdaManual,
            @RequestParam(required = false) String pitilloManual,
            @RequestParam Map<String, String> allParams,
            RedirectAttributes redirectAttributes) {

        Pedido pedido = pedidoRepository.findById(id).orElseThrow();

        if (pedido.isRielOndaSerena()) {
            redirectAttributes.addFlashAttribute("error",
                    "Este pedido es un Riel de Onda Serena; usa su propio formulario de edición.");
            return "redirect:/taller/editar/" + id;
        }

        pedido.setNombreDecorador(nombreDecorador);
        pedido.setNombreClienteFinal(nombreClienteFinal);
        pedido.setDescripcion(descripcion);
        double anchoRolloAntes = pedido.getAnchoComercialUsado();
        pedido.setAncho(ancho);
        pedido.setAltura(altura);
        // Si con la medida nueva cambia el ancho de rollo, cambia el valor del m²
        if (Math.abs(pedido.getAnchoComercialUsado() - anchoRolloAntes) > 0.001) {
            pedido.setPrecioVentaM2(precioVentaServicio.precioPersianaM2(pedido.getAnchoComercialUsado()));
        }
        pedido.setColorTelaDeseado(colorTelaDeseado);
        pedido.setLadoControl(ladoControl);
        pedido.setUsaCabezal(usaCabezal);
        pedido.setUsaPitilloPesa(usaPitilloPesa);
        pedido.setUsaConectorTope(usaConectorTope);

        pedido.setTuboManualElegido(normalizarTuboManual(tipoTuboManual));
        pedido.setControlManualElegido(normalizarTuboManual(tipoControlManual));
        pedido.setColorPerfil(Pedido.normalizarColor(colorPerfil, Pedido.COLORES_PERFIL));
        pedido.setColorCadenilla(Pedido.normalizarColor(colorCadenilla, Pedido.COLORES_CADENILLA));
        pedido.setEnrolladoContrario(enrolladoContrario);
        pedido.setSoportesUnionIntermedio(limitarSoportesUnion(soportesUnion));
        pedido.calcularFichaTecnica();
        if (estado != null && !estado.isBlank()) {
            pedido.setEstado(estado);
        } else {
            pedido.calcularEstadoGeneral();
        }

        InventarioServicio.SeleccionManual seleccion = new InventarioServicio.SeleccionManual();
        seleccion.rolloTelaId    = parsearIdManual(rolloManual);
        seleccion.retazoTelaId   = parsearIdManual(retazoManual);
        seleccion.piezaTuboId    = parsearIdManual(tuboManual);
        seleccion.piezaCabezalId = parsearIdManual(cabezalManual);
        seleccion.piezaPesaId    = parsearIdManual(pesaManual);
        seleccion.piezaCuerdaId  = parsearIdManual(cuerdaManual);
        seleccion.piezaPitilloId = parsearIdManual(pitilloManual);

        if (seleccion.rolloTelaId != null && seleccion.retazoTelaId != null) {
            seleccion.retazoTelaId = null;
        }

        try {
            inventarioServicio.revertirMaterialDe(id);
        } catch (Exception e) {
            deshacerTransaccion();
            redirectAttributes.addFlashAttribute("error",
                    "No se pudo revertir el material del pedido: " + e.getMessage());
            return "redirect:/taller/editar/" + id;
        }

        // Si algo falla de aquí en adelante se deshace TODO (también la devolución
        // del material de arriba), así el pedido y el inventario quedan como estaban.
        List<InventarioServicio.PlanPedido> planes;
        try {
            planes = inventarioServicio.planificarLote(
                    Collections.singletonList(pedido), Collections.singletonList(seleccion));
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            deshacerTransaccion();
            redirectAttributes.addFlashAttribute("error",
                    "No hay suficiente material para la nueva configuración (no se cambió nada): " + e.getMessage());
            return "redirect:/taller/editar/" + id;
        }

        try {
            pedidoRepository.save(pedido);
            inventarioServicio.aplicarPlanes(planes);
            procesarExtras(pedido, allParams);
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            deshacerTransaccion();
            redirectAttributes.addFlashAttribute("error",
                    "No se cambió nada: " + e.getMessage());
            return "redirect:/taller/editar/" + id;
        }

        redirectAttributes.addFlashAttribute("mensaje", "Pedido actualizado. Inventario reajustado correctamente.");
        return "redirect:/taller/pedidos";
    }

    // ─── Guardar edición (Riel de Onda Serena) ─────────────────────────────
    @PostMapping("/editar-riel/{id}")
    @org.springframework.transaction.annotation.Transactional
    public String guardarEdicionRiel(
            @PathVariable("id") int id,
            @RequestParam String nombreDecorador,
            @RequestParam String nombreClienteFinal,
            @RequestParam(required = false) String descripcion,
            @RequestParam double ancho,
            @RequestParam(required = false) Double altura,
            @RequestParam(required = false, defaultValue = "false") boolean usaPolea,
            @RequestParam(required = false) String bastonElegido,
            @RequestParam(required = false) String ladoApertura,
            @RequestParam Map<String, String> allParams,
            RedirectAttributes redirectAttributes) {

        Pedido pedido = pedidoRepository.findById(id).orElseThrow();

        if (!pedido.isRielOndaSerena()) {
            redirectAttributes.addFlashAttribute("error",
                    "Este pedido no es un Riel de Onda Serena.");
            return "redirect:/taller/pedidos";
        }
        if (ancho <= 0) {
            redirectAttributes.addFlashAttribute("error", "El ancho debe ser mayor a 0.");
            return "redirect:/taller/editar/" + id;
        }

        try {
            inventarioServicio.revertirMaterialDe(id);
        } catch (Exception e) {
            deshacerTransaccion();
            redirectAttributes.addFlashAttribute("error",
                    "No se pudo revertir el material del pedido: " + e.getMessage());
            return "redirect:/taller/editar/" + id;
        }

        pedido.setNombreDecorador(nombreDecorador);
        pedido.setNombreClienteFinal(nombreClienteFinal);
        pedido.setDescripcion(descripcion != null ? descripcion : "");
        pedido.setAncho(ancho);
        pedido.setAltura(altura != null ? altura : 0.0);
        pedido.setUsaPolea(usaPolea);
        pedido.calcularFichaTecnica();
        pedido.setBastonElegido(bastonElegido);
        pedido.setLadoApertura(ladoApertura);

        List<InventarioServicio.PlanPedido> planes;
        try {
            planes = inventarioServicio.planificarLote(Collections.singletonList(pedido), null);
            List<InventarioServicio.ExtraInsumo> extras = leerExtrasComoLista(allParams);
            inventarioServicio.verificarExtras(extras);
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            deshacerTransaccion();
            redirectAttributes.addFlashAttribute("error",
                    "No hay suficiente material para la nueva configuración (no se cambió nada): " + e.getMessage());
            return "redirect:/taller/editar/" + id;
        }

        try {
            pedidoRepository.save(pedido);
            inventarioServicio.aplicarPlanes(planes);
            procesarExtras(pedido, allParams);
        } catch (InventarioServicio.MaterialInsuficienteException e) {
            deshacerTransaccion();
            redirectAttributes.addFlashAttribute("error",
                    "No se cambió nada: " + e.getMessage());
            return "redirect:/taller/editar/" + id;
        }

        redirectAttributes.addFlashAttribute("mensaje",
                "Pedido de Riel de Onda Serena actualizado. Inventario reajustado correctamente.");
        return "redirect:/taller/pedidos";
    }

    // ═══════════════════════════════════════════════════════════════
    // INSUMOS EXTRAS
    // ═══════════════════════════════════════════════════════════════

   private void procesarExtras(Pedido pedido, Map<String, String> allParams) {
        int i = 0;
        while (allParams.containsKey("extraCantidad[" + i + "]")) {
            String cantidadStr  = allParams.getOrDefault("extraCantidad[" + i + "]", "").trim();
            String insumoIdStr  = allParams.getOrDefault("extraInsumoId[" + i + "]", "").trim();
            String nombreLibre  = allParams.getOrDefault("extraNombreLibre[" + i + "]", "").trim();
            String unidad       = allParams.getOrDefault("extraUnidad["       + i + "]", "und").trim();
            String piezaIdStr   = allParams.getOrDefault("extraPiezaId["      + i + "]", "auto").trim();
            i++;

            if (cantidadStr.isEmpty()) continue;
            double cantidad;
            try { cantidad = Double.parseDouble(cantidadStr); } catch (NumberFormatException e) { continue; }
            if (cantidad <= 0) continue;

            MaterialUsado registro = new MaterialUsado();
            registro.setPedidoId(pedido.getId());
            registro.setTipoMaterial("EXTRA");
            registro.setMetrosUsados(cantidad);
            registro.setMetrosSobrantes(0);
            registro.setSeleccionManual(true);

            if (!insumoIdStr.isEmpty() && !insumoIdStr.equals("libre")) {
                try {
                    int insumoId = Integer.parseInt(insumoIdStr);
                    Insumo insumo = insumoRepository.findById(insumoId).orElse(null);

                    if (insumo != null) {
                        if (Boolean.TRUE.equals(insumo.getTieneMedida())) {
                            boolean piezaManual = !piezaIdStr.isEmpty() && !piezaIdStr.equalsIgnoreCase("auto");

                            if (piezaManual) {
                                Integer piezaId = null;
                                try { piezaId = Integer.parseInt(piezaIdStr); } catch (NumberFormatException ignored) {}

                                PiezaInsumo pieza = (piezaId != null)
                                        ? piezaInsumoRepository.findById(piezaId).orElse(null)
                                        : null;

                                if (pieza == null || pieza.getInsumo() == null || pieza.getInsumo().getId() != insumoId) {
                                    piezaManual = false;
                                } else {
                                    if (pieza.getLargoRestante() < cantidad - 0.001) {
                                        throw new InventarioServicio.MaterialInsuficienteException(
                                            "La pieza #" + piezaId + " de \"" + insumo.getNombre() + "\" no tiene suficiente material ("
                                            + pieza.getLargoRestante() + " m disponibles, " + cantidad + " m necesarios).");
                                    }
                                    pieza.setLargoRestante(Math.round((pieza.getLargoRestante() - cantidad) * 1000.0) / 1000.0);
                                    piezaInsumoRepository.save(pieza);
                                    registro.setPiezaInsumoId(pieza.getId());
                                    registro.setFuenteDescripcion(insumo.getNombre()
                                            + " (#" + pieza.getId() + ") [extra] (" + cantidad + " " + unidad + ") — pieza elegida por ti");
                                }
                            }

                            if (!piezaManual) {
                                List<PiezaInsumo> piezas = piezaInsumoRepository
                                        .findByInsumoIdAndLargoRestanteGreaterThanOrderByLargoRestanteAsc(insumoId, 0.0);
                                double restante = cantidad;
                                for (PiezaInsumo pieza : piezas) {
                                    if (restante <= 0.001) break;
                                    double aUsar = Math.min(pieza.getLargoRestante(), restante);
                                    pieza.setLargoRestante(
                                            Math.round((pieza.getLargoRestante() - aUsar) * 1000.0) / 1000.0);
                                    piezaInsumoRepository.save(pieza);
                                    restante = Math.round((restante - aUsar) * 1000.0) / 1000.0;
                                }
                                if (restante > 0.001) {
                                    throw new InventarioServicio.MaterialInsuficienteException(
                                            "No hay suficiente \"" + insumo.getNombre() + "\" para completar el insumo extra.");
                                }
                                registro.setFuenteDescripcion(insumo.getNombre()
                                        + " [extra] (" + cantidad + " " + unidad + ")");
                            }
                        } else {
                            int cantInt = (int) Math.round(cantidad);
                            int disponible = insumo.getStockUnidades() != null ? insumo.getStockUnidades() : 0;
                            int nuevoStock = Math.max(0, disponible - cantInt);
                            insumo.setStockUnidades(nuevoStock);
                            insumoRepository.save(insumo);
                            registro.setMetrosSobrantes(nuevoStock);
                            registro.setFuenteDescripcion(insumo.getNombre()
                                    + " [extra] (" + cantInt + " und.)");
                        }
                    } else {
                        registro.setFuenteDescripcion("Insumo #" + insumoIdStr + " [extra, no encontrado]");
                    }
                } catch (NumberFormatException e) {
                    registro.setFuenteDescripcion(insumoIdStr + " [extra]");
                }
            } else {
                String desc = nombreLibre.isEmpty() ? "Insumo adicional" : nombreLibre;
                registro.setFuenteDescripcion(desc + " [extra libre, sin descuento] ("
                        + cantidad + " " + unidad + ")");
            }

            materialUsadoRepository.save(registro);
        }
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
        p.calcularFichaTecnica();
        model.addAttribute("pedido", p);
        model.addAttribute("nombresAmigables", construirNombresAmigables());

        if (!p.isVentaDirecta() && !p.isRielOndaSerena()) {
            model.addAttribute("resultadoCostoFabricacion", calculadoraCostoFabricacionServicio.calcular(p));
        }

        List<MaterialUsado> historial = inventarioServicio.getHistorialDePedido(id);
        model.addAttribute("historialMaterial", historial);

        if (p.isVentaDirecta()) {
            List<VentaDirectaLinea> lineas = ventaDirectaLineaRepository.findByPedidoIdOrderByOrdenAsc(id);
            model.addAttribute("lineasVenta", lineas);
            model.addAttribute("totalVenta", lineas.stream().mapToDouble(VentaDirectaLinea::getTotal).sum());
            return "fabrica/imprimir_pedido";
        }

        if (p.isRielOndaSerena()) {
            MaterialUsado materialRiel = historial.stream()
                    .filter(m -> "RIEL".equals(m.getTipoMaterial()) || "RIEL_ONDA_SERENA".equals(m.getTipoMaterial()))
                    .findFirst().orElse(null);
            model.addAttribute("materialRiel", materialRiel);

            MaterialUsado materialRielPines = historial.stream()
                    .filter(m -> "ROACHINA".equals(m.getTipoMaterial()))
                    .findFirst().orElse(null);
            model.addAttribute("materialRielPines", materialRielPines);

            MaterialUsado materialRiata = historial.stream()
                    .filter(m -> "RIATA".equals(m.getTipoMaterial()))
                    .findFirst().orElse(null);
            model.addAttribute("materialRiata", materialRiata);

            MaterialUsado materialCuerdaOnda = historial.stream()
                    .filter(m -> "CORDÓN".equals(m.getTipoMaterial()) || "CORDON".equals(m.getTipoMaterial())
                            || "CUERDA_ONDA_SERENA".equals(m.getTipoMaterial()))
                    .findFirst().orElse(null);
            model.addAttribute("materialCuerdaOnda", materialCuerdaOnda);

        } else {
            MaterialUsado materialTela = historial.stream()
                    .filter(m -> "TELA".equals(m.getTipoMaterial()) || "RETAZO".equals(m.getTipoMaterial()))
                    .findFirst().orElse(null);
            model.addAttribute("materialTela", materialTela);
            model.addAttribute("esRetazo", materialTela != null && "RETAZO".equals(materialTela.getTipoMaterial()));

            MaterialUsado materialTubo = historial.stream()
                    .filter(m -> m.getFuenteDescripcion() != null
                            && m.getFuenteDescripcion().toLowerCase().startsWith("tubo"))
                    .findFirst().orElse(null);
            model.addAttribute("materialTubo", materialTubo);

            MaterialUsado materialPesa = historial.stream()
                    .filter(m -> m.getFuenteDescripcion() != null
                            && (m.getFuenteDescripcion().toLowerCase().startsWith("perfil plano")
                                || m.getFuenteDescripcion().toLowerCase().startsWith("pesa")))
                    .findFirst().orElse(null);
            model.addAttribute("materialPesa", materialPesa);

            MaterialUsado materialCadenilla = historial.stream()
                    .filter(m -> m.getFuenteDescripcion() != null
                            && (m.getFuenteDescripcion().toLowerCase().startsWith("cadenilla")
                                || m.getFuenteDescripcion().toLowerCase().startsWith("cuerda (")))
                    .findFirst().orElse(null);
            model.addAttribute("materialCadenilla", materialCadenilla);

            MaterialUsado materialCabezal = historial.stream()
                    .filter(m -> m.getFuenteDescripcion() != null
                            && m.getFuenteDescripcion().toLowerCase().startsWith("cabezal"))
                    .findFirst().orElse(null);
            model.addAttribute("materialCabezal", materialCabezal);
        }

        List<MaterialUsado> extrasHistorial = historial.stream()
                .filter(m -> "EXTRA".equals(m.getTipoMaterial()))
                .collect(Collectors.toList());
        model.addAttribute("extrasHistorial", extrasHistorial);

        return "fabrica/imprimir_pedido";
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