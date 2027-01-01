package Colcones_Persinas.proyecto_express.modelo.adjuntos;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Una FOTO o un VIDEO subido al sistema (tabla nueva "adjunto": Railway la crea sola).
 * El archivo se guarda dentro de la base de datos (no en el disco de Railway, que se borra en cada
 * despliegue), así no se pierde nunca.
 *
 * Va pegado a algo, según tipoRef + referenciaId:
 *   PEDIDO_ALMACEN     → un pedido del almacén (ej. las fotos de una GARANTÍA)
 *   COTIZACION         → una cita del calendario de cotizaciones
 *   CHAT_ALMACEN       → subido directo en el chat del almacén
 *   CHAT_COTIZACIONES  → subido directo en el chat de cotizaciones
 * Lo de pedidos y cotizaciones también se publica en su chat.
 */
@Entity
@Table(name = "adjunto", indexes = @Index(name = "idx_adjunto_ref", columnList = "tipo_ref, referencia_id"))
public class Adjunto {

    public static final ZoneId ZONA = ZoneId.of("America/Bogota");
    public static final String PEDIDO_ALMACEN = "PEDIDO_ALMACEN";
    public static final String COTIZACION = "COTIZACION";
    public static final String CHAT_ALMACEN = "CHAT_ALMACEN";
    public static final String CHAT_COTIZACIONES = "CHAT_COTIZACIONES";
    /** Tarea del calendario de instalaciones que no tiene pedido (tarea personal, visita, etc.). */
    public static final String TAREA = "TAREA";
    /** Foto o video mandado directo en el chat de instaladores. */
    public static final String CHAT_INSTALADORES = "CHAT_INSTALADORES";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tipo_ref", length = 30, nullable = false)
    private String tipoRef;

    @Column(name = "referencia_id")
    private Integer referenciaId;

    /** Nombre original del archivo. */
    @Column(length = 200)
    private String nombre;

    @Column(name = "content_type", length = 100)
    private String contentType;

    /** Tamaño en bytes. */
    private Long tamano;

    /** Lo que se escribió junto con la foto (ej. "la tela llegó rayada"). */
    @Column(length = 500)
    private String nota;

    @Column(name = "subido_por", length = 80)
    private String subidoPor;

    private LocalDateTime fecha;

    /** El archivo. Las listas NO lo cargan (usan AdjuntoRepository.Info); solo se lee al mostrarlo. */
    @Column(name = "datos", nullable = false, columnDefinition = "bytea")
    private byte[] datos;

    public Adjunto() { }

    public boolean isVideo() { return contentType != null && contentType.startsWith("video/"); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTipoRef() { return tipoRef; }
    public void setTipoRef(String tipoRef) { this.tipoRef = tipoRef; }
    public Integer getReferenciaId() { return referenciaId; }
    public void setReferenciaId(Integer referenciaId) { this.referenciaId = referenciaId; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public Long getTamano() { return tamano; }
    public void setTamano(Long tamano) { this.tamano = tamano; }
    public String getNota() { return nota; }
    public void setNota(String nota) { this.nota = nota; }
    public String getSubidoPor() { return subidoPor; }
    public void setSubidoPor(String subidoPor) { this.subidoPor = subidoPor; }
    public LocalDateTime getFecha() { return fecha; }
    public void setFecha(LocalDateTime fecha) { this.fecha = fecha; }
    public byte[] getDatos() { return datos; }
    public void setDatos(byte[] datos) { this.datos = datos; }
}