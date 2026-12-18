package Colcones_Persinas.proyecto_express.modelo.chat;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Las llaves con que el programa firma las notificaciones (VAPID).
 * El programa las crea solo la primera vez y las guarda aquí: no hay que poner nada en Railway.
 * Si se borran, los celulares tendrían que volver a tocar "Activar notificaciones".
 */
@Entity
@Table(name = "chat_clave_push")
@Getter @Setter @NoArgsConstructor
public class ClavePush {

    @Id
    private Integer id;

    /** Llave pública (se le da al navegador). */
    @Column(name = "clave_publica", length = 200, nullable = false)
    private String clavePublica;

    /** Llave privada (PKCS8 en base64). Nunca sale del servidor. */
    @Column(name = "clave_privada", length = 500, nullable = false)
    private String clavePrivada;
}