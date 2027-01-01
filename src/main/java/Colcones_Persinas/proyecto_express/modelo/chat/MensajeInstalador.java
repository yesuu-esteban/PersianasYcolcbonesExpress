package Colcones_Persinas.proyecto_express.modelo.chat;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Un mensaje del chat de INSTALADORES (tabla propia, aparte de los chats de almacén y cotizaciones).
 *
 *  - TEXTO:  lo que escribe alguien (con foto o video si tiene adjunto).
 *            · Si lo escribe la OFICINA: lo ven todos los instaladores, o solo los de "para".
 *            · Si lo escribe un INSTALADOR: lo ven él y la oficina (los demás instaladores no).
 *  - AGENDA: a las 7 pm, "Programado para mañana". Cada instalador ve SOLO sus trabajos.
 *  - AVISO:  algo que pasó en el calendario (nueva, reprogramada, terminada). Lo ven la oficina
 *            y los instaladores de esa tarea.
 */
@Entity
@Table(name = "chat_instaladores_mensaje")
@Getter @Setter @NoArgsConstructor
public class MensajeInstalador {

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

    /** TEXTO de la oficina para algunos instaladores: sus usuarios separados por coma. Vacío = para todos. */
    @Column(length = 500)
    private String para;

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