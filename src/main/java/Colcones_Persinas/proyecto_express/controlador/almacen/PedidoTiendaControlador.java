package Colcones_Persinas.proyecto_express.controlador.almacen;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

import Colcones_Persinas.proyecto_express.modelo.almacen.DetallePedidoTienda;
import Colcones_Persinas.proyecto_express.modelo.almacen.PedidoTienda;
import Colcones_Persinas.proyecto_express.modelo.cotizaciones.CitaCotizacion;
import Colcones_Persinas.proyecto_express.repository.cotizaciones.CitaCotizacionRepository;
import Colcones_Persinas.proyecto_express.repository.almacen.PedidoTiendaRepository;
import Colcones_Persinas.proyecto_express.repository.contabilidad.CuentaContableRepository;
import Colcones_Persinas.proyecto_express.repository.instalaciones.TareaCalendarioRepository;
import Colcones_Persinas.proyecto_express.servicio.contabilidad.ContabilidadServicio;
import Colcones_Persinas.proyecto_express.servicio.contabilidad.VentasAlmacenServicio;
import Colcones_Persinas.proyecto_express.servicio.instalaciones.CalendarioServicio;
import Colcones_Persinas.proyecto_express.servicio.tienda.TiendaServicio;

/**
 * Controlador del módulo de Almacén (antes llamado "Tienda").
 * IMPORTANTE: los nombres de clase, entidad (PedidoTienda), repositorio
 * y roles internos (ROLE_TIENDA / ROLE_TIENDA_ADMIN) se conservan igual
 * en el código y en la base de datos para no romper usuarios ni datos
 * ya existentes. Solo cambian las RUTAS visibles (/almacen/...) y los
 * TEXTOS que ve el usuario (plantillas "almacen/...").
 *
 * Relación con el módulo /instalaciones:
 *  - Cuando un pedido pasa a "En Bodega", aparece solo en "Instalaciones pendientes".
 *  - Cuando pasa a "Instalado" o "Terminado", su instalación queda terminada (verde en el
 *    calendario). Si vuelve a un estado anterior, la instalación vuelve a quedar pendiente.
 *  - "Garantía" y "Cancelado" piden la RAZÓN. Su instalación se pone igual en el calendario,
 *    y la razón se ve en el listado (y en las pestañas Garantías / Cancelados de Instalaciones).
 *
 * Relación con la tienda virtual:
 *  - La tienda es un módulo aparte con sus propios pedidos. Los pedidos viejos que la tienda
 *    creó aquí (vendedor "Tienda virtual") ya NO se muestran en el listado ni en el reporte:
 *    ahora se ven en Tienda virtual → Pedidos.
 *
 * Relación con /cotizaciones:
 *  - Cuando una cotización se marca "Vendida", se abre /almacen/nuevo?cotizacion=ID con los datos
 *    del cliente ya puestos (nombre, celular, dirección, vendedor y notas). Al guardar el pedido,
 *    la cotización queda con el número del pedido.
 *  - Las vendidas que todavía no tienen pedido salen arriba del listado para pasarlas a pedido.
 *
 * Relación con /contabilidad:
 *  - Cada abono (el inicial de un pedido nuevo y los que se agregan con "+") pide a qué
 *    cuenta entró la plata, y queda anotado solo como ingreso en Contabilidad.
 *  - Corregir el abono editando el pedido NO cambia la contabilidad: ese ajuste se hace
 *    en Contabilidad → Movimientos.
 */
@Controller
@RequestMapping("/almacen")
public class PedidoTiendaControlador {

    // Cuántos pedidos se muestran por página en el listado.
    private static final int TAMANO_PAGINA = 10;

    /** Los estados de un pedido del almacén, en orden (son los recuadros de arriba del listado). */
    public static final List<String> ESTADOS_PEDIDO =
            List.of("Pendiente", "Pedido", "En Bodega", "Instalado", "Terminado", "Garantía", "Cancelado");

