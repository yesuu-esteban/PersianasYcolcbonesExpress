package Colcones_Persinas.proyecto_express.modelo;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.Locale;

/**
 * Una cita para ir a COTIZAR donde un cliente (solo cotización: no es instalación ni limpieza).
 * Cada cita ocupa un espacio de 30 minutos en el calendario de Fabián.
 * No puede haber dos citas el mismo día a la misma hora.
 */
@Entity
@Table(name = "cita_cotizacion",
       uniqueConstraints = @UniqueConstraint(name = "uk_cita_cotizacion_fecha_hora", columnNames = {"fecha", "hora"}))
@Getter @Setter @NoArgsConstructor
public class CitaCotizacion {

    public static final ZoneId ZONA = ZoneId.of("America/Bogota");
    public static final Locale ES = Locale.of("es", "CO");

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

    @Column(name = "creado_por", length = 80)
    private String creadoPor = "";

    @Column(name = "fecha_creacion")
    private LocalDateTime fechaCreacion = LocalDateTime.now(ZONA);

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

    /** Mensaje que se manda al grupo de WhatsApp. */
    @Transient
    public String getMensajeWhatsapp() {
        StringBuilder sb = new StringBuilder();
        sb.append("📋 *NUEVA COTIZACIÓN*\n");
        sb.append("📅 ").append(getFechaTexto()).append("\n");
        sb.append("🕘 ").append(getHoraTexto()).append(" – ").append(getHoraFinTexto()).append("\n");
        sb.append("👤 Cliente: ").append(texto(nombreCliente)).append("\n");
        if (!vacio(celular)) sb.append("📱 Celular: ").append(celular.trim()).append("\n");
        if (!vacio(direccion) || !vacio(barrio)) {
            sb.append("📍 Dirección: ").append(texto(direccion));
            if (!vacio(barrio)) sb.append(vacio(direccion) ? "" : " — ").append(barrio.trim());
            sb.append("\n");
        }
        if (!vacio(notas)) sb.append("📝 Notas: ").append(notas.trim()).append("\n");
        return sb.toString().trim();
    }

    private static boolean vacio(String s) { return s == null || s.isBlank(); }
    private static String texto(String s) { return s == null ? "" : s.trim(); }
}