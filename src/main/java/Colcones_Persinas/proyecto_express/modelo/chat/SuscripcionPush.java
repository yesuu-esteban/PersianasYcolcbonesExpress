package Colcones_Persinas.proyecto_express.modelo.chat;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Un celular o computador que aceptó recibir notificaciones del chat.
 * Lo crea el navegador al tocar "🔔 Activar notificaciones" (no tiene contraseñas).
 */
@Entity
@Table(name = "chat_suscripcion_push")
@Getter @Setter @NoArgsConstructor
public class SuscripcionPush {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 100, nullable = false)
    private String username;

    /** Dirección a donde se manda la notificación (la da Google, Apple o Mozilla). */
    @Column(length = 1000, nullable = false, unique = true)
    private String endpoint;

    @Column(length = 200, nullable = false)
    private String p256dh;

    @Column(length = 100, nullable = false)
    private String auth;

    @Column(length = 300)
    private String navegador;

    @Column(name = "fecha_creacion")
    private LocalDateTime fechaCreacion;
}