    /** ¿Mismo estado? Sin importar mayúsculas ni tildes ("Garantia" = "Garantía"). */
    private static boolean mismoEstado(String a, String b) {
        if (a == null || b == null) return false;
        java.util.function.Function<String, String> n = x -> java.text.Normalizer.normalize(x.trim(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT);
        return n.apply(a).equals(n.apply(b));
    }

    @Autowired
    private PedidoTiendaRepository pedidoTiendaRepository;

    // ── NUEVO ──
    @Autowired
    private TareaCalendarioRepository tareaCalendarioRepository;

    // ── NUEVO: para pintar en verde las instalaciones cuando el pedido pasa a "Instalado"/"Terminado" ──
    @Autowired
    private CalendarioServicio calendarioServicio;

    // ── NUEVO: los abonos quedan anotados como ingresos en Contabilidad ──
    @Autowired
    private ContabilidadServicio contabilidadServicio;

    @Autowired
    private CuentaContableRepository cuentaContableRepository;

    // ── NUEVO: cotizaciones vendidas que pasan a pedido ──
    @Autowired
    private CitaCotizacionRepository citaCotizacionRepository;

    // ── NUEVO: fotos y videos de cada pedido (garantías…) ──
    @Autowired
    private Colcones_Persinas.proyecto_express.servicio.adjuntos.AdjuntoServicio adjuntoServicio;

    @PreAuthorize("hasAnyRole('TIENDA','ADMIN')")
    @GetMapping("/nuevo")
    public String mostrarFormulario(@RequestParam(name = "cotizacion", required = false) Integer cotizacion,
                                    Model model, RedirectAttributes redirectAttributes) {
        PedidoTienda pedido = new PedidoTienda();
        pedido.agregarDetalle(new DetallePedidoTienda());

        // ── NUEVO: viene de una cotización vendida → los datos del cliente ya van puestos ──
        if (cotizacion != null) {
            CitaCotizacion cita = citaCotizacionRepository.findById(cotizacion).orElse(null);
            if (cita == null) {
                redirectAttributes.addFlashAttribute("error", "Esa cotización ya no existe.");
                return "redirect:/almacen/listado";
            }
            if (cita.getPedidoId() != null) {
                redirectAttributes.addFlashAttribute("error", "La cotización de " + cita.getNombreCliente()
                        + " ya se pasó a pedido (pedido #" + cita.getPedidoId() + ").");
                return "redirect:/almacen/listado";
            }
            llenarDesdeCotizacion(pedido, cita);
            model.addAttribute("cotizacionOrigen", cita);
        }
        model.addAttribute("pedidoTienda", pedido);
        model.addAttribute("cuentasContables", cuentaContableRepository.findByActivaTrueOrderByOrdenAscNombreAsc());
        return "almacen/formulario";
    }

    @PreAuthorize("hasAnyRole('TIENDA','ADMIN')")
    @PostMapping("/guardar")
    public String guardarPedido(@ModelAttribute PedidoTienda pedidoTienda,
                                @RequestParam(name = "cuentaAbonoId", required = false) Integer cuentaAbonoId,
                                @RequestParam(name = "cotizacionId", required = false) Integer cotizacionId,
                                RedirectAttributes redirectAttributes) {
        List<String> errores = validarProductos(pedidoTienda.getDetalles());
        errores.addAll(validarPrecios(pedidoTienda));
        // ── NUEVO: si el cliente dejó abono, hay que decir a qué cuenta entró ──
        boolean hayAbono = pedidoTienda.getAbono() != null && pedidoTienda.getAbono().compareTo(BigDecimal.ZERO) > 0;
        if (hayAbono && !contabilidadServicio.existeCuenta(cuentaAbonoId)) {
            errores.add("Elige a qué cuenta entró el abono.");
        }
        if (!errores.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", String.join(" ", errores));
            return cotizacionId != null ? "redirect:/almacen/nuevo?cotizacion=" + cotizacionId : "redirect:/almacen/nuevo";
        }

        // Si el jefe no eligió una fecha de inicio manual en el formulario
        // (campo "Fecha de inicio del pedido"), se usa el momento actual,
        // igual que se hacía antes con el valor por defecto del campo en
        // la entidad (LocalDateTime.now()).
        if (pedidoTienda.getFechaPedido() == null) {
            pedidoTienda.setFechaPedido(LocalDateTime.now());
        }

        recalcularTotales(pedidoTienda);
        pedidoTiendaRepository.save(pedidoTienda);

        // ── NUEVO: el abono inicial queda como ingreso en Contabilidad ──
        if (hayAbono) {
            contabilidadServicio.registrarAbonoAlmacen(pedidoTienda, pedidoTienda.getAbono(), cuentaAbonoId, usuarioActual());
        }

        // ── NUEVO: la cotización vendida queda con el número de este pedido ──
        if (cotizacionId != null) {
            citaCotizacionRepository.findById(cotizacionId).ifPresent(cita -> {
                if (cita.getPedidoId() == null) {
                    cita.setPedidoId(pedidoTienda.getId());
                    if (!cita.isVendida()) {
                        cita.setEstado(CitaCotizacion.VENDIDA);
                        cita.setMotivoEstado(null);
                        cita.setFechaEstado(LocalDateTime.now(CitaCotizacion.ZONA));
                        cita.setEstadoPor(usuarioActual());
                    }
                    citaCotizacionRepository.save(cita);
                }
            });
        }

        redirectAttributes.addFlashAttribute("mensaje", "Pedido registrado correctamente.");
        return "redirect:/almacen/listado";
    }

    /** Pone en el pedido nuevo lo que ya se sabe del cliente desde la cotización. */
    private static void llenarDesdeCotizacion(PedidoTienda pedido, CitaCotizacion cita) {
        pedido.setNombreCliente(cita.getNombreCliente());
        pedido.setTelefono(cita.getCelular());
        pedido.setDireccion(cita.getDireccionCompleta());
        pedido.setVendedor(vendedorDeLaLista(cita.getVendedor()));
        StringBuilder d = new StringBuilder("Cotización del ").append(cita.getFechaTexto())
                .append(" (").append(cita.getHoraTexto()).append(")");
        if (cita.getAsesor() != null && !cita.getAsesor().isBlank()) d.append(" · asesor: ").append(cita.getAsesor().trim());
        if (cita.getNotas() != null && !cita.getNotas().isBlank()) d.append(". ").append(cita.getNotas().trim());
        pedido.setDescripcion(d.toString());
    }

    /**
     * El vendedor de la cotización se escribe a mano; si es uno de la lista del formulario
     * ("Fabián Andrés", "Carlos Andrés" = El Mono / Andrés) se deja tal cual sale en la lista.
     * Si no, va escrito (el formulario lo muestra en "Otro").
     */
    private static String vendedorDeLaLista(String vendedor) {
        if (vendedor == null) return "";
        String v = java.text.Normalizer.normalize(vendedor, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT).trim();
        if (v.equals("fabian") || v.startsWith("fabian andres")) return "Fabián Andrés";   // Fabián López no: va escrito
        if (v.contains("mono") || v.startsWith("carlos") || v.equals("andres")) return "Carlos Andrés";
        return vendedor.trim();
    }

    // ─── Listado con filtros (nombre, cédula, dirección, fecha de entrega, pago, mes, año) y paginación ───
    @PreAuthorize("hasAnyRole('TIENDA','TIENDA_ADMIN','ADMIN')")
    @GetMapping("/listado")
    public String listarPedidos(
            @RequestParam(required = false) String nombre,
            @RequestParam(required = false) String cedula,
            @RequestParam(required = false) String direccion,
            @RequestParam(required = false) String fechaEntrega,
            @RequestParam(required = false) String pagado,
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) String anio,
            @RequestParam(required = false) String estado,
            @RequestParam(required = false, defaultValue = "0") int pagina,
            Model model) {

        // ORDEN INVERSO: el pedido más nuevo (el último que se creó) siempre queda PRIMERO
        // y el más viejo de último. Se ordena por el número del pedido (id), que crece con cada
        // pedido nuevo; así no se "hunde" un pedido nuevo al que le pusieron una fecha de inicio vieja.
        List<PedidoTienda> todos = new ArrayList<>(pedidosDeAlmacen());
        todos.sort((a, b) -> Integer.compare(b.getId(), a.getId()));

        // Años disponibles para el filtro, calculados sobre TODOS los pedidos
        // (sin aplicar los demás filtros), para que el desplegable no cambie según
        // lo que ya se esté filtrando.
        TreeSet<Integer> aniosDisponibles = new TreeSet<>(Collections.reverseOrder());
        for (PedidoTienda p : todos) {
            if (p.getFechaPedido() != null) {
                aniosDisponibles.add(p.getFechaPedido().getYear());
            }
        }
        int anioActual = LocalDate.now().getYear();
        aniosDisponibles.add(anioActual); // para poder filtrar el año en curso aunque aún no haya pedidos

        Map<Integer, String> meses = new LinkedHashMap<>();
        String[] nombresMeses = {"Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
                "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"};
        for (int i = 0; i < 12; i++) {
            meses.put(i + 1, nombresMeses[i]);
        }

        LocalDate fechaFiltro = null;
        if (fechaEntrega != null && !fechaEntrega.isBlank()) {
            try {
                fechaFiltro = LocalDate.parse(fechaEntrega);
            } catch (Exception ignored) {
                // Si viene una fecha mal formada, simplemente no se filtra por fecha.
            }
        }
        final LocalDate fechaFiltroFinal = fechaFiltro;

        Integer mesFiltro = parseEnteroSeguro(mes);
        Integer anioFiltro = parseEnteroSeguro(anio);

        List<PedidoTienda> pedidosFiltrados = todos.stream()
                .filter(p -> nombre == null || nombre.isBlank()
                        || (p.getNombreCliente() != null
                            && p.getNombreCliente().toLowerCase().contains(nombre.trim().toLowerCase())))
                .filter(p -> cedula == null || cedula.isBlank()
                        || (p.getCedula() != null
                            && p.getCedula().toLowerCase().contains(cedula.trim().toLowerCase())))
                .filter(p -> direccion == null || direccion.isBlank()
                        || (p.getDireccion() != null
                            && p.getDireccion().toLowerCase().contains(direccion.trim().toLowerCase())))
                .filter(p -> fechaFiltroFinal == null
                        || (p.getFechaEntrega() != null
                            && p.getFechaEntrega().toLocalDate().equals(fechaFiltroFinal)))
                .filter(p -> {
                    if (pagado == null || pagado.isBlank()) return true;
                    boolean esPagado = "Pagado Completo".equals(p.getEstadoPago());
                    if (pagado.equalsIgnoreCase("si")) return esPagado;
                    if (pagado.equalsIgnoreCase("no")) return !esPagado;
                    return true;
                })
                // Filtro por mes de la fecha del pedido (1 = Enero ... 12 = Diciembre)
                .filter(p -> mesFiltro == null
                        || (p.getFechaPedido() != null && p.getFechaPedido().getMonthValue() == mesFiltro))
                // Filtro por año de la fecha del pedido
                .filter(p -> anioFiltro == null
                        || (p.getFechaPedido() != null && p.getFechaPedido().getYear() == anioFiltro))
                .collect(Collectors.toList());

        // ─── Recuadros por ESTADO (con cuántos hay, según los demás filtros) y filtro por estado ───
        Map<String, Integer> conteoEstados = new LinkedHashMap<>();
        for (String e : ESTADOS_PEDIDO) conteoEstados.put(e, 0);
        for (PedidoTienda p : pedidosFiltrados) {
            for (String e : ESTADOS_PEDIDO) {
                if (mismoEstado(p.getEstado(), e)) { conteoEstados.merge(e, 1, Integer::sum); break; }
            }
        }
        int totalTodosEstados = pedidosFiltrados.size();
        String estadoFiltro = "";
        if (estado != null && !estado.isBlank()) {
            for (String e : ESTADOS_PEDIDO) if (mismoEstado(estado, e)) estadoFiltro = e;
        }
        if (!estadoFiltro.isEmpty()) {
            final String ef = estadoFiltro;
            pedidosFiltrados = pedidosFiltrados.stream().filter(p -> mismoEstado(p.getEstado(), ef)).collect(Collectors.toList());
        }
        model.addAttribute("conteoEstados", conteoEstados);
        model.addAttribute("totalTodosEstados", totalTodosEstados);
        model.addAttribute("estadoFiltro", estadoFiltro);

        // ─── Paginación: máximo TAMANO_PAGINA pedidos por página ───
        int totalPedidosFiltrados = pedidosFiltrados.size();
        int totalPaginas = (int) Math.ceil((double) totalPedidosFiltrados / TAMANO_PAGINA);
        if (totalPaginas == 0) totalPaginas = 1;

        int paginaActual = Math.max(0, Math.min(pagina, totalPaginas - 1));

        int desde = paginaActual * TAMANO_PAGINA;
        int hasta = Math.min(desde + TAMANO_PAGINA, totalPedidosFiltrados);
        List<PedidoTienda> pedidosPagina = (desde < hasta)
                ? pedidosFiltrados.subList(desde, hasta)
                : new ArrayList<>();

        model.addAttribute("pedidos", pedidosPagina);
        // ── Último cambio de estado (fecha y quién) de cada pedido, y la razón de Garantía / Cancelado ──
        List<Integer> idsPagina = new ArrayList<>();
        for (PedidoTienda p : pedidosPagina) idsPagina.add(p.getId());
        Map<Integer, String> razonPorPedido = new HashMap<>();
        Map<Integer, String> cambioEstadoPorPedido = new HashMap<>();
        try {
            Map<Integer, Colcones_Persinas.proyecto_express.modelo.almacen.NovedadPedido> novedades =
                    calendarioServicio.ultimasNovedades(idsPagina);
            for (PedidoTienda p : pedidosPagina) {
                Colcones_Persinas.proyecto_express.modelo.almacen.NovedadPedido n = novedades.get(p.getId());
                if (n == null) continue;
                // La fecha solo vale si la novedad es del estado que tiene ahora el pedido
                if (mismoEstado(n.getEstado(), p.getEstado())) {
                    cambioEstadoPorPedido.put(p.getId(), n.getFechaTexto()
                            + (n.getUsuario() == null || n.getUsuario().isBlank() ? "" : " · " + n.getUsuario()));
                    boolean conRazon = CalendarioServicio.pedidoEn(p, CalendarioServicio.PEDIDO_GARANTIA)
                            || CalendarioServicio.pedidoEn(p, CalendarioServicio.PEDIDO_CANCELADO);
                    if (conRazon && n.getMotivo() != null && !n.getMotivo().isBlank()) razonPorPedido.put(p.getId(), n.getMotivo());
                }
            }
        } catch (Exception e) {
            // si algo falla con el historial, el listado abre igual
        }
        model.addAttribute("razonPorPedido", razonPorPedido);
        model.addAttribute("cambioEstadoPorPedido", cambioEstadoPorPedido);
        // Cuántas fotos / videos tiene cada pedido (ej. de la garantía)
        model.addAttribute("fotosPorPedido", adjuntoServicio.contar(
                Colcones_Persinas.proyecto_express.modelo.adjuntos.Adjunto.PEDIDO_ALMACEN, idsPagina));
        // Costo de fábrica de cada pedido (suma del "Precio fábrica" × cantidad de sus productos) y la utilidad
        Map<Integer, BigDecimal> costoFabricaPorPedido = new HashMap<>();
        Map<Integer, BigDecimal> utilidadPorPedido = new HashMap<>();
        for (PedidoTienda p : pedidosPagina) {
            BigDecimal c    pedido.setDireccion(cita.getDireccionCompleta());
        pedido.setVendedor(vendedorDeLaLista(cita.getVendedor()));
        StringBuilder d = new StringBuilder("Cotización del ").append(cita.getFechaTexto())
                .append(" (").append(cita.getHoraTexto()).append(")");
        if (cita.getAsesor() != null && !cita.getAsesor().isBlank()) d.append(" · asesor: ").append(cita.getAsesor().trim());
        if (cita.getNotas() != null && !cita.getNotas().isBlank()) d.append(". ").append(cita.getNotas().trim());
        pedido.setDescripcion(d.toString());
    }

    /**
     * El vendedor de la cotización se escribe a mano; si es uno de la lista del formulario
     * ("Fabián Andrés", "Carlos Andrés" = El Mono / Andrés) se deja tal cual sale en la lista.
     * Si no, va escrito (el formulario lo muestra en "Otro").
     */
    private static String vendedorDeLaLista(String vendedor) {
        if (vendedor == null) return "";
        String v = java.text.Normalizer.normalize(vendedor, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT).trim();
        if (v.equals("fabian") || v.startsWith("fabian andres")) return "Fabián Andrés";   // Fabián López no: va escrito
        if (v.contains("mono") || v.startsWith("carlos") || v.equals("andres")) return "Carlos Andrés";
        return vendedor.trim();
    }

    // ─── Listado con filtros (nombre, cédula, dirección, fecha de entrega, pago, mes, año) y paginación ───
    @PreAuthorize("hasAnyRole('TIENDA','TIENDA_ADMIN','ADMIN')")
    @GetMapping("/listado")
    public String listarPedidos(
            @RequestParam(required = false) String nombre,
            @RequestParam(required = false) String cedula,
            @RequestParam(required = false) String direccion,
            @RequestParam(required = false) String fechaEntrega,
            @RequestParam(required = false) String pagado,
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) String anio,
            @RequestParam(required = false) String estado,
            @RequestParam(required = false, defaultValue = "0") int pagina,
            Model model) {

        // ORDEN INVERSO: el pedido más nuevo (el último que se creó) siempre queda PRIMERO
        // y el más viejo de último. Se ordena por el número del pedido (id), que crece con cada
        // pedido nuevo; así no se "hunde" un pedido nuevo al que le pusieron una fecha de inicio vieja.
        List<PedidoTienda> todos = new ArrayList<>(pedidosDeAlmacen());
        todos.sort((a, b) -> Integer.compare(b.getId(), a.getId()));

        // Años disponibles para el filtro, calculados sobre TODOS los pedidos
        // (sin aplicar los demás filtros), para que el desplegable no cambie según
        // lo que ya se esté filtrando.
        TreeSet<Integer> aniosDisponibles = new TreeSet<>(Collections.reverseOrder());
        for (PedidoTienda p : todos) {
            if (p.getFechaPedido() != null) {
                aniosDisponibles.add(p.getFechaPedido().getYear());
            }
        }
        int anioActual = LocalDate.now().getYear();
        aniosDisponibles.add(anioActual); // para poder filtrar el año en curso aunque aún no haya pedidos

        Map<Integer, String> meses = new LinkedHashMap<>();
        String[] nombresMeses = {"Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
                "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"};
        for (int i = 0; i < 12; i++) {
            meses.put(i + 1, nombresMeses[i]);
        }

        LocalDate fechaFiltro = null;
        if (fechaEntrega != null && !fechaEntrega.isBlank()) {
            try {
                fechaFiltro = LocalDate.parse(fechaEntrega);
            } catch (Exception ignored) {
                // Si viene una fecha mal formada, simplemente no se filtra por fecha.
            }
        }
        final LocalDate fechaFiltroFinal = fechaFiltro;

        Integer mesFiltro = parseEnteroSeguro(mes);
        Integer anioFiltro = parseEnteroSeguro(anio);

        List<PedidoTienda> pedidosFiltrados = todos.stream()
                .filter(p -> nombre == null || nombre.isBlank()
                        || (p.getNombreCliente() != null
                            && p.getNombreCliente().toLowerCase().contains(nombre.trim().toLowerCase())))
                .filter(p -> cedula == null || cedula.isBlank()
                        || (p.getCedula() != null
                            && p.getCedula().toLowerCase().contains(cedula.trim().toLowerCase())))
                .filter(p -> direccion == null || direccion.isBlank()
                        || (p.getDireccion() != null
                            && p.getDireccion().toLowerCase().contains(direccion.trim().toLowerCase())))
                .filter(p -> fechaFiltroFinal == null
                        || (p.getFechaEntrega() != null
                            && p.getFechaEntrega().toLocalDate().equals(fechaFiltroFinal)))
                .filter(p -> {
                    if (pagado == null || pagado.isBlank()) return true;
                    boolean esPagado = "Pagado Completo".equals(p.getEstadoPago());
                    if (pagado.equalsIgnoreCase("si")) return esPagado;
                    if (pagado.equalsIgnoreCase("no")) return !esPagado;
                    return true;
                })
                // Filtro por mes de la fecha del pedido (1 = Enero ... 12 = Diciembre)
                .filter(p -> mesFiltro == null
                        || (p.getFechaPedido() != null && p.getFechaPedido().getMonthValue() == mesFiltro))
                // Filtro por año de la fecha del pedido
                .filter(p -> anioFiltro == null
                        || (p.getFechaPedido() != null && p.getFechaPedido().getYear() == anioFiltro))
                .collect(Collectors.toList());

        // ─── Recuadros por ESTADO (con cuántos hay, según los demás filtros) y filtro por estado ───
        Map<String, Integer> conteoEstados = new LinkedHashMap<>();
        for (String e : ESTADOS_PEDIDO) conteoEstados.put(e, 0);
        for (PedidoTienda p : pedidosFiltrados) {
            for (String e : ESTADOS_PEDIDO) {
                if (mismoEstado(p.getEstado(), e)) { conteoEstados.merge(e, 1, Integer::sum); break; }
            }
        }
        int totalTodosEstados = pedidosFiltrados.size();
        String estadoFiltro = "";
        if (estado != null && !estado.isBlank()) {
            for (String e : ESTADOS_PEDIDO) if (mismoEstado(estado, e)) estadoFiltro = e;
        }
        if (!estadoFiltro.isEmpty()) {
            final String ef = estadoFiltro;
            pedidosFiltrados = pedidosFiltrados.stream().filter(p -> mismoEstado(p.getEstado(), ef)).collect(Collectors.toList());
        }
        model.addAttribute("conteoEstados", conteoEstados);
        model.addAttribute("totalTodosEstados", totalTodosEstados);
        model.addAttribute("estadoFiltro", estadoFiltro);

        // ─── Paginación: máximo TAMANO_PAGINA pedidos por página ───
        int totalPedidosFiltrados = pedidosFiltrados.size();
        int totalPaginas = (int) Math.ceil((double) totalPedidosFiltrados / TAMANO_PAGINA);
        if (totalPaginas == 0) totalPaginas = 1;

        int paginaActual = Math.max(0, Math.min(pagina, totalPaginas - 1));

        int desde = paginaActual * TAMANO_PAGINA;
        int hasta = Math.min(desde + TAMANO_PAGINA, totalPedidosFiltrados);
        List<PedidoTienda> pedidosPagina = (desde < hasta)
                ? pedidosFiltrados.subList(desde, hasta)
                : new ArrayList<>();

        model.addAttribute("pedidos", pedidosPagina);
        // ── Último cambio de estado (fecha y quién) de cada pedido, y la razón de Garantía / Cancelado ──
        List<Integer> idsPagina = new ArrayList<>();
        for (PedidoTienda p : pedidosPagina) idsPagina.add(p.getId());
        Map<Integer, String> razonPorPedido = new HashMap<>();
        Map<Integer, String> cambioEstadoPorPedido = new HashMap<>();
        try {
            Map<Integer, Colcones_Persinas.proyecto_express.modelo.almacen.NovedadPedido> novedades =
                    calendarioServicio.ultimasNovedades(idsPagina);
            for (PedidoTienda p : pedidosPagina) {
                Colcones_Persinas.proyecto_express.modelo.almacen.NovedadPedido n = novedades.get(p.getId());
                if (n == null) continue;
                // La fecha solo vale si la novedad es del estado que tiene ahora el pedido
                if (mismoEstado(n.getEstado(), p.getEstado())) {
                    cambioEstadoPorPedido.put(p.getId(), n.getFechaTexto()
                            + (n.getUsuario() == null || n.getUsuario().isBlank() ? "" : " · " + n.getUsuario()));
                    boolean conRazon = CalendarioServicio.pedidoEn(p, CalendarioServicio.PEDIDO_GARANTIA)
                            || CalendarioServicio.pedidoEn(p, CalendarioServicio.PEDIDO_CANCELADO);
                    if (conRazon && n.getMotivo() != null && !n.getMotivo().isBlank()) razonPorPedido.put(p.getId(), n.getMotivo());
                }
            }
        } catch (Exception e) {
            // si algo falla con el historial, el listado abre igual
        }
        model.addAttribute("razonPorPedido", razonPorPedido);
        model.addAttribute("cambioEstadoPorPedido", cambioEstadoPorPedido);
        // Cuántas fotos / videos tiene cada pedido (ej. de la garantía)
        model.addAttribute("fotosPorPedido", adjuntoServicio.contar(
                Colcones_Persinas.proyecto_express.modelo.adjuntos.Adjunto.PEDIDO_ALMACEN, idsPagina));
        // Costo de fábrica de cada pedido (suma del "Precio fábrica" × cantidad de sus productos) y la utilidad
        Map<Integer, BigDecimal> costoFabricaPorPedido = new HashMap<>();
        Map<Integer, BigDecimal> utilidadPorPedido = new HashMap<>();
        for (PedidoTienda p : pedidosPagina) {
            BigDecimal c    pedido.setDireccion(cita.getDireccionCompleta());
        pedido.setVendedor(vendedorDeLaLista(cita.getVendedor()));
        StringBuilder d = new StringBuilder("Cotización del ").append(cita.getFechaTexto())
                .append(" (").append(cita.getHoraTexto()).append(")");
        if (cita.getAsesor() != null && !cita.getAsesor().isBlank()) d.append(" · asesor: ").append(cita.getAsesor().trim());
        if (cita.getNotas() != null && !cita.getNotas().isBlank()) d.append(". ").append(cita.getNotas().trim());
        pedido.setDescripcion(d.toString());
    }

    /**
     * El vendedor de la cotización se escribe a mano; si es uno de la lista del formulario
     * ("Fabián Andrés", "Carlos Andrés" = El Mono / Andrés) se deja tal cual sale en la lista.
     * Si no, va escrito (el formulario lo muestra en "Otro").
     */
    private static String vendedorDeLaLista(String vendedor) {
        if (vendedor == null) return "";
        String v = java.text.Normalizer.normalize(vendedor, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT).trim();
        if (v.equals("fabian") || v.startsWith("fabian andres")) return "Fabián Andrés";   // Fabián López no: va escrito
        if (v.contains("mono") || v.startsWith("carlos") || v.equals("andres")) return "Carlos Andrés";
        return vendedor.trim();
    }

    // ─── Listado con filtros (nombre, cédula, dirección, fecha de entrega, pago, mes, año) y paginación ───
    @PreAuthorize("hasAnyRole('TIENDA','TIENDA_ADMIN','ADMIN')")
    @GetMapping("/listado")
    public String listarPedidos(
            @RequestParam(required = false) String nombre,
            @RequestParam(required = false) String cedula,
            @RequestParam(required = false) String direccion,
            @RequestParam(required = false) String fechaEntrega,
            @RequestParam(required = false) String pagado,
            @RequestParam(required = false) String mes,
            @RequestParam(required = false) String anio,
            @RequestParam(required = false) String estado,
            @RequestParam(required = false, defaultValue = "0") int pagina,
            Model model) {

        // Orden por fecha de pedido descendente: el más nuevo siempre queda primero.
        // (En caso de empate de fecha, se desempata por id descendente).
        List<PedidoTienda> todos = pedidosDeAlmacen();

        // Años disponibles para el filtro, calculados sobre TODOS los pedidos
        // (sin aplicar los demás filtros), para que el desplegable no cambie según
        // lo que ya se esté filtrando.
        TreeSet<Integer> aniosDisponibles = new TreeSet<>(Collections.reverseOrder());
        for (PedidoTienda p : todos) {
            if (p.getFechaPedido() != null) {
                aniosDisponibles.add(p.getFechaPedido().getYear());
            }
        }
        int anioActual = LocalDate.now().getYear();
        aniosDisponibles.add(anioActual); // para poder filtrar el año en curso aunque aún no haya pedidos

        Map<Integer, String> meses = new LinkedHashMap<>();
        String[] nombresMeses = {"Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
                "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"};
        for (int i = 0; i < 12; i++) {
            meses.put(i + 1, nombresMeses[i]);
        }

        LocalDate fechaFiltro = null;
        if (fechaEntrega != null && !fechaEntrega.isBlank()) {
            try {
                fechaFiltro = LocalDate.parse(fechaEntrega);
            } catch (Exception ignored) {
                // Si viene una fecha mal formada, simplemente no se filtra por fecha.
            }
        }
        final LocalDate fechaFiltroFinal = fechaFiltro;

        Integer mesFiltro = parseEnteroSeguro(mes);
        Integer anioFiltro = parseEnteroSeguro(anio);

        List<PedidoTienda> pedidosFiltrados = todos.stream()
                .filter(p -> nombre == null || nombre.isBlank()
                        || (p.getNombreCliente() != null
                            && p.getNombreCliente().toLowerCase().contains(nombre.trim().toLowerCase())))
                .filter(p -> cedula == null || cedula.isBlank()
                        || (p.getCedula() != null
                            && p.getCedula().toLowerCase().contains(cedula.trim().toLowerCase())))
                .filter(p -> direccion == null || direccion.isBlank()
                        || (p.getDireccion() != null
                            && p.getDireccion().toLowerCase().contains(direccion.trim().toLowerCase())))
                .filter(p -> fechaFiltroFinal == null
                        || (p.getFechaEntrega() != null
                            && p.getFechaEntrega().toLocalDate().equals(fechaFiltroFinal)))
                .filter(p -> {
                    if (pagado == null || pagado.isBlank()) return true;
                    boolean esPagado = "Pagado Completo".equals(p.getEstadoPago());
                    if (pagado.equalsIgnoreCase("si")) return esPagado;
                    if (pagado.equalsIgnoreCase("no")) return !esPagado;
                    return true;
                })
                // Filtro por mes de la fecha del pedido (1 = Enero ... 12 = Diciembre)
                .filter(p -> mesFiltro == null
                        || (p.getFechaPedido() != null && p.getFechaPedido().getMonthValue() == mesFiltro))
                // Filtro por año de la fecha del pedido
                .filter(p -> anioFiltro == null
                        || (p.getFechaPedido() != null && p.getFechaPedido().getYear() == anioFiltro))
                .collect(Collectors.toList());

        // ─── Recuadros por ESTADO (con cuántos hay, según los demás filtros) y filtro por estado ───
        Map<String, Integer> conteoEstados = new LinkedHashMap<>();
        for (String e : ESTADOS_PEDIDO) conteoEstados.put(e, 0);
        for (PedidoTienda p : pedidosFiltrados) {
            for (String e : ESTADOS_PEDIDO) {
                if (mismoEstado(p.getEstado(), e)) { conteoEstados.merge(e, 1, Integer::sum); break; }
            }
        }
        int totalTodosEstados = pedidosFiltrados.size();
        String estadoFiltro = "";
        if (estado != null && !estado.isBlank()) {
            for (String e : ESTADOS_PEDIDO) if (mismoEstado(estado, e)) estadoFiltro = e;
        }
        if (!estadoFiltro.isEmpty()) {
            final String ef = estadoFiltro;
            pedidosFiltrados = pedidosFiltrados.stream().filter(p -> mismoEstado(p.getEstado(), ef)).collect(Collectors.toList());
        }
        model.addAttribute("conteoEstados", conteoEstados);
        model.addAttribute("totalTodosEstados", totalTodosEstados);
        model.addAttribute("estadoFiltro", estadoFiltro);

        // ─── Paginación: máximo TAMANO_PAGINA pedidos por página ───
        int totalPedidosFiltrados = pedidosFiltrados.size();
        int totalPaginas = (int) Math.ceil((double) totalPedidosFiltrados / TAMANO_PAGINA);
        if (totalPaginas == 0) totalPaginas = 1;

        int paginaActual = Math.max(0, Math.min(pagina, totalPaginas - 1));

        int desde = paginaActual * TAMANO_PAGINA;
        int hasta = Math.min(desde + TAMANO_PAGINA, totalPedidosFiltrados);
        List<PedidoTienda> pedidosPagina = (desde < hasta)
                ? pedidosFiltrados.subList(desde, hasta)
                : new ArrayList<>();

        model.addAttribute("pedidos", pedidosPagina);
        // ── Último cambio de estado (fecha y quién) de cada pedido, y la razón de Garantía / Cancelado ──
        List<Integer> idsPagina = new ArrayList<>();
        for (PedidoTienda p : pedidosPagina) idsPagina.add(p.getId());
        Map<Integer, String> razonPorPedido = new HashMap<>();
        Map<Integer, String> cambioEstadoPorPedido = new HashMap<>();
        try {
            Map<Integer, Colcones_Persinas.proyecto_express.modelo.almacen.NovedadPedido> novedades =
                    calendarioServicio.ultimasNovedades(idsPagina);
            for (PedidoTienda p : pedidosPagina) {
                Colcones_Persinas.proyecto_express.modelo.almacen.NovedadPedido n = novedades.get(p.getId());
                if (n == null) continue;
                // La fecha solo vale si la novedad es del estado que tiene ahora el pedido
                if (mismoEstado(n.getEstado(), p.getEstado())) {
                    cambioEstadoPorPedido.put(p.getId(), n.getFechaTexto()
                            + (n.getUsuario() == null || n.getUsuario().isBlank() ? "" : " · " + n.getUsuario()));
                    boolean conRazon = CalendarioServicio.pedidoEn(p, CalendarioServicio.PEDIDO_GARANTIA)
                            || CalendarioServicio.pedidoEn(p, CalendarioServicio.PEDIDO_CANCELADO);
                    if (conRazon && n.getMotivo() != null && !n.getMotivo().isBlank()) razonPorPedido.put(p.getId(), n.getMotivo());
                }
            }
        } catch (Exception e) {
            // si algo falla con el historial, el listado abre igual
        }
        model.addAttribute("razonPorPedido", razonPorPedido);
        model.addAttribute("cambioEstadoPorPedido", cambioEstadoPorPedido);
        // Cuántas fotos / videos tiene cada pedido (ej. de la garantía)
        model.addAttribute("fotosPorPedido", adjuntoServicio.contar(
                Colcones_Persinas.proyecto_express.modelo.adjuntos.Adjunto.PEDIDO_ALMACEN, idsPagina));
        // Costo de fábrica de cada pedido (suma del "Precio fábrica" × cantidad de sus productos) y la utilidad
        Map<Integer, BigDecimal> costoFabricaPorPedido = new HashMap<>();
        Map<Integer, BigDecimal> utilidadPorPedido = new HashMap<>();
        for (PedidoTienda p : pedidosPagina) {
            BigDecimal costo = VentasAlmacenServicio.costoDeFabrica(p);
            BigDecimal precio = p.getPrecioCliente() != null ? p.getPrecioCliente() : BigDecimal.ZERO;
            costoFabricaPorPedido.put(p.getId(), costo);
            utilidadPorPedido.put(p.getId(), precio.subtract(costo));
        }
        model.addAttribute("costoFabricaPorPedido", costoFabricaPorPedido);
        model.addAttribute("utilidadPorPedido", utilidadPorPedido);
        model.addAttribute("nombre", nombre != null ? nombre : "");
        model.addAttribute("cedula", cedula != null ? cedula : "");
        model.addAttribute("direccion", direccion != null ? direccion : "");
        model.addAttribute("fechaEntrega", fechaEntrega != null ? fechaEntrega : "");
        model.addAttribute("pagado", pagado != null ? pagado : "");
        model.addAttribute("mes", mesFiltro);
        model.addAttribute("anio", anioFiltro);
        model.addAttribute("meses", meses);
        model.addAttribute("anios", aniosDisponibles);
        model.addAttribute("paginaActual", paginaActual);
        model.addAttribute("totalPaginas", totalPaginas);
        model.addAttribute("totalPedidosFiltrados", totalPedidosFiltrados);
        model.addAttribute("puedeCrearPedidos", puedeGestionarPedidos());
        // ── NUEVO: cotizaciones vendidas que todavía no se pasan a pedido ──
        model.addAttribute("cotizacionesPorPasar", puedeGestionarPedidos()
                ? citaCotizacionRepository.findByEstadoAndPedidoIdIsNullOrderByFechaAscHoraAsc(CitaCotizacion.VENDIDA)
                : List.of());
        // ── NUEVO: cuentas para elegir a dónde entró cada abono ──
        model.addAttribute("cuentasContables", cuentaContableRepository.findByActivaTrueOrderByOrdenAscNombreAsc());
        return "almacen/listado";
    }

    // ─── Editar pedido ──────────────────────────────────────────────────
    @PreAuthorize("hasAnyRole('TIENDA','ADMIN')")
    @GetMapping("/editar/{id}")
    public String mostrarFormularioEditar(@PathVariable("id") int id, Model model) {
        PedidoTienda pedido = pedidoTiendaRepository.findById(id).orElseThrow();
        if (pedido.getDetalles().isEmpty()) {
            pedido.agregarDetalle(new DetallePedidoTienda());
        }
        model.addAttribute("pedidoTienda", pedido);
        return "almacen/editar_pedido";
    }

    @PreAuthorize("hasAnyRole('TIENDA','ADMIN')")
    @PostMapping("/editar/{id}")
    public String guardarEdicion(
            @PathVariable("id") int id,
            @ModelAttribute PedidoTienda formPedido,
            @RequestParam(value = "motivoEstado", required = false) String motivoEstado,
            RedirectAttributes redirectAttributes) {

        List<String> errores = validarProductos(formPedido.getDetalles());
        errores.addAll(validarPrecios(formPedido));
        if (!errores.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", String.join(" ", errores));
            return "redirect:/almacen/editar/" + id;
        }

        // Se edita el mismo registro (mismo ID) que ya existía: nunca se crea uno nuevo
        // ni se reasigna el ID. La posición en el listado la determina la fecha del
        // pedido (más nuevo primero), no el ID, así que editar no cambia el orden.
        PedidoTienda pedido = pedidoTiendaRepository.findById(id).orElseThrow();
        final String estadoAntes = pedido.getEstado();
        if (CalendarioServicio.pideRazon(estadoAntes, formPedido.getEstado())
                && (motivoEstado == null || motivoEstado.isBlank())) {
            redirectAttributes.addFlashAttribute("error", "Escribe la razón por la que el pedido queda en \""
                    + formPedido.getEstado() + "\".");
            return "redirect:/almacen/editar/" + id;
        }

        pedido.setNombreCliente(formPedido.getNombreCliente());
        pedido.setCedula(formPedido.getCedula());
        pedido.setDireccion(formPedido.getDireccion());
        pedido.setTelefono(formPedido.getTelefono());
        pedido.setDescripcion(formPedido.getDescripcion());
        pedido.setVendedor(formPedido.getVendedor());
        pedido.setFabrica(formPedido.getFabrica());
        // Si el jefe deja vacía la fecha de inicio al editar (raro, pero
        // posible si borra el campo), se conserva la que ya tenía el
        // pedido en vez de perderla o ponerla en null. Si trae un valor
        // nuevo (la cambió a propósito), se aplica ese cambio.
        if (formPedido.getFechaPedido() != null) {
            pedido.setFechaPedido(formPedido.getFechaPedido());
        }
        pedido.setFechaEntrega(formPedido.getFechaEntrega());
        pedido.setAbono(formPedido.getAbono());
        pedido.setDescuento(formPedido.getDescuento());
        pedido.setMetodoPago(formPedido.getMetodoPago());
        pedido.setEstado(formPedido.getEstado());

        pedido.getDetalles().clear();
        for (DetallePedidoTienda d : formPedido.getDetalles()) {
            if (d.getProducto() == null || d.getProducto().isBlank()) continue;
            d.setId(0);
            pedido.agregarDetalle(d);
        }

        recalcularTotales(pedido);
        pedidoTiendaRepository.save(pedido);

        // ── NUEVO: sincroniza la instalación en el calendario (terminada, garantía o cancelada) ──
        calendarioServicio.sincronizarConPedido(id, estadoAntes, pedido.getEstado(), motivoEstado, usuarioActual());

        redirectAttributes.addFlashAttribute("mensaje", "Pedido #" + id + " actualizado correctamente.");
        return "redirect:/almacen/listado";
    }

    // ─── Eliminar pedido ────────────────────────────────────────────────
    @PreAuthorize("hasAnyRole('TIENDA','ADMIN')")
    @PostMapping("/eliminar/{id}")
    public String eliminarPedido(@PathVariable("id") int id, RedirectAttributes redirectAttributes) {
        try {
            // ── NUEVO: las tareas de instalación ligadas a este pedido NO se borran
            // (son historial de los instaladores); solo se desligan. El cliente, la
            // dirección y el teléfono ya quedaron copiados en cada tarea. ──
            tareaCalendarioRepository.desvincularPedido(id);

            pedidoTiendaRepository.deleteById(id);
            redirectAttributes.addFlashAttribute("mensaje", "Pedido #" + id + " eliminado correctamente.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "No se pudo eliminar el pedido: " + e.getMessage());
        }
        return "redirect:/almacen/listado";
    }

    // ─── Cambiar SOLO la fecha de entrega (Tienda_Admin sí puede, aunque no edite el pedido) ───
    @PreAuthorize("hasAnyRole('TIENDA','TIENDA_ADMIN','ADMIN')")
    @PostMapping("/cambiar-entrega/{id}")
    public String cambiarFechaEntrega(
            @PathVariable("id") int id,
            @RequestParam(value = "fechaEntrega", required = false) String fechaEntrega,
            @RequestHeader(value = "Referer", required = false) String volver,
            RedirectAttributes redirectAttributes) {
        String destino = "redirect:" + volverAlListado(volver);
        PedidoTienda pedido = pedidoTiendaRepository.findById(id).orElse(null);
        if (pedido == null) {
            redirectAttributes.addFlashAttribute("error", "El pedido #" + id + " ya no existe.");
            return destino;
        }
        if (fechaEntrega == null || fechaEntrega.isBlank()) {
            redirectAttributes.addFlashAttribute("error", "Pedido #" + id + ": elige la nueva fecha de entrega.");
            return destino;
        }
        LocalDateTime nueva;
        try {
            String t = fechaEntrega.trim();
            nueva = t.length() == 10 ? LocalDate.parse(t).atTime(8, 0) : LocalDateTime.parse(t);
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "Pedido #" + id + ": la fecha no es válida.");
            return destino;
        }
        pedido.setFechaEntrega(nueva);
        pedidoTiendaRepository.save(pedido);
        redirectAttributes.addFlashAttribute("mensaje", "Pedido #" + id + " (" + pedido.getNombreCliente()
                + "): nueva fecha de entrega " + nueva.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) + ".");
        return destino;
    }

