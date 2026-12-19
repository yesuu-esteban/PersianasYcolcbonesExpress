package Colcones_Persinas.proyecto_express.modelo.chat;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** Quién está en el chat de ALMACÉN (aparte de los integrantes del chat de cotizaciones). */
@Entity
@Table(name = "chat_almacen_integrante")
@Getter @Setter @NoArgsConstructor
public class IntegranteAlmacen {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 100, nullable = false, unique = true)
    private String username;

    @Column(name = "agregado_por", length = 100)
    private String agregadoPor;

    @Column(name = "fecha_agregado")
    private LocalDateTime fechaAgregado;

    @Column(name = "ultimo_leido_id")
    private Long ultimoLeidoId;

    /**
     * true = administrador del grupo: agrega y quita gente, borra mensajes de otros y
     * nombra o quita administradores. Vacío/false = usuario normal (escribe y borra solo lo suyo).
     */
    @Column(name = "administrador")
    private Boolean administrador;
}