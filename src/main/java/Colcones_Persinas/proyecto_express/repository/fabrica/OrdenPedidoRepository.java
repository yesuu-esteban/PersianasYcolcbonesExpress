package Colcones_Persinas.proyecto_express.repository.fabrica;

import Colcones_Persinas.proyecto_express.modelo.fabrica.OrdenPedido;

import org.springframework.data.jpa.repository.JpaRepository;

/** Datos de cada orden de pedido (teléfono, precio mayorista, descuento). El id es el número de la orden. */
public interface OrdenPedidoRepository extends JpaRepository<OrdenPedido, Integer> {
}