    /** Vuelve a la misma página del listado (con sus filtros); nunca a otra dirección. */
    private static String volverAlListado(String referer) {
        if (referer != null) {
            int i = referer.indexOf("/almacen/listado");
            if (i >= 0) {
                String r = referer.substring(i).replaceAll("([?&])token=[^&]*&?", "$1").replaceAll("[?&]$", "");
                if (r.matches("/almacen/listado(\\?[A-Za-z0-9=&%+._\\-]*)?")) return r;
            }
        }
        return "/almacen/listado";
    }

    // ─── Cambiar estado del pedido (Tienda_Admin sí puede) ─────────────
    @PreAuthorize("hasAnyRole('TIENDA','TIENDA_ADMIN','ADMIN')")
    @PostMapping("/actualizar-estado/{id}")
    public String actualizarEstado(
            @PathVariable("id") int id,
            @RequestParam String estado,
            @RequestParam(value = "motivo", required = false) String motivo,
            RedirectAttributes redirectAttributes) {
        PedidoTienda pedido = pedidoTiendaRepository.findById(id).orElseThrow();
        final String estadoAntes = pedido.getEstado();
        if (CalendarioServicio.pideRazon(estadoAntes, estado) && (motivo == null || motivo.isBlank())) {
            redirectAttributes.addFlashAttribute("error", "Pedido #" + id + ": escribe la razón por la que queda en \""
                    + estado + "\".");
            return "redirect:/almacen/listado";
        }
        pedido.setEstado(estado);
        pedidoTiendaRepository.save(pedido);

        // ── "Instalado"/"Terminado" → instalación en verde; "Garantía"/"Cancelado" → igual en el calendario ──
        calendarioServicio.sincronizarConPedido(id, estadoAntes, estado, motivo, usuarioActual());

        redirectAttributes.addFlashAttribute("mensaje", "Estado actualizado a \"" + estado + "\".");
        return "redirect:/almacen/listado";
    }

