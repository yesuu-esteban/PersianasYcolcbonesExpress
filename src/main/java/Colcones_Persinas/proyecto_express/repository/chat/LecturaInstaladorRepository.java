package Colcones_Persinas.proyecto_express.repository.chat;

import Colcones_Persinas.proyecto_express.modelo.chat.LecturaInstalador;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface LecturaInstaladorRepository extends JpaRepository<LecturaInstalador, Long> {

    Optional<LecturaInstalador> findByUsernameIgnoreCase(String username);
}