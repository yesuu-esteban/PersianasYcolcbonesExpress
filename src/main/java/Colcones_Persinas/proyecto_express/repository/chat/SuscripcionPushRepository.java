package Colcones_Persinas.proyecto_express.repository.chat;

import Colcones_Persinas.proyecto_express.modelo.chat.SuscripcionPush;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SuscripcionPushRepository extends JpaRepository<SuscripcionPush, Long> {

    Optional<SuscripcionPush> findByEndpoint(String endpoint);

    List<SuscripcionPush> findByUsernameIgnoreCase(String username);
}