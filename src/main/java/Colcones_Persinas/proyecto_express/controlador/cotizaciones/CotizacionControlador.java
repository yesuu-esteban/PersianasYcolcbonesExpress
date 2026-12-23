package Colcones_Persinas.proyecto_express.controlador.cotizaciones;

import Colcones_Persinas.proyecto_express.modelo.cotizaciones.CitaCotizacion;
import Colcones_Persinas.proyecto_express.repository.cotizaciones.CitaCotizacionRepository;
import Colcones_Persinas.proyecto_express.servicio.chat.ChatCotizacionesServicio;
import Colcones_Persinas.proyecto_express.servicio.cotizaciones.GeocodificadorServicio;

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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.time.temporal.TemporalAdjusters;

/**
 * Calendario de COTIZACIONES (solo cotizar: no es instalación ni limpieza). Rutas "/cotizaciones/**".
 *
 *  - Horario: lunes a sábado, de 8:30 am a 6:00 pm, en espacios de 30 minutos
 *    (el primero 8:30 y el último 5:30). Un cliente por espacio.
 *  - Lo usan Fabián y Yuli (la recepcionista, rol TIENDA): ella agenda y ve la agenda.
 *    Los demás vuelven al portal. El acceso es por USUARIO, no por rol.
 *  - Al guardar una cita sale el botón para mandarla al grupo de WhatsApp con el
 *    mensaje ya escrito (WhatsApp no deja que un programa escriba solo en un grupo).
 */
@Controller
@RequestMapping("/cotizaciones")
@PreAuthorize("isAuthenticated()")   // quién entra lo decide USUARIOS_PERMITIDOS (abajo)
public class CotizacionControlador {

    /**
     * Usuarios que pueden usar el calendario (en minúscula). También quedan fijos en el chat de cotizaciones.
     *  - fabian: el administrador.
     *  - yuli:   la recepcionista (rol TIENDA): agenda y ve la agenda.
     *  - admin2: SOLO PARA PROBAR. Cuando ya funcione, bórralo de aquí, de ADMINISTRADORES_CHAT y de portal.html.
     */
    public static final Set<String> USUARIOS_PERMITIDOS = Set.of("fabian", "yuli", "admin2");

    /** Los que agregan o quitan gente del chat de cotizaciones ("admin2" solo para probar). */
    public static final Set<String> ADMINISTRADORES_CHAT = Set.of("fabian", "admin2");

    public static final LocalTime PRIMERA_HORA = LocalTime.of(8, 30);
    public static final LocalTime ULTIMA_HORA = LocalTime.of(17, 30);
    public static final int MINUTOS_POR_CITA = 30;

    private static final String SIN_ACCESO = "redirect:/portal";

    private final CitaCotizacionRepository citaRepository;
    private final GeocodificadorServicio geocodificador;
    private final ChatCotizacionesServicio chat;

    public CotizacionControlador(CitaCotizacionRepository citaRepository, GeocodificadorServicio geocodificador,
                                 ChatCotizacionesServicio chat) {
        this.citaRepository = citaRepository;
        this.geocodificador = geocodificador;
        this.chat = chat;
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
        if (nueva) c.setCreadoPor(usuarioActual());
        ubicarEnMapa(c);   // pone el punto en el mapa con la dirección (lo más cerca posible)

        try {
            citaRepository.save(c);
        } catch (Exception e) {
            ra.addFlashAttribute("error", "No se pudo guardar: ese espacio acaba de ocuparse. Escoge otra hora.");
            return volver;
        }
        chat.citaGuardada(c, nueva, fechaAntes, horaAntes);   // chat de cotizaciones (si el día ya se publicó)

        ra.addFlashAttribute("mensaje", nueva
                ? "Cotización agendada. Ahora mándala al grupo de WhatsApp con el botón verde."
                : "Cotización actualizada. Si cambió algo importante, vuelve a mandarla al grupo.");
        ra.addFlashAttribute("recienGuardada", true);
        return "redirect:/cotizaciones/" + c.getId();
    }

    // ═══════════════════════════════════════════════════════════════
    // VER (con el botón de WhatsApp) Y ELIMINAR
    // ═══════════════════════════════════════════════════════════════

    @GetMapping("/{id}")
    public String ver(@PathVariable("id") int id, Model model, RedirectAttributes ra) {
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
        if (auth.getAuthorities().stream().anyMatch(a -> "ROLE_SUPERUSUARIO".equals(a.getAuthority()))) return true;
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