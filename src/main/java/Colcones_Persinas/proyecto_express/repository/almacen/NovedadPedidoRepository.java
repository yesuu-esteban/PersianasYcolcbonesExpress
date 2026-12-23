package Colcones_Persinas.proyecto_express.repository.almacen;

import Colcones_Persinas.proyecto_express.modelo.almacen.NovedadPedido;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface NovedadPedidoRepository extends JpaRepository<NovedadPedido, Long> {

    /** Las novedades de varios pedidos, la más nueva primero. */
    List<NovedadPedido> findByPedidoIdInOrderByIdDesc(Collection<Integer> pedidoIds);
}