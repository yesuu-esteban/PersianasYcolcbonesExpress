package Colcones_Persinas.proyecto_express.repository.chat;

import Colcones_Persinas.proyecto_express.modelo.chat.IntegranteAlmacen;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface IntegranteAlmacenRepository extends JpaRepository<IntegranteAlmacen, Long> {

    Optional<IntegranteAlmacen> findByUsernameIgnoreCase(String username);

    List<IntegranteAlmacen> findAllByOrderByUsernameAsc();
}