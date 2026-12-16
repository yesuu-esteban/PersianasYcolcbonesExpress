package Colcones_Persinas.proyecto_express.repository;

import Colcones_Persinas.proyecto_express.modelo.CitaCotizacion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

/** Citas de cotización del calendario de Fabián. */
public interface CitaCotizacionRepository extends JpaRepository<CitaCotizacion, Integer> {

    List<CitaCotizacion> findByFechaBetweenOrderByFechaAscHoraAsc(LocalDate desde, LocalDate hasta);

    List<CitaCotizacion> findByFechaOrderByHoraAsc(LocalDate fecha);

    Optional<CitaCotizacion> findByFechaAndHora(LocalDate fecha, LocalTime hora);
}