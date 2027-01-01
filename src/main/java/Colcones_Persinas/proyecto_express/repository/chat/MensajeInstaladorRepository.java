package Colcones_Persinas.proyecto_express.repository.chat;

import Colcones_Persinas.proyecto_express.modelo.chat.MensajeInstalador;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MensajeInstaladorRepository extends JpaRepository<MensajeInstalador, Long> {

    List<MensajeInstalador> findTop300ByOrderByIdDesc();

    List<MensajeInstalador> findByIdGreaterThanOrderByIdAsc(Long id);

    Optional<MensajeInstalador> findTopByOrderByIdDesc();

    boolean existsByTipoAndFechaAgenda(String tipo, LocalDate fechaAgenda);

    List<MensajeInstalador> findByTipoAndTareaId(String tipo, Integer tareaId);

    List<MensajeInstalador> findByTipoAndTareaIdAndEvento(String tipo, Integer tareaId, String evento);
}