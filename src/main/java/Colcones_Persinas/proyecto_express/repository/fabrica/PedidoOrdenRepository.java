package Colcones_Persinas.proyecto_express.repository.fabrica;

import Colcones_Persinas.proyecto_express.modelo.fabrica.Pedido;
import org.springframework.data.repository.Repository;

import java.util.List;

/**
 * Productos de una misma orden (persianas, rieles y venta directa que se guardaron juntos).
 * Va aparte de PedidoRepository para no tocar ese archivo; usa la misma tabla.
 */
public interface PedidoOrdenRepository extends Repository<Pedido, Integer> {

    List<Pedido> findByOrdenIdOrderByIdAsc(Integer ordenId);
}