package Colcones_Persinas.proyecto_express.controlador.cotizaciones;

import Colcones_Persinas.proyecto_express.modelo.cotizaciones.CitaCotizacion;
import Colcones_Persinas.proyecto_express.repository.cotizaciones.CitaCotizacionRepository;
import Colcones_Persinas.proyecto_express.servicio.chat.ChatCotizacionesServicio;
import Colcones_Persinas.proyecto_express.servicio.cotizaciones.GeocodificadorServicio;
import Colcones_Persinas.proyecto_express.servicio.cotizaciones.GarantiaCotizacionServicio;
import Colcones_Persinas.proyecto_express.servicio.adjuntos.AdjuntoServicio;
import Colcones_Persinas.proyecto_express.modelo.adjuntos.Adjunto;
import Colcones_Persinas.proyecto_express.repository.adjuntos.AdjuntoRepository;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.time.temporal.TemporalAdjusters;
import java.text.Normalizer;

/**
 * Calendario de COTIZACIONES (solo cotizar: no es instalación ni limpieza). Rutas "/cotizaciones/**".
 *
 *  - Horario: lunes a sábado, de 8:30 am a 6:00 pm, en espacios de 30 minutos
 *    (el primero 8:30 y el último 5:30). Un cliente por espacio.
 *  - Lo usan Fabián y el super usuario (admin).
 *    Los demás vuelven al portal. El acceso es por USUARIO, no por rol.
 *  - Al guardar una cita sale el botón para mandarla al grupo de WhatsApp con el
 *    mensaje ya escrito (WhatsApp no deja que un programa escriba solo en un grupo).
 *  - LISTA (/cotizaciones/lista): todas las cotizaciones como si fueran pedidos, con su ESTADO
 *    (Agendada, Vendida, En espera, Aplazada, Cancelada). En espera / Aplazada / Cancelada piden la razón.
 *    Al marcar "Vendida" se abre el formulario de pedido del almacén con los datos ya puestos
 *    (si quien la marca puede crear pedidos; si no, queda en Almacén → Pedidos para que la pase un vendedor).
 */
@Controller
@RequestMapping("/cotizaciones")
@PreAuthorize("isAuthenticated()")   // quién entra lo decide USUARIOS_PERMITIDOS (abajo)
public class CotizacionControlador {

    /**
     * Usuarios que pueden usar el calendario (en minúscula). También quedan fijos en el chat de cotizaciones.
     *  - fabian: el administrador.
     */
    public static final Set<String> USUARIOS_PERMITIDOS = Set.of("fabian");

    /** Los que agregan o quitan gente del chat de cotizaciones (además del super usuario). */
    public static final Set<String> ADMINISTRADORES_CHAT = Set.of("fabian");

    public static final LocalTime PRIMERA_HORA = LocalTime.of(8, 30);
    public static final LocalTime ULTIMA_HORA = LocalTime.of(17, 30);
    public static final int MINUTOS_POR_CITA = 30;

    private static final String SIN_ACCESO = "redirect:/portal";
    private static final int TAMANO_PAGINA_LISTA = 20;

    private final CitaCotizacionRepository citaRepository;
    private final GeocodificadorServicio geocodificador;
    private final ChatCotizacionesServicio chat;
    private final AdjuntoServicio adjuntoServicio;   // fotos y videos de la cotización
    private final GarantiaCotizacionServicio garantias;   // estado "Garantía" → pedido del almacén en Garantía

    public CotizacionControlador(CitaCotizacionRepository citaRepository, GeocodificadorServicio geocodificador,
                                 ChatCotizacionesServicio chat, AdjuntoServicio adjuntoServicio,
                                 GarantiaCotizacionServicio garantias) {
        this.garantias = garantias;
        this.citaRepository = citaRepository;
        this.geocodificador = geocodificador;
        this.chat = chat;
        this.adjuntoServicio = adjuntoServicio;
    }