    // ─── Agregar abono (Tienda_Admin sí puede) ──────────────────────────
    @PreAuthorize("hasAnyRole('TIENDA','TIENDA_ADMIN','ADMIN')")
    @PostMapping("/abonar/{id}")
    public String agregarAbono(
            @PathVariable("id") int id,
            @RequestParam BigDecimal monto,
            @RequestParam(name = "cuentaId", required = false) Integer cuentaId,
            RedirectAttributes redirectAttributes) {

        PedidoTienda pedido = pedidoTiendaRepository.findById(id).orElseThrow();

        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) {
            redirectAttributes.addFlashAttribute("error", "El monto del abono debe ser mayor a 0.");
            return "redirect:/almacen/listado";
        }
        if (monto.compareTo(pedido.getSaldo()) > 0) {
            redirectAttributes.addFlashAttribute("error",
                "El abono (" + monto + ") no puede ser mayor al saldo pendiente (" + pedido.getSaldo() + ").");
            return "redirect:/almacen/listado";
        }
        // ── NUEVO: hay que decir a qué cuenta entró la plata ──
        if (!contabilidadServicio.existeCuenta(cuentaId)) {
            redirectAttributes.addFlashAttribute("error", "Elige a qué cuenta entró el abono.");
            return "redirect:/almacen/listado";
        }

        pedido.setAbono(pedido.getAbono().add(monto));
        pedido.setSaldo(pedido.getPrecioCliente().subtract(pedido.getAbono()));
        pedidoTiendaRepository.save(pedido);

        // ── NUEVO: el abono queda como ingreso en Contabilidad ──
        contabilidadServicio.registrarAbonoAlmacen(pedido, monto, cuentaId, usuarioActual());

        redirectAttributes.addFlashAttribute("mensaje",
            "Abono de " + monto + " registrado. Saldo restante: " + pedido.getSaldo());
        return "redirect:/almacen/listado";
    }

    // ─── Vista de impresión de un pedido ────────────────────────────────
    @PreAuthorize("hasAnyRole('TIENDA','TIENDA_ADMIN','ADMIN')")
    @GetMapping("/imprimir/{id}")
    public String imprimirPedido(@PathVariable("id") int id, Model model) {
        PedidoTienda pedido = pedidoTiendaRepository.findById(id).orElseThrow();
        model.addAttribute("pedidoTienda", pedido);
        return "almacen/imprimir_pedido";
    }

    // ─── Compartir pedido por WhatsApp (sin descargar ni imprimir nada) ─
    @PreAuthorize("hasAnyRole('TIENDA','TIENDA_ADMIN','ADMIN')")
    @GetMapping("/compartir/{id}")
    public String compartirWhatsapp(@PathVariable("id") int id) {
        PedidoTienda pedido = pedidoTiendaRepository.findById(id).orElseThrow();

        String mensaje = construirMensajeWhatsapp(pedido);
        String textoCodificado = java.net.URLEncoder.encode(mensaje, java.nio.charset.StandardCharsets.UTF_8);

        // Se deja siempre abierto (sin número fijo) para poder elegir a cualquier
        // contacto de WhatsApp, no solo al teléfono guardado del cliente.
        String url = "https://wa.me/?text=" + textoCodificado;

        return "redirect:" + url;
    }

    // ─── Reporte de ventas por rango de fechas ──────────────────────────
    @PreAuthorize("hasAnyRole('TIENDA','TIENDA_ADMIN','ADMIN')")
    @GetMapping("/reporte")
    public String verReporte(
            @RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta,
            Model model) {

        List<PedidoTienda> pedidosFiltrados;

        if (desde != null && !desde.isBlank() && hasta != null && !hasta.isBlank()) {
            LocalDateTime fechaDesde = LocalDate.parse(desde).atStartOfDay();
            LocalDateTime fechaHasta = LocalDate.parse(hasta).atTime(23, 59, 59);

            pedidosFiltrados = pedidosDeAlmacen().stream()
                    .filter(p -> p.getFechaPedido() != null
                            && !p.getFechaPedido().isBefore(fechaDesde)
                            && !p.getFechaPedido().isAfter(fechaHasta))
                    .collect(Collectors.toList());
        } else {
            pedidosFiltrados = pedidosDeAlmacen();
        }

        int totalPedidos = pedidosFiltrados.size();
        BigDecimal sumaTotal = pedidosFiltrados.stream()
                .map(p -> p.getPrecioCliente() != null ? p.getPrecioCliente() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal sumaAbonado = pedidosFiltrados.stream()
                .map(p -> p.getAbono() != null ? p.getAbono() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal sumaPendiente = pedidosFiltrados.stream()
                .map(p -> p.getSaldo() != null ? p.getSaldo() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal sumaCostoFabrica = pedidosFiltrados.stream()
                .map(VentasAlmacenServicio::costoDeFabrica)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal sumaUtilidad = pedidosFiltrados.stream()
                .map(PedidoTiendaControlador::utilidadDe)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, List<PedidoTienda>> porVendedor = pedidosFiltrados.stream()
                .collect(Collectors.groupingBy(p ->
                        (p.getVendedor() == null || p.getVendedor().isBlank()) ? "Sin asignar" : p.getVendedor()));

        List<Map<String, Object>> resumenVendedores = new ArrayList<>();
        for (Map.Entry<String, List<PedidoTienda>> entry : porVendedor.entrySet()) {
            List<PedidoTienda> lista = entry.getValue();
            BigDecimal sumaVendedor = lista.stream()
                    .map(p -> p.getPrecioCliente() != null ? p.getPrecioCliente() : BigDecimal.ZERO)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal utilidadVendedor = lista.stream()
                    .map(PedidoTiendaControlador::utilidadDe)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            Map<String, Object> fila = new HashMap<>();
            fila.put("vendedor", entry.getKey());
            fila.put("cantidadPedidos", lista.size());
            fila.put("totalVendido", sumaVendedor);
            fila.put("utilidad", utilidadVendedor);
            resumenVendedores.add(fila);
        }
        resumenVendedores.sort((a, b) ->
                ((BigDecimal) b.get("totalVendido")).compareTo((BigDecimal) a.get("totalVendido")));

        model.addAttribute("pedidos", pedidosFiltrados);
        model.addAttribute("desde", desde != null ? desde : "");
        model.addAttribute("hasta", hasta != null ? hasta : "");
        model.addAttribute("totalPedidos", totalPedidos);
        model.addAttribute("sumaTotal", sumaTotal);
        model.addAttribute("sumaAbonado", sumaAbonado);
        model.addAttribute("sumaPendiente", sumaPendiente);
        model.addAttribute("sumaCostoFabrica", sumaCostoFabrica);
        model.addAttribute("sumaUtilidad", sumaUtilidad);
        model.addAttribute("resumenVendedores", resumenVendedores);

        return "almacen/reporte";
    }

    // ─── Helpers ────────────────────────────────────────────────────────

    /**
     * Todos los pedidos de Almacén, del más nuevo al más viejo, SIN los que creó la tienda virtual
     * (vendedor "Tienda virtual"): esos ahora se manejan en Tienda virtual → Pedidos.
     */
    private List<PedidoTienda> pedidosDeAlmacen() {
        return pedidoTiendaRepository.findAllByOrderByFechaPedidoDescIdDesc().stream()
                .filter(p -> !esDeLaTiendaVirtual(p))
                .collect(Collectors.toList());
    }

    static boolean esDeLaTiendaVirtual(PedidoTienda p) {
        return p.getVendedor() != null && TiendaServicio.VENDEDOR_TIENDA.equalsIgnoreCase(p.getVendedor().trim());
    }
    private Integer parseEnteroSeguro(String valor) {
        if (valor == null || valor.isBlank()) return null;
        try {
            return Integer.parseInt(valor.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private List<String> validarProductos(List<DetallePedidoTienda> detalles) {
        List<String> errores = new ArrayList<>();
        if (detalles == null) return errores;

        for (DetallePedidoTienda d : detalles) {
            if (d.getProducto() == null || d.getProducto().isBlank()) continue;

            if (d.getCantidad() <= 0) {
                errores.add("\"" + d.getProducto() + "\": la cantidad debe ser mayor a 0.");
            }

            BigDecimal precio = d.getPrecioUnitario();
            if (precio == null || precio.compareTo(BigDecimal.ZERO) <= 0) {
                errores.add("\"" + d.getProducto() + "\": el precio unitario debe ser mayor a 0.");
            }
        }

        return errores;
    }

    private List<String> validarPrecios(PedidoTienda pedido) {
        List<String> errores = new ArrayList<>();

        if (pedido.getDescuento() != null && pedido.getDescuento().compareTo(BigDecimal.ZERO) < 0) {
            errores.add("El descuento no puede ser negativo.");
        }

        return errores;
    }

    private void recalcularTotales(PedidoTienda pedido) {
        BigDecimal total = BigDecimal.ZERO;
        for (DetallePedidoTienda d : pedido.getDetalles()) {
            // Normaliza a mayúsculas lo que se guarda de aquí en adelante
            if (d.getProducto() != null) d.setProducto(d.getProducto().trim().toUpperCase());
            if (d.getMaterial() != null) d.setMaterial(d.getMaterial().trim().toUpperCase());

            BigDecimal precio = d.getPrecioUnitario() != null ? d.getPrecioUnitario() : BigDecimal.ZERO;
            BigDecimal subtotal = precio.multiply(BigDecimal.valueOf(d.getCantidad()));
            d.setSubtotal(subtotal);

            BigDecimal precioFab = d.getPrecioFabricaUnitario() != null ? d.getPrecioFabricaUnitario() : BigDecimal.ZERO;
            d.setSubtotalFabrica(precioFab.multiply(BigDecimal.valueOf(d.getCantidad())));

            d.setPedidoTienda(pedido);
            total = total.add(subtotal);
        }
        pedido.setTotal(total);

        BigDecimal descuento = pedido.getDescuento() != null ? pedido.getDescuento() : BigDecimal.ZERO;
        if (descuento.compareTo(BigDecimal.ZERO) < 0) descuento = BigDecimal.ZERO;
        pedido.setDescuento(descuento);

        BigDecimal abono = pedido.getAbono() != null ? pedido.getAbono() : BigDecimal.ZERO;
        if (abono.compareTo(BigDecimal.ZERO) < 0) abono = BigDecimal.ZERO;
        pedido.setAbono(abono);

        pedido.setSaldo(pedido.getPrecioCliente().subtract(abono));
    }

    /** Utilidad de un pedido: precio al cliente − costo de fábrica (suma de sus productos). */
    private static BigDecimal utilidadDe(PedidoTienda p) {
        BigDecimal precio = p.getPrecioCliente() != null ? p.getPrecioCliente() : BigDecimal.ZERO;
        return precio.subtract(VentasAlmacenServicio.costoDeFabrica(p));
    }

    private String formatearMonto(BigDecimal monto) {
        if (monto == null) monto = BigDecimal.ZERO;
        return java.text.NumberFormat.getInstance(new java.util.Locale("es", "CO")).format(monto);
    }

    private String construirMensajeWhatsapp(PedidoTienda pedido) {
        StringBuilder sb = new StringBuilder();

        sb.append("*PERSIANAS EXPRESS*\n");
        sb.append("Pedido #").append(pedido.getId()).append("\n\n");

        sb.append("*Cliente:* ").append(pedido.getNombreCliente()).append("\n");
        if (pedido.getCedula() != null && !pedido.getCedula().isBlank())
            sb.append("*Cédula:* ").append(pedido.getCedula()).append("\n");
        if (pedido.getDireccion() != null && !pedido.getDireccion().isBlank())
            sb.append("*Dirección:* ").append(pedido.getDireccion()).append("\n");
        if (pedido.getTelefono() != null && !pedido.getTelefono().isBlank())
            sb.append("*Teléfono:* ").append(pedido.getTelefono()).append("\n");
        if (pedido.getDescripcion() != null && !pedido.getDescripcion().isBlank())
            sb.append("*Descripción:* ").append(pedido.getDescripcion()).append("\n");

        sb.append("\n");
        if (pedido.getFechaEntrega() != null) {
            sb.append("*Fecha de entrega:* ")
              .append(pedido.getFechaEntrega().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")))
              .append("\n");
        }
        sb.append("*Estado del pedido:* ").append(pedido.getEstado()).append("\n\n");

        sb.append("*Productos:*\n");
        if (pedido.getDetalles() == null || pedido.getDetalles().isEmpty()) {
            sb.append("Sin productos registrados.\n");
        } else {
            for (DetallePedidoTienda d : pedido.getDetalles()) {
                sb.append("- ").append(d.getProducto());
                if (d.getMaterial() != null && !d.getMaterial().isBlank()) {
                    sb.append(" (").append(d.getMaterial()).append(")");
                }
                sb.append(" x").append(d.getCantidad());
                sb.append(" — $").append(formatearMonto(d.getSubtotal())).append("\n");
            }
        }

        sb.append("\n*Total:* $").append(formatearMonto(pedido.getTotal())).append("\n");
        if (pedido.getDescuento() != null && pedido.getDescuento().compareTo(BigDecimal.ZERO) > 0) {
            sb.append("*Descuento:* $").append(formatearMonto(pedido.getDescuento())).append("\n");
        }
        sb.append("*Precio cliente:* $").append(formatearMonto(pedido.getPrecioCliente())).append("\n");
        sb.append("*Abonado:* $").append(formatearMonto(pedido.getAbono())).append("\n");
        sb.append("*Saldo pendiente:* $").append(formatearMonto(pedido.getSaldo())).append("\n");
        sb.append("*Estado de pago:* ").append(pedido.getEstadoPago()).append("\n");

        if (pedido.getMetodoPago() != null && !pedido.getMetodoPago().isBlank()) {
            sb.append("*Método de pago:* ").append(pedido.getMetodoPago()).append("\n");
        }

        return sb.toString();
    }

    private String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "";
    }

    private boolean puedeGestionarPedidos() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        return auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_TIENDA") || a.getAuthority().equals("ROLE_ADMIN"));
    }
}
