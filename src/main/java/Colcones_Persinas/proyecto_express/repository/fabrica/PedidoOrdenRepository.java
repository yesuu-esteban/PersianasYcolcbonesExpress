package Colcones_Persinas.proyecto_express.repository.fabrica;

import Colcones_Persinas.proyecto_express.modelo.fabrica.Pedido;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/**
 * Productos de una misma orden (persianas, rieles y venta directa que se guardaron juntos).
 * Va aparte de PedidoRepository para no tocar ese archivo; usa la misma tabla.
 */
public interface PedidoOrdenRepository extends Repository<Pedido, Integer> {

    List<Pedido> findByOrdenIdOrderByIdAsc(Integer ordenId);

    /**
     * El número de pedido más alto que ya existe (sin contar los productos que se acaban de guardar).
     * Cada pedido tiene su número en ordenId; los pedidos viejos sin ordenId usan su propio id.
     */
    @Query("select max(coalesce(p.ordenId, p.id)) from Pedido p where p.id not in :nuevos")
    Integer maxNumeroPedidoSin(@Param("nuevos") Collection<Integer> nuevos);
}