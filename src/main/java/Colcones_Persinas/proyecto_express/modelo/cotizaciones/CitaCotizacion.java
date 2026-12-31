package Colcones_Persinas.proyecto_express.modelo.cotizaciones;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/**
 * Una cita para ir a COTIZAR donde un cliente (solo cotización: no es instalación ni limpieza).
 * Cada cita ocupa un espacio de 30 minutos en el calendario de Fabián.
 * No puede haber dos citas el mismo día a la misma hora.
 *
 * ESTADO de la cotización (se ve en la lista /cotizaciones/lista y en el calendario):
 *   Agendada → Vendida / En espera / Aplazada / Cancelada.
 *   En espera, Aplazada y Cancelada piden la RAZÓN.
 *   Vendida pasa al formulario de pedido del almacén con los datos del cliente ya puestos;
 *   cuando se guarda ese pedido, queda su número en "pedidoId".
 */
@Entity
@Table(name = "cita_cotizacion",
       uniqueConstraints = @UniqueConstraint(name = "uk_cita_cotizacion_fecha_hora", columnNames = {"fecha", "hora"}))
@Getter @Setter @NoArgsConstructor
public class CitaCotizacion {

    public static final ZoneId ZONA = ZoneId.of("America/Bogota");
    public static final Locale ES = Locale.of("es", "CO");

    // ── Estados ──
    public static final String AGENDADA = "AGENDADA";
    public static final String VENDIDA = "VENDIDA";
    public static final String EN_ESPERA = "EN_ESPERA";
    public static final String APLAZADA = "APLAZADA";
    public static final String CANCELADA = "CANCELADA";
    /** El cliente ya compró antes y lo que tiene es una GARANTÍA: pasa al almacén (pedido en "Garantía"). */
    public static final String GARANTIA = "GARANTIA";
    public static final String TIPO_COTIZACION = "COTIZACION";
    public static final String TIPO_GARANTIA = "GARANTIA";

    public static final List<String> ESTADOS = List.of(AGENDADA, VENDIDA, GARANTIA, EN_ESPERA, APLAZADA, CANCELADA);
    /** Los que piden escribir por qué. */
    public static final List<String> ESTADOS_CON_RAZON = List.of(GARANTIA, EN_ESPERA, APLAZADA, CANCELADA);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;

    @Column(nullable = false)
    private LocalDate fecha;

    @Column(nullable = false)
    private LocalTime hora;

    @Column(name = "nombre_cliente", length = 150, nullable = false)
    private String nombreCliente = "";

    @Column(length = 40)
    private String celular = "";

    @Column(length = 200)
    private String direccion = "";

    /** Barrio y/o ciudad. */
    @Column(length = 150)
    private String barrio = "";

    @Column(length = 1000)
    private String notas = "";

    /** Asesor que va a hacer la cotización. */
    @Column(length = 100)
    private String asesor = "";

    /** Vendedor que consiguió o atiende al cliente. (Las citas viejas lo tienen vacío.) */
    @Column(length = 100)
    private String vendedor = "";

    /**
     * Ubicación exacta (opcional): el link que manda el cliente (Google Maps, WhatsApp)
     * o coordenadas "4.5338, -75.6811". Si está vacía se usa la dirección.
     */
    @Column(length = 400)
    private String ubicacion = "";

    /** Punto en el mapa encontrado con la dirección (se busca solo al guardar). */
    private Double latitud;
    private Double longitud;

    /** Qué tan exacto es el punto: "la dirección", "el barrio Recreo", "la ciudad (Armenia)"… */
    @Column(name = "precision_ubicacion", length = 150)
    private String precisionUbicacion;

    /** La dirección con la que se buscó el punto (si cambia, se vuelve a buscar). */
    @Column(name = "direccion_buscada", length = 400)
    private String direccionBuscada;

    @Column(name = "creado_por", length = 80)
    private String creadoPor = "";

