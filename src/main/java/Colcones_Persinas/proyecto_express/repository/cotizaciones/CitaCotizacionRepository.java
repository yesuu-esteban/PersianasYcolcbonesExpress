package Colcones_Persinas.proyecto_express.repository.cotizaciones;

import Colcones_Persinas.proyecto_express.modelo.cotizaciones.CitaCotizacion;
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

    /** Lista de cotizaciones: la más reciente primero. */
    List<CitaCotizacion> findAllByOrderByFechaDescHoraDesc();

    /** Vendidas que todavía no tienen pedido en el almacén (estado = "VENDIDA" y sin pedido). */
    List<CitaCotizacion> findByEstadoAndPedidoIdIsNullOrderByFechaAscHoraAsc(String estado);
}