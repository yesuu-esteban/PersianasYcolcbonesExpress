package Colcones_Persinas.proyecto_express.repository.chat;

import Colcones_Persinas.proyecto_express.modelo.chat.MensajeChat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MensajeChatRepository extends JpaRepository<MensajeChat, Long> {

    /** Los últimos 200 (del más nuevo al más viejo). */
    List<MensajeChat> findTop200ByOrderByIdDesc();

    Optional<MensajeChat> findTopByOrderByIdDesc();

    boolean existsByTipoAndFechaAgenda(String tipo, LocalDate fechaAgenda);

    List<MensajeChat> findByTipoAndCitaId(String tipo, Integer citaId);

    /** Mensajes nuevos que no escribió este usuario (para el número de "sin leer"). */
    @Query("select count(m) from MensajeChat m where m.id > :desde "
         + "and (m.autorUsuario is null or lower(m.autorUsuario) <> lower(:usuario))")
    long contarNuevosParaUsuario(@Param("desde") long desde, @Param("usuario") String usuario);
}