    /**
     * Busca el punto del mapa con la dirección, solo si hace falta (la dirección es nueva o
     * cambió). Si escribieron coordenadas en "Ubicación exacta" no se busca nada.
     * Devuelve true si cambió algo y hay que guardar.
     */
    private boolean ubicarEnMapa(CitaCotizacion c) {
        if (c.getCoordenadas() != null) return false;
        String dir = c.getTextoDireccionMapa();
        if (dir.equals(c.getDireccionBuscada() != null ? c.getDireccionBuscada() : "")) return false;
        c.setDireccionBuscada(dir);
        c.setLatitud(null);
        c.setLongitud(null);
        c.setPrecisionUbicacion(null);
        if (!dir.isEmpty()) {
            geocodificador.buscar(c.getDireccion(), c.getBarrio()).ifPresent(p -> {
                c.setLatitud(p.latitud);
                c.setLongitud(p.longitud);
                c.setPrecisionUbicacion(p.precision);
            });
        }
        return true;
    }

    // ═══════════════════════════════════════════════════════════════
    // CALENDARIO (una semana de lunes a sábado)
    // ═══════════════════════════════════════════════════════════════

    @GetMapping
    public String calendario(@RequestParam(required = false) String semana, Model model) {
        if (!puedeEntrar()) return SIN_ACCESO;

        LocalDate hoy = LocalDate.now(CitaCotizacion.ZONA);
        LocalDate base = parsearFecha(semana);
        if (base == null) base = hoy;
        LocalDate lunes = base.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate sabado = lunes.plusDays(5);

        Map<String, CitaCotizacion> porEspacio = new HashMap<>();
        for (CitaCotizacion c : citaRepository.findByFechaBetweenOrderByFechaAscHoraAsc(lunes, sabado)) {
            porEspacio.put(clave(c.getFecha(), c.getHora()), c);
        }

        List<Dia> dias = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            LocalDate f = lunes.plusDays(i);
            dias.add(new Dia(f, f.equals(hoy)));
        }

        LocalDateTime ahora = LocalDateTime.now(CitaCotizacion.ZONA);
        List<Fila> filas = new ArrayList<>();
        for (LocalTime h : horarios()) {
            List<Celda> celdas = new ArrayList<>();
            for (Dia d : dias) {
                boolean pasada = LocalDateTime.of(d.getFecha(), h).plusMinutes(MINUTOS_POR_CITA).isBefore(ahora);
                celdas.add(new Celda(d.getFecha(), h, porEspacio.get(clave(d.getFecha(), h)), pasada));
            }
            filas.add(new Fila(h, celdas));
        }

        model.addAttribute("dias", dias);
        model.addAttribute("filas", filas);
        model.addAttribute("tituloSemana", "Semana del " + corta(lunes) + " al " + corta(sabado) + " de " + sabado.getYear());
        model.addAttribute("semanaAnterior", lunes.minusWeeks(1).toString());
        model.addAttribute("semanaSiguiente", lunes.plusWeeks(1).toString());
        model.addAttribute("semanaActual", lunes.toString());
        model.addAttribute("totalSemana", porEspacio.size());
        model.addAttribute("citasHoy", citaRepository.findByFechaOrderByHoraAsc(hoy));
        model.addAttribute("hoyTexto", CitaCotizacion.textoFecha(hoy));
        return "cotizaciones/calendario";
    }

    // ═══════════════════════════════════════════════════════════════
    // NUEVA / EDITAR / GUARDAR
    // ═══════════════════════════════════════════════════════════════

    @GetMapping("/nueva")
    public String nueva(@RequestParam(required = false) String fecha,
                        @RequestParam(required = false) String hora,
                        Model model) {
        if (!puedeEntrar()) return SIN_ACCESO;
        CitaCotizacion c = new CitaCotizacion();
        LocalDate f = parsearFecha(fecha);
        c.setFecha(f != null ? f : LocalDate.now(CitaCotizacion.ZONA));
        LocalTime h = parsearHora(hora);
        c.setHora(h != null && esHorarioValido(h) ? h : null);
        prepararFormulario(c, model);
        return "cotizaciones/formulario";
    }

    @GetMapping("/{id}/editar")
    public String editar(@PathVariable("id") int id, Model model, RedirectAttributes ra) {
        if (!puedeEntrar()) return SIN_ACCESO;
        Optional<CitaCotizacion> c = citaRepository.findById(id);
        if (c.isEmpty()) {
            ra.addFlashAttribute("error", "Esa cita ya no existe.");
            return "redirect:/cotizaciones";
        }
        prepararFormulario(c.get(), model);
        return "cotizaciones/formulario";
    }

    @PostMapping("/guardar")
    public String guardar(@RequestParam(required = false) Integer id,
                          @RequestParam String fecha,
                          @RequestParam String hora,
                          @RequestParam String nombreCliente,
                          @RequestParam(required = false) String celular,
                          @RequestParam(required = false) String direccion,
                          @RequestParam(required = false) String barrio,
                          @RequestParam(required = false) String notas,
                          @RequestParam(required = false) String asesor,
                          @RequestParam(required = false) String vendedor,
                          @RequestParam(required = false) String ubicacion,
                          @RequestParam(required = false) String tipo,
                          @RequestParam(required = false) String pedidoGarantia,
                          RedirectAttributes ra) {
        if (!puedeEntrar()) return SIN_ACCESO;

        CitaCotizacion c = (id != null && id > 0) ? citaRepository.findById(id).orElse(null) : new CitaCotizacion();
        if (c == null) {
            ra.addFlashAttribute("error", "Esa cita ya no existe.");
            return "redirect:/cotizaciones";
        }
        boolean nueva = c.getId() == 0;
        String volver = nueva ? "redirect:/cotizaciones/nueva?fecha=" + fecha + "&hora=" + hora
                              : "redirect:/cotizaciones/" + c.getId() + "/editar";

        LocalDate f = parsearFecha(fecha);
        LocalTime h = parsearHora(hora);
        if (f == null || h == null) {
            ra.addFlashAttribute("error", "Escoge el día y la hora de la cotización.");
            return volver;
        }
        if (f.getDayOfWeek() == DayOfWeek.SUNDAY) {
            ra.addFlashAttribute("error", "Los domingos no se agendan cotizaciones (es de lunes a sábado).");
            return volver;
        }
        if (!esHorarioValido(h)) {
            ra.addFlashAttribute("error", "La hora debe ser entre 8:30 am y 5:30 pm, cada 30 minutos.");
            return volver;
        }
        // Obligatorios: todo menos "Ubicación exacta" y "Notas"
        List<String> faltan = new ArrayList<>();
        if (estaVacio(nombreCliente)) faltan.add("nombre del cliente");
        if (estaVacio(celular)) faltan.add("celular");
        if (estaVacio(direccion)) faltan.add("dirección");
        if (estaVacio(barrio)) faltan.add("barrio / ciudad");
        if (estaVacio(asesor)) faltan.add("asesor");
        if (estaVacio(vendedor)) faltan.add("vendedor");
        boolean esGarantia = CitaCotizacion.TIPO_GARANTIA.equals(tipo);
        if (esGarantia && estaVacio(notas)) faltan.add("qué pasó (en la garantía)");
        if (!faltan.isEmpty()) {
            ra.addFlashAttribute("error", "Falta llenar: " + String.join(", ", faltan) + ".");
            return volver;
        }
        Optional<CitaCotizacion> ocupada = citaRepository.findByFechaAndHora(f, h);
        if (ocupada.isPresent() && ocupada.get().getId() != c.getId()) {
            ra.addFlashAttribute("error", "Ese espacio (" + CitaCotizacion.textoFecha(f) + ", "
                    + CitaCotizacion.textoHora(h) + ") ya está ocupado por " + ocupada.get().getNombreCliente() + ".");
            return volver;
        }

        // Garantía: el N° del pedido es opcional, pero si se escribe tiene que existir en el almacén
        Integer numeroPedidoGar = null;
        String soloNumeros = pedidoGarantia == null ? "" : pedidoGarantia.replaceAll("[^0-9]", "");
        if (esGarantia && !soloNumeros.isEmpty()) {
            numeroPedidoGar = Integer.parseInt(soloNumeros);
            if (!garantias.existePedidoAlmacen(numeroPedidoGar)) {
                ra.addFlashAttribute("error", "No existe el pedido #" + numeroPedidoGar + " en el almacén. "
                        + "Revisa el número o déjalo vacío.");
                return volver;
            }
        }

        LocalDate fechaAntes = c.getFecha();   // para avisar en el chat si cambió de día u hora
        LocalTime horaAntes = c.getHora();
        c.setFecha(f);
        c.setHora(h);
        c.setNombreCliente(recortar(nombreCliente, 150));
        c.setCelular(recortar(celular, 40));
        c.setDireccion(recortar(direccion, 200));
        c.setBarrio(recortar(barrio, 150));
        c.setNotas(recortar(notas, 1000));
        c.setAsesor(recortar(asesor, 100));
        c.setVendedor(recortar(vendedor, 100));
        c.setUbicacion(recortar(ubicacion, 400));
        c.setTipo(esGarantia ? CitaCotizacion.TIPO_GARANTIA : CitaCotizacion.TIPO_COTIZACION);
        c.setPedidoGarantia(esGarantia ? numeroPedidoGar : null);
        if (nueva) c.setCreadoPor(usuarioActual());
        ubicarEnMapa(c);   // pone el punto en el mapa con la dirección (lo más cerca posible)

        try {
            citaRepository.save(c);
        } catch (Exception e) {
            ra.addFlashAttribute("error", "No se pudo guardar: ese espacio acaba de ocuparse. Escoge otra hora.");
            return volver;
        }
        chat.citaGuardada(c, nueva, fechaAntes, horaAntes);   // chat de cotizaciones (si el día ya se publicó)

        String queEs = esGarantia ? "Visita de garantía" : "Cotización";
        ra.addFlashAttribute("mensaje", nueva
                ? queEs + " agendada. Ahora mándala al grupo de WhatsApp con el botón verde."
                : queEs + " actualizada. Si cambió algo importante, vuelve a mandarla al grupo.");
        ra.addFlashAttribute("recienGuardada", true);
        return "redirect:/cotizaciones/" + c.getId();
    }

    // ═══════════════════════════════════════════════════════════════
    // VER (con el botón de WhatsApp) Y ELIMINAR
    // ═══════════════════════════════════════════════════════════════

    @GetMapping("/{id}")
    public String ver(@PathVariable("id") int id,
                      @RequestParam(required = false) Integer subidas,
                      @RequestParam(required = false) String errorSubida,
                      Model model, RedirectAttributes ra) {
        if (subidas != null && subidas > 0) model.addAttribute("mensaje", subidas == 1
                ? "Se subió 1 archivo y salió en el chat de cotizaciones." : "Se subieron " + subidas + " archivos y salieron en el chat de cotizaciones.");
        if (errorSubida != null) model.addAttribute("error", errorSubida);
        if (!puedeEntrar()) return SIN_ACCESO;
        Optional<CitaCotizacion> c = citaRepository.findById(id);
        if (c.isEmpty()) {
            ra.addFlashAttribute("error", "Esa cita ya no existe.");
            return "redirect:/cotizaciones";
        }
        // Citas guardadas antes de esto: se les busca el punto la primera vez que se abren
        if (ubicarEnMapa(c.get())) citaRepository.save(c.get());
        String mensaje = c.get().getMensajeWhatsapp();
        model.addAttribute("cita", c.get());
        model.addAttribute("mensajeWhatsapp", mensaje);
        // Se usa api.whatsapp.com y no wa.me: wa.me daña los emojis (salen como "?").
        model.addAttribute("urlWhatsapp", "https://api.whatsapp.com/send?text=" + URLEncoder.encode(mensaje, StandardCharsets.UTF_8).replace("+", "%20"));
        model.addAttribute("semanaDeLaCita", c.get().getFecha().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString());
        List<OpcionEstado> estados = new ArrayList<>();
        for (String e : CitaCotizacion.ESTADOS) {
            estados.add(new OpcionEstado(e, CitaCotizacion.nombreEstado(e), CitaCotizacion.iconoEstado(e), CitaCotizacion.pideRazon(e), 0));
        }
        model.addAttribute("estados", estados);
        model.addAttribute("puedeCrearPedidos", puedeCrearPedidos());
        // Para "Garantía": los pedidos del almacén de este mismo cliente
        model.addAttribute("pedidosCliente", garantias.sugerencias(List.of(c.get())).getOrDefault(id, List.of()));
        // Fotos y videos de la cotización (lo que se midió, la ventana, el sitio…)
        List<AdjuntoRepository.Info> adjuntos = adjuntoServicio.listar(Adjunto.COTIZACION, id);
        Map<Long, Boolean> puedeBorrar = new HashMap<>();
        String yo = usuarioActual();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean admin = auth != null && auth.getAuthorities().stream().anyMatch(a -> "ROLE_SUPERUSUARIO".equals(a.getAuthority())
                || "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_TIENDA_ADMIN".equals(a.getAuthority()));
        for (AdjuntoRepository.Info a : adjuntos) puedeBorrar.put(a.getId(), admin || (a.getSubidoPor() != null && a.getSubidoPor().equalsIgnoreCase(yo)));
        model.addAttribute("adjuntos", adjuntos);
        model.addAttribute("puedeBorrarAdjuntos", puedeBorrar);
        return "cotizaciones/ver";
    }

    @PostMapping("/{id}/eliminar")
    public String eliminar(@PathVariable("id") int id, RedirectAttributes ra) {
        if (!puedeEntrar()) return SIN_ACCESO;
        Optional<CitaCotizacion> c = citaRepository.findById(id);
        if (c.isEmpty()) {
            ra.addFlashAttribute("error", "Esa cita ya no existe.");
            return "redirect:/cotizaciones";
        }
        LocalDate lunes = c.get().getFecha().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        chat.citaEliminada(c.get());   // se quita del chat de cotizaciones
        citaRepository.deleteById(id);
        ra.addFlashAttribute("mensaje", "Cita de " + c.get().getNombreCliente() + " eliminada. El espacio quedó libre.");
        return "redirect:/cotizaciones?semana=" + lunes;
    }

    // ═══════════════════════════════════════════════════════════════
    // LISTA DE COTIZACIONES (como los pedidos) Y CAMBIO DE ESTADO
    // ═══════════════════════════════════════════════════════════════

    @GetMapping("/lista")
    public String lista(@RequestParam(required = false) String estado,
                        @RequestParam(required = false) String buscar,
                        @RequestParam(required = false) String mes,
                        @RequestParam(required = false, defaultValue = "0") int pagina,
                        Model model) {
        if (!puedeEntrar()) return SIN_ACCESO;

        String filtroEstado = estado != null && CitaCotizacion.ESTADOS.contains(estado) ? estado : "";
        String texto = normalizar(buscar);
        String filtroMes = mes != null && mes.matches("\\d{4}-\\d{2}") ? mes : "";

        // Primero lo que se busca y el mes; así los contadores de cada estado cuadran con la búsqueda
        List<CitaCotizacion> base = new ArrayList<>();
        for (CitaCotizacion c : citaRepository.findAllByOrderByFechaDescHoraDesc()) {
            if (!filtroMes.isEmpty() && (c.getFecha() == null || !c.getFecha().toString().startsWith(filtroMes))) continue;
            if (!texto.isEmpty()) {
                String todo = normalizar(c.getNombreCliente() + " " + c.getCelular() + " " + c.getDireccion() + " "
                        + c.getBarrio() + " " + c.getAsesor() + " " + c.getVendedor() + " " + c.getNotas());
                if (!todo.contains(texto)) continue;
            }
            base.add(c);
        }
        Map<String, Integer> conteos = new LinkedHashMap<>();
        for (String e : CitaCotizacion.ESTADOS) conteos.put(e, 0);
        for (CitaCotizacion c : base) conteos.merge(c.getEstado(), 1, Integer::sum);

        List<CitaCotizacion> filtradas = new ArrayList<>();
        for (CitaCotizacion c : base) {
            if (filtroEstado.isEmpty() || filtroEstado.equals(c.getEstado())) filtradas.add(c);
        }
        int totalPaginas = Math.max(1, (filtradas.size() + TAMANO_PAGINA_LISTA - 1) / TAMANO_PAGINA_LISTA);
        int actual = Math.min(Math.max(pagina, 0), totalPaginas - 1);
        List<CitaCotizacion> paginaCitas = filtradas.subList(actual * TAMANO_PAGINA_LISTA,
                Math.min(filtradas.size(), (actual + 1) * TAMANO_PAGINA_LISTA));

        List<OpcionEstado> estados = new ArrayList<>();
        for (String e : CitaCotizacion.ESTADOS) {
            estados.add(new OpcionEstado(e, CitaCotizacion.nombreEstado(e), CitaCotizacion.iconoEstado(e),
                    CitaCotizacion.pideRazon(e), conteos.get(e)));
        }

        model.addAttribute("citas", new ArrayList<>(paginaCitas));
        // Para "Garantía": los pedidos del almacén de cada cliente de esta página
        model.addAttribute("pedidosPorCita", garantias.sugerencias(paginaCitas));
        model.addAttribute("estados", estados);
        model.addAttribute("totalBusqueda", base.size());
        model.addAttribute("totalFiltradas", filtradas.size());
        model.addAttribute("estado", filtroEstado);
        model.addAttribute("buscar", buscar != null ? buscar : "");
        model.addAttribute("mes", filtroMes);
        model.addAttribute("paginaActual", actual);
        model.addAttribute("totalPaginas", totalPaginas);
        model.addAttribute("puedeCrearPedidos", puedeCrearPedidos());
        return "cotizaciones/lista";
    }

    /**
     * Cambia el estado de una cotización. En espera / Aplazada / Cancelada piden la razón.
     * Vendida (y todavía sin pedido): si quien la marca puede crear pedidos, se abre el formulario
     * de pedido del almacén con los datos del cliente; si no, queda pendiente en Almacén → Pedidos.
     */
    @PostMapping("/{id}/estado")
    public String cambiarEstado(@PathVariable("id") int id,
                                @RequestParam String estado,
                                @RequestParam(required = false) String motivo,
                                @RequestParam(required = false) String volver,
                                @RequestParam(required = false) String pedidoGarantia,
                                @RequestParam(required = false) String pedidoNumero,
                                RedirectAttributes ra) {
        if (!puedeEntrar()) return SIN_ACCESO;
        String destino = "redirect:" + volverSeguro(volver, id);
        Optional<CitaCotizacion> oc = citaRepository.findById(id);
        if (oc.isEmpty()) {
            ra.addFlashAttribute("error", "Esa cita ya no existe.");
            return "redirect:/cotizaciones/lista";
        }
        CitaCotizacion c = oc.get();
        if (!CitaCotizacion.ESTADOS.contains(estado)) {
            ra.addFlashAttribute("error", "Escoge un estado válido.");
            return destino;
        }
        String razon = recortar(motivo, 500);
        if (CitaCotizacion.pideRazon(estado) && razon.isEmpty()) {
            ra.addFlashAttribute("error", "Escribe por qué la cotización de " + c.getNombreCliente()
                    + " queda «" + CitaCotizacion.nombreEstado(estado) + "».");
            return destino;
        }
        String antes = c.getEstado();
        Integer pedidoAntes = c.getPedidoId();

        // ── GARANTÍA: va al pedido del cliente en el almacén ──
        Integer pedidoGar = null;
        boolean crearPedidoGarantia = false;
        if (CitaCotizacion.GARANTIA.equals(estado)) {
            try {
                pedidoGar = garantias.pedidoParaGarantia(c, pedidoGarantia, pedidoNumero);
            } catch (IllegalArgumentException ex) {
                ra.addFlashAttribute("error", ex.getMessage());
                return destino;
            }
            crearPedidoGarantia = pedidoGar == null;
        } else if (CitaCotizacion.GARANTIA.equals(antes)) {
            // Deja de ser garantía: se suelta del pedido (el pedido sigue como esté en el almacén)
            c.setPedidoId(null);
        }

        c.setEstado(estado);
        c.setMotivoEstado(CitaCotizacion.pideRazon(estado) ? razon : null);
        c.setFechaEstado(LocalDateTime.now(CitaCotizacion.ZONA));
        c.setEstadoPor(usuarioActual());
        if (pedidoGar != null) c.setPedidoId(pedidoGar);
        if (crearPedidoGarantia) c.setPedidoId(null);
        citaRepository.save(c);

        if (pedidoGar != null) {
            // Al almacén: el pedido queda en Garantía (calendario, chat del almacén, fecha del cambio)
            if (!CitaCotizacion.GARANTIA.equals(antes) || !pedidoGar.equals(pedidoAntes)) {
                garantias.ponerPedidoEnGarantia(pedidoGar, c, razon, usuarioActual());
            }
            ra.addFlashAttribute("mensaje", "🛠️ Garantía de " + c.getNombreCliente() + ": el pedido #" + pedidoGar
                    + " quedó en «Garantía» en el almacén. Se agenda en Instalaciones → Garantías.");
            return destino;
        }
        if (crearPedidoGarantia) {
            if (puedeCrearPedidos()) {
                ra.addFlashAttribute("mensaje", "🛠️ " + c.getNombreCliente() + " no tiene pedido en el sistema: "
                        + "llena el pedido de garantía (qué se arregla o se cambia) y guárdalo. Queda en «Garantía».");
                return "redirect:/almacen/nuevo?cotizacion=" + c.getId();
            }
            ra.addFlashAttribute("mensaje", "🛠️ Garantía de " + c.getNombreCliente() + " guardada. Como no tiene pedido en el "
                    + "sistema, un vendedor crea el pedido de garantía desde Almacén → Pedidos.");
            return destino;
        }

        // Si se cancela una cita de hoy en adelante, se quita del chat de cotizaciones (y se avisa)
        if (CitaCotizacion.CANCELADA.equals(estado) && !CitaCotizacion.CANCELADA.equals(antes)) {
            chat.citaEliminada(c);
        }

        if (c.isFaltaPedido()) {
            if (puedeCrearPedidos()) {
                ra.addFlashAttribute("mensaje", "🎉 ¡Cotización vendida! Ya están puestos los datos del cliente: "
                        + "llena lo que falta (cédula, productos, precios, entrega) y guarda el pedido.");
                return "redirect:/almacen/nuevo?cotizacion=" + c.getId();
            }
            ra.addFlashAttribute("mensaje", "🎉 Cotización de " + c.getNombreCliente() + " marcada como vendida. "
                    + "Un vendedor la pasa a pedido desde Almacén → Pedidos.");
            return destino;
        }
        ra.addFlashAttribute("mensaje", "Cotización de " + c.getNombreCliente() + ": "
                + CitaCotizacion.nombreEstado(estado) + ".");
        return destino;
    }

    /** Solo se vuelve a páginas de cotizaciones (nunca a otro sitio). */
    private static String volverSeguro(String volver, int id) {
        if (volver != null && volver.startsWith("/cotizaciones") && !volver.contains("//")
                && !volver.contains("\r") && !volver.contains("\n")) {
            return volver.replaceAll("([?&])token=[^&]*&?", "$1").replaceAll("[?&]$", "");
        }
        return "/cotizaciones/" + id;
    }

    /** ¿Puede crear pedidos en el almacén? (los mismos de /almacen/nuevo: vendedores y administradores) */
    public static boolean puedeCrearPedidos() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        return auth.getAuthorities().stream().anyMatch(a -> "ROLE_TIENDA".equals(a.getAuthority())
                || "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private static String normalizar(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).trim();
    }

    /** Horas ocupadas de un día ("08:30", "09:00"…), para marcar en el formulario al cambiar la fecha. */
    @GetMapping("/ocupadas")
    @ResponseBody
    public List<String> ocupadas(@RequestParam String fecha,
                                 @RequestParam(required = false, defaultValue = "0") int excluir) {
        List<String> lista = new ArrayList<>();
        if (!puedeEntrar()) return lista;
        LocalDate f = parsearFecha(fecha);
        if (f == null) return lista;
        for (CitaCotizacion c : citaRepository.findByFechaOrderByHoraAsc(f)) {
            if (c.getId() != excluir) lista.add(c.getHora().toString());
        }
        return lista;
    }

    // ═══════════════════════════════════════════════════════════════
    // AYUDAS
    // ═══════════════════════════════════════════════════════════════

    public static boolean puedeEntrar() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null) return false;
        // El SUPER USUARIO (el administrador general) entra siempre. Los demás ADMIN no.
        // El SUPER USUARIO y el ADMINISTRADOR DE LA TIENDA (TIENDA_ADMIN) entran siempre
        if (auth.getAuthorities().stream().anyMatch(a -> "ROLE_SUPERUSUARIO".equals(a.getAuthority())
                || "ROLE_TIENDA_ADMIN".equals(a.getAuthority()))) return true;
        return USUARIOS_PERMITIDOS.contains(auth.getName().trim().toLowerCase(Locale.ROOT));
    }

    /** 8:30, 9:00, … 5:30 pm. */
    public static List<LocalTime> horarios() {
        List<LocalTime> lista = new ArrayList<>();
        for (LocalTime h = PRIMERA_HORA; !h.isAfter(ULTIMA_HORA); h = h.plusMinutes(MINUTOS_POR_CITA)) lista.add(h);
        return lista;
    }

    private static boolean esHorarioValido(LocalTime h) {
        return h != null && horarios().contains(h.withSecond(0).withNano(0));
    }

    /** Arma la lista de horas del formulario: las ocupadas ese día salen marcadas. */
    private void prepararFormulario(CitaCotizacion c, Model model) {
        Set<LocalTime> ocupadas = new HashSet<>();
        if (c.getFecha() != null) {
            for (CitaCotizacion otra : citaRepository.findByFechaOrderByHoraAsc(c.getFecha())) {
                if (otra.getId() != c.getId()) ocupadas.add(otra.getHora());
            }
        }
        List<OpcionHora> opciones = new ArrayList<>();
        for (LocalTime h : horarios()) {
            opciones.add(new OpcionHora(h.toString(), CitaCotizacion.textoHora(h) + " – " + CitaCotizacion.textoHora(h.plusMinutes(30)),
                    ocupadas.contains(h), h.equals(c.getHora())));
        }
        model.addAttribute("cita", c);
        model.addAttribute("opcionesHora", opciones);
        model.addAttribute("fechaValor", c.getFecha() != null ? c.getFecha().toString() : "");
        model.addAttribute("esNueva", c.getId() == 0);
    }

    private static String clave(LocalDate f, LocalTime h) { return f + "T" + h; }

    private static String corta(LocalDate f) {
        return f.getDayOfMonth() + " " + f.getMonth().getDisplayName(TextStyle.SHORT, CitaCotizacion.ES).replace(".", "");
    }

    private static LocalDate parsearFecha(String s) {
        if (s == null || s.isBlank()) return null;
        try { return LocalDate.parse(s.trim()); } catch (Exception e) { return null; }
    }

    private static LocalTime parsearHora(String s) {
        if (s == null || s.isBlank()) return null;
        try { return LocalTime.parse(s.trim()); } catch (Exception e) { return null; }
    }

    private static boolean estaVacio(String s) {
        return s == null || s.isBlank();
    }

    private static String recortar(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "";
    }

    // ── Clases para pintar el calendario ───────────────────────────

    public static class Dia {
        private final LocalDate fecha;
        private final boolean hoy;
        Dia(LocalDate fecha, boolean hoy) { this.fecha = fecha; this.hoy = hoy; }
        public LocalDate getFecha() { return fecha; }
        public boolean isHoy() { return hoy; }
        public String getNombre() {
            String n = fecha.getDayOfWeek().getDisplayName(TextStyle.FULL, CitaCotizacion.ES);
            return Character.toUpperCase(n.charAt(0)) + n.substring(1);
        }
        public String getNumero() { return String.format("%02d/%02d", fecha.getDayOfMonth(), fecha.getMonthValue()); }
    }

    public static class Fila {
        private final LocalTime hora;
        private final List<Celda> celdas;
        Fila(LocalTime hora, List<Celda> celdas) { this.hora = hora; this.celdas = celdas; }
        public String getHoraTexto() { return CitaCotizacion.textoHora(hora); }
        public List<Celda> getCeldas() { return celdas; }
    }

    public static class Celda {
        private final LocalDate fecha;
        private final LocalTime hora;
        private final CitaCotizacion cita;
        private final boolean pasada;
        Celda(LocalDate fecha, LocalTime hora, CitaCotizacion cita, boolean pasada) {
            this.fecha = fecha; this.hora = hora; this.cita = cita; this.pasada = pasada;
        }
        public CitaCotizacion getCita() { return cita; }
        public boolean isPasada() { return pasada; }
        public String getUrlNueva() { return "/cotizaciones/nueva?fecha=" + fecha + "&hora=" + hora; }
        public String getUrlVer() { return cita != null ? "/cotizaciones/" + cita.getId() : ""; }
    }

    public static class OpcionEstado {
        private final String codigo, nombre, icono;
        private final boolean pideRazon;
        private final int cantidad;
        OpcionEstado(String codigo, String nombre, String icono, boolean pideRazon, int cantidad) {
            this.codigo = codigo; this.nombre = nombre; this.icono = icono; this.pideRazon = pideRazon; this.cantidad = cantidad;
        }
        public String getCodigo() { return codigo; }
        public String getNombre() { return nombre; }
        public String getIcono() { return icono; }
        public boolean isPideRazon() { return pideRazon; }
        public int getCantidad() { return cantidad; }
    }

    public static class OpcionHora {
        private final String valor;
        private final String texto;
        private final boolean ocupada;
        private final boolean elegida;
        OpcionHora(String valor, String texto, boolean ocupada, boolean elegida) {
            this.valor = valor; this.texto = texto; this.ocupada = ocupada; this.elegida = elegida;
        }
        public String getValor() { return valor; }
        public String getTexto() { return texto; }
        public boolean isOcupada() { return ocupada; }
        public boolean isElegida() { return elegida; }
    }
}
