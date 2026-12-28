package Colcones_Persinas.proyecto_express.modelo.chat;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Un mensaje del chat de ALMACÉN (va en su propia tabla, aparte del chat de cotizaciones).
 *
 *  - TEXTO:  lo que escribe un integrante.
 *  - AGENDA: lo publica el programa a las 7 pm: "Programado para mañana".
 *            Las tareas NO se copian: se leen del calendario cada vez que se muestra,
 *            así si las borran, cancelan, cambian o agregan, el bloque queda al día y en orden.
 *  - AVISO:  algo que pasó en el calendario (programada, reprogramada, terminada).
 *            Va unido a la tarea: si la borran o cancelan, sus avisos se quitan.
 */
@Entity
@Table(name = "chat_almacen_mensaje")
@Getter @Setter @NoArgsConstructor
public class MensajeAlmacen {

    public static final String TEXTO = "TEXTO";
    public static final String AGENDA = "AGENDA";
    public static final String AVISO = "AVISO";

    /** Qué tipo de aviso es (para reemplazarlo cuando cambia). */
    public static final String EVENTO_PROGRAMADA = "PROGRAMADA";
    public static final String EVENTO_TERMINADA = "TERMINADA";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 20, nullable = false)
    private String tipo = TEXTO;

    @Column(name = "autor_usuario", length = 100)
    private String autorUsuario;

    @Column(name = "autor_nombre", length = 150)
    private String autorNombre;

    @Column(length = 2000)
    private String texto;

    @Column(name = "fecha_hora")
    private LocalDateTime fechaHora;

    /** AVISO: la tarea del calendario de la que habla. */
    @Column(name = "tarea_id")
    private Integer tareaId;

    /** AVISO: PROGRAMADA o TERMINADA. */
    @Column(length = 20)
    private String evento;

    /** TEXTO con foto o video: el adjunto (tabla "adjunto") y si es "imagen" o "video". */
    @Column(name = "adjunto_id")
    private Long adjuntoId;

    @Column(name = "adjunto_tipo", length = 10)
    private String adjuntoTipo;

    /** AGENDA: el día de las tareas. */
    @Column(name = "fecha_agenda")
    private LocalDate fechaAgenda;
}