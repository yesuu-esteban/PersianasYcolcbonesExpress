package Colcones_Persinas.proyecto_express.modelo.almacen;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Historial de cuando un pedido de almacén pasa a "Garantía" o "Cancelado", con la RAZÓN.
 * Se anota tanto si el cambio se hace en el listado de almacén como desde el calendario
 * de instalaciones. Así se sabe qué productos están en garantía o cancelados, y por qué.
 * (Tabla nueva: Railway la crea sola.)
 */
@Entity
@Table(name = "almacen_novedad_pedido", indexes = @Index(name = "idx_novedad_pedido", columnList = "pedido_id"))
public class NovedadPedido {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy h:mm a", new Locale("es", "CO"));

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "pedido_id", nullable = false)
    private Integer pedidoId;

    /** "Garantía" o "Cancelado" (el estado que tomó el pedido). */
    @Column(length = 40)
    private String estado;

    @Column(length = 500)
    private String motivo;

    private LocalDateTime fecha;

    @Column(length = 80)
    private String usuario;

    /** "Almacén" o "Calendario": desde dónde se hizo el cambio. */
    @Column(length = 30)
    private String origen;

    public NovedadPedido() { }

    public NovedadPedido(Integer pedidoId, String estado, String motivo, LocalDateTime fecha, String usuario, String origen) {
        this.pedidoId = pedidoId;
        this.estado = estado;
        this.motivo = motivo;
        this.fecha = fecha;
        this.usuario = usuario;
        this.origen = origen;
    }

    @Transient
    public String getFechaTexto() {
        return fecha != null ? fecha.format(FMT) : "";
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Integer getPedidoId() { return pedidoId; }
    public void setPedidoId(Integer pedidoId) { this.pedidoId = pedidoId; }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }
    public LocalDateTime getFecha() { return fecha; }
    public void setFecha(LocalDateTime fecha) { this.fecha = fecha; }
    public String getUsuario() { return usuario; }
    public void setUsuario(String usuario) { this.usuario = usuario; }
    public String getOrigen() { return origen; }
    public void setOrigen(String origen) { this.origen = origen; }
}