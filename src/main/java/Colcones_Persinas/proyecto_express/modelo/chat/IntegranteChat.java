package Colcones_Persinas.proyecto_express.modelo.chat;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** Quién está en el chat de cotizaciones (como los integrantes de un grupo de WhatsApp). */
@Entity
@Table(name = "chat_integrante")
@Getter @Setter @NoArgsConstructor
public class IntegranteChat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Usuario con que inicia sesión (en minúscula). */
    @Column(length = 100, nullable = false, unique = true)
    private String username;

    @Column(name = "agregado_por", length = 100)
    private String agregadoPor;

    @Column(name = "fecha_agregado")
    private LocalDateTime fechaAgregado;

    /** Último mensaje que vio (para el número de "sin leer"). */
    @Column(name = "ultimo_leido_id")
    private Long ultimoLeidoId;

    /**
     * true = administrador del grupo: agrega y quita gente, borra mensajes de otros y
     * nombra o quita administradores. Vacío/false = usuario normal (escribe y borra solo lo suyo).
     */
    @Column(name = "administrador")
    private Boolean administrador;
}