    @Column(name = "fecha_creacion")
    private LocalDateTime fechaCreacion = LocalDateTime.now(ZONA);

    /** AGENDADA, VENDIDA, EN_ESPERA, APLAZADA o CANCELADA. Las citas viejas lo tienen vacío (= Agendada). */
    @Column(length = 20)
    private String estado = AGENDADA;

    /** Por qué quedó en espera, aplazada o cancelada. */
    @Column(name = "motivo_estado", length = 500)
    private String motivoEstado;

    @Column(name = "fecha_estado")
    private LocalDateTime fechaEstado;

    /** Usuario que cambió el estado por última vez. */
    @Column(name = "estado_por", length = 80)
    private String estadoPor;

    /** Número del pedido del almacén que salió de esta cotización (cuando se vendió). */
    // ── Qué es la visita: una COTIZACIÓN (para vender) o una GARANTÍA (ir a ver y solucionar) ──
    @Column(length = 15)
    private String tipo = TIPO_COTIZACION;

    /** Si es garantía: el N° del pedido del almacén que tiene la garantía (si se sabe al agendar). */
    @Column(name = "pedido_garantia")
    private Integer pedidoGarantia;

    @Column(name = "pedido_id")
    private Integer pedidoId;

    // ── Estado: para mostrar ───────────────────────────────────────

    public String getEstado() {
        return estado == null || estado.isBlank() ? AGENDADA : estado;
    }

    public static String nombreEstado(String e) {
        if (e == null) return "Agendada";
        switch (e) {
            case VENDIDA: return "Vendida";
            case GARANTIA: return "Garantía";
            case EN_ESPERA: return "En espera";
            case APLAZADA: return "Aplazada";
            case CANCELADA: return "Cancelada";
            default: return "Agendada";
        }
    }

    public static String iconoEstado(String e) {
        if (e == null) return "🗓️";
        switch (e) {
            case VENDIDA: return "✅";
            case GARANTIA: return "🛠️";
            case EN_ESPERA: return "⏳";
            case APLAZADA: return "📆";
            case CANCELADA: return "❌";
            default: return "🗓️";
        }
    }

    public static boolean pideRazon(String e) { return e != null && ESTADOS_CON_RAZON.contains(e); }

    @Transient
    public String getEstadoTexto() { return nombreEstado(getEstado()); }

    @Transient
    public String getEstadoIcono() { return iconoEstado(getEstado()); }

    /** Clase CSS: "estado-agendada", "estado-vendida", "estado-en-espera"… */
    @Transient
    public String getEstadoClase() { return "estado-" + getEstado().toLowerCase(Locale.ROOT).replace('_', '-'); }

    @Transient
    public boolean isVendida() { return VENDIDA.equals(getEstado()); }

    /** Las citas viejas (sin tipo) son cotizaciones. */
    public String getTipo() { return TIPO_GARANTIA.equals(tipo) ? TIPO_GARANTIA : TIPO_COTIZACION; }

    /** La VISITA es de garantía (se agendó para ir a ver y solucionar). */
    @Transient
    public boolean isVisitaGarantia() { return TIPO_GARANTIA.equals(getTipo()); }

    @Transient
    public String getTipoTexto() { return isVisitaGarantia() ? "Garantía" : "Cotización"; }

    @Transient
    public String getTipoIcono() { return isVisitaGarantia() ? "🛠️" : "📋"; }

    @Transient
    public boolean isGarantia() { return GARANTIA.equals(getEstado()); }

    /** Garantía que todavía no está en ningún pedido del almacén (hay que crear el pedido de garantía). */
    @Transient
    public boolean isGarantiaSinPedido() { return isGarantia() && pedidoId == null; }

    /** Vendida pero todavía sin pedido en el almacén. */
    @Transient
    public boolean isFaltaPedido() { return isVendida() && pedidoId == null; }

    /** "25/12/2026 3:40 pm" (cuándo cambió el estado). */
    @Transient
    public String getFechaEstadoTexto() {
        if (fechaEstado == null) return "";
        return String.format("%02d/%02d/%d ", fechaEstado.getDayOfMonth(), fechaEstado.getMonthValue(), fechaEstado.getYear())
                + textoHora(fechaEstado.toLocalTime());
    }

    /** "dirección — barrio" (lo que va en la dirección del pedido). */
    @Transient
    public String getDireccionCompleta() {
        String d = texto(direccion), b = texto(barrio);
        if (d.isEmpty()) return b;
        return b.isEmpty() ? d : d + " — " + b;
    }

    // ── Para mostrar ───────────────────────────────────────────────

    /** "8:30 am", "2:00 pm". */
    public static String textoHora(LocalTime h) {
        if (h == null) return "";
        int hora12 = h.getHour() % 12 == 0 ? 12 : h.getHour() % 12;
        return hora12 + ":" + String.format("%02d", h.getMinute()) + (h.getHour() < 12 ? " am" : " pm");
    }

    /** "Lunes 15/12/2026". */
    public static String textoFecha(LocalDate f) {
        if (f == null) return "";
        String dia = f.getDayOfWeek().getDisplayName(TextStyle.FULL, ES);
        return Character.toUpperCase(dia.charAt(0)) + dia.substring(1) + " "
                + String.format("%02d/%02d/%d", f.getDayOfMonth(), f.getMonthValue(), f.getYear());
    }

    @Transient
    public String getHoraTexto() { return textoHora(hora); }

    /** Hora en que termina el espacio (30 min después). */
    @Transient
    public String getHoraFinTexto() { return hora == null ? "" : textoHora(hora.plusMinutes(30)); }

    @Transient
    public String getFechaTexto() { return textoFecha(fecha); }

    @Transient
    public boolean isDomingo() { return fecha != null && fecha.getDayOfWeek() == DayOfWeek.SUNDAY; }

    // ── Mapa y ubicación ───────────────────────────────────────────

    private static final java.util.regex.Pattern COORDENADAS =
            java.util.regex.Pattern.compile("^\\s*(-?\\d{1,2}(?:\\.\\d+)?)\\s*,\\s*(-?\\d{1,3}(?:\\.\\d+)?)\\s*$");

    private static String codificar(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** "4.5338,-75.6811" si en ubicación escribieron coordenadas; si no, null. */
    @Transient
    public String getCoordenadas() {
        if (vacio(ubicacion)) return null;
        java.util.regex.Matcher m = COORDENADAS.matcher(ubicacion);
        return m.matches() ? m.group(1) + "," + m.group(2) : null;
    }

    /** Lo que se busca en el mapa: "dirección, barrio, Colombia". */
    @Transient
    public String getTextoDireccionMapa() {
        StringBuilder sb = new StringBuilder();
        if (!vacio(direccion)) sb.append(direccion.trim());
        if (!vacio(barrio)) sb.append(sb.length() > 0 ? ", " : "").append(barrio.trim());
        if (sb.length() == 0) return "";
        return sb.append(", Colombia").toString();
    }

    /**
     * ¿Se puso la UBICACIÓN EXACTA (link o coordenadas)? Solo entonces se muestra el mapa,
     * el botón de abrirlo y la línea 🗺 del mensaje de WhatsApp. Con solo la dirección, no.
     */
    @Transient
    public boolean isTieneUbicacion() {
        return !vacio(ubicacion);
    }

    /** El punto del mapa: las coordenadas que escribieron o, si no, las encontradas con la dirección. */
    @Transient
    public String getPuntoMapa() {
        String c = getCoordenadas();
        if (c != null) return c;
        if (latitud != null && longitud != null) {
            return String.format(Locale.ROOT, "%.6f,%.6f", latitud, longitud);
        }
        return null;
    }

    /** Link para abrir la ubicación en Google Maps (es el que se comparte). */
    @Transient
    public String getUrlMapa() {
        if (!vacio(ubicacion) && ubicacion.trim().toLowerCase(Locale.ROOT).startsWith("http")) return ubicacion.trim();
        String punto = getPuntoMapa();
        if (punto != null) return "https://www.google.com/maps/search/?api=1&query=" + codificar(punto);
        String d = getTextoDireccionMapa();
        return d.isEmpty() ? "" : "https://www.google.com/maps/search/?api=1&query=" + codificar(d);
    }

    /** Mapa para mostrar dentro de la página, con el punto puesto (o la dirección si no hay punto). */
    @Transient
    public String getUrlMapaEmbebido() {
        String punto = getPuntoMapa();
        String q = punto != null ? punto : getTextoDireccionMapa();
        int zoom = punto == null ? 16 : (precisionUbicacion != null && precisionUbicacion.startsWith("la ciudad") ? 13 : 17);
        return q.isEmpty() ? "" : "https://www.google.com/maps?q=" + codificar(q) + "&z=" + zoom + "&output=embed";
    }

    /** Texto para avisar qué tan exacto es el punto del mapa (vacío si es exacto o lo pusieron a mano). */
    @Transient
    public String getAvisoPrecision() {
        if (getCoordenadas() != null || isUbicacionEsLink()) return "";
        if (latitud == null || longitud == null) {
            return vacio(getTextoDireccionMapa()) ? "" : "No se encontró esa dirección en el mapa; se muestra la búsqueda de Google.";
        }
        if (precisionUbicacion == null || "la dirección".equals(precisionUbicacion)) return "";
        return "Punto aproximado: no se encontró la casa exacta, se ubicó en " + precisionUbicacion
                + ". Si el cliente manda su ubicación, pégala en la cita para que quede exacta.";
    }

    /** ¿La ubicación es un link que no se puede dibujar en el mapa de la página? */
    @Transient
    public boolean isUbicacionEsLink() {
        return !vacio(ubicacion) && ubicacion.trim().toLowerCase(Locale.ROOT).startsWith("http");
    }

    /** Mensaje que se manda al grupo de WhatsApp (sin "Cliente:", "Celular:"…: cada dato ya va con su emoji). */
    @Transient
    public String getMensajeWhatsapp() {
        StringBuilder sb = new StringBuilder();
        sb.append(isVisitaGarantia() ? "🛠️ *VISITA DE GARANTÍA*\n" : "📋 *NUEVA COTIZACIÓN*\n");
        if (isVisitaGarantia() && pedidoGarantia != null) sb.append("🧾 Pedido #").append(pedidoGarantia).append("\n");
        sb.append("📅 ").append(getFechaTexto()).append("\n");
        sb.append("🕘 ").append(getHoraTexto()).append(" – ").append(getHoraFinTexto()).append("\n");
        sb.append("👤 ").append(texto(nombreCliente)).append("\n");
        if (!vacio(celular)) sb.append("📱 ").append(celular.trim()).append("\n");
        if (!vacio(direccion) || !vacio(barrio)) {
            sb.append("📍 ").append(texto(direccion));
            if (!vacio(barrio)) sb.append(vacio(direccion) ? "" : " — ").append(barrio.trim());
            sb.append("\n");
        }
        if (isTieneUbicacion() && !getUrlMapa().isEmpty()) sb.append("🗺 ").append(getUrlMapa()).append("\n");
        if (!vacio(asesor)) sb.append("🧑‍💼 ").append(asesor.trim()).append("\n");
        if (!vacio(vendedor)) sb.append("🤝 ").append(vendedor.trim()).append("\n");
        if (!vacio(notas)) sb.append(isVisitaGarantia() ? "🛠️ Qué pasó: " : "📝 Notas: ").append(notas.trim()).append("\n");
        return sb.toString().trim();
    }

    private static boolean vacio(String s) { return s == null || s.isBlank(); }
    private static String texto(String s) { return s == null ? "" : s.trim(); }
}
