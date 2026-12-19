package Colcones_Persinas.proyecto_express.repository.chat;

import Colcones_Persinas.proyecto_express.modelo.chat.MensajeAlmacen;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MensajeAlmacenRepository extends JpaRepository<MensajeAlmacen, Long> {

    List<MensajeAlmacen> findTop200ByOrderByIdDesc();

    Optional<MensajeAlmacen> findTopByOrderByIdDesc();

    boolean existsByTipoAndFechaAgenda(String tipo, LocalDate fechaAgenda);

    List<MensajeAlmacen> findByTipoAndTareaId(String tipo, Integer tareaId);

    List<MensajeAlmacen> findByTipoAndTareaIdAndEvento(String tipo, Integer tareaId, String evento);

    @Query("select count(m) from MensajeAlmacen m where m.id > :desde "
         + "and (m.autorUsuario is null or lower(m.autorUsuario) <> lower(:usuario))")
    long contarNuevosParaUsuario(@Param("desde") long desde, @Param("usuario") String usuario);
}