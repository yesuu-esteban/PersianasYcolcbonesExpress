package Colcones_Persinas.proyecto_express.modelo.chat;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Un mensaje del chat de cotizaciones.
 *
 *  - TEXTO:  lo que escribe un integrante.
 *  - AGENDA: lo publica el programa a la medianoche ("Cotizaciones del día").
 *            Las citas NO se copian: se leen del calendario cada vez que se muestra,
 *            así si borran, cambian o agregan una cita el bloque queda al día y en orden.
 *  - AVISO:  cita de último momento o cambio de hora en un día que ya se publicó
 *            (va unido a la cita: si la borran, el aviso también se borra).
 */
@Entity
@Table(name = "chat_mensaje")
@Getter @Setter @NoArgsConstructor
public class MensajeChat {

    public static final String TEXTO = "TEXTO";
    public static final String AGENDA = "AGENDA";
    public static final String AVISO = "AVISO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 20, nullable = false)
    private String tipo = TEXTO;

    /** Usuario que lo escribió (vacío en los del programa). */
    @Column(name = "autor_usuario", length = 100)
    private String autorUsuario;

    @Column(name = "autor_nombre", length = 150)
    private String autorNombre;

    @Column(length = 2000)
    private String texto;

    @Column(name = "fecha_hora")
    private LocalDateTime fechaHora;

    /** AVISO: la cita de la que habla. */
    @Column(name = "cita_id")
    private Integer citaId;

    /** TEXTO con foto o video: el adjunto (tabla "adjunto") y si es "imagen" o "video". */
    @Column(name = "adjunto_id")
    private Long adjuntoId;

    @Column(name = "adjunto_tipo", length = 10)
    private String adjuntoTipo;

    /** AGENDA: el día de las citas. */
    @Column(name = "fecha_agenda")
    private LocalDate fechaAgenda;
}