package Colcones_Persinas.proyecto_express.modelo.chat;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "chat_instaladores_lectura")
@Getter @Setter @NoArgsConstructor
public class LecturaInstalador {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 100, nullable = false, unique = true)
    private String username;

    @Column(name = "ultimo_leido_id")
    private Long ultimoLeidoId;
}