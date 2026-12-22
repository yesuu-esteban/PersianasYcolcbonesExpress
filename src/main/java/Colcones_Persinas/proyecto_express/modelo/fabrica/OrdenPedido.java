package Colcones_Persinas.proyecto_express.modelo.fabrica;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Locale;

/**
 * Datos de la ORDEN DE PEDIDO completa (lo que no es de un producto sino de todo el pedido):
 * teléfono del cliente, si se vendió a precio mayorista y el descuento.
 *
 * Su id ES el número de la orden (Pedido.ordenId = id del primer producto); no se genera solo.
 * Los pedidos viejos no tienen esta fila: sin descuento y a precio normal.
 */
@Entity
@Table(name = "orden_pedido")
@Getter @Setter @NoArgsConstructor
public class OrdenPedido {

    public static final String DESCUENTO_PORCENTAJE = "PORCENTAJE";
    public static final String DESCUENTO_VALOR = "VALOR";

    /** Número de la orden (el mismo Pedido.ordenId). */
    @Id
    private Integer id;

    private String telefono;

    /** true = los precios del pedido salieron de la lista de precios mayoristas. */
    @Column(name = "precio_mayorista")
    private Boolean mayorista = false;

    /** "PORCENTAJE" (ej: 10 = 10 %) o "VALOR" (pesos). Vacío = sin descuento. */
    @Column(name = "descuento_tipo")
    private String descuentoTipo;

    @Column(name = "descuento_valor")
    private Double descuentoValor;

    @Transient
    public boolean isEsMayorista() {
        return Boolean.TRUE.equals(mayorista);
    }

    @Transient
    public boolean isTieneDescuento() {
        return descuentoTipo != null && descuentoValor != null && descuentoValor > 0;
    }

    /** Cuánto se descuenta (en pesos) de ese subtotal. Nunca más que el subtotal. */
    public double descuentoSobre(double subtotal) {
        if (!isTieneDescuento() || subtotal <= 0) return 0.0;
        double d = DESCUENTO_PORCENTAJE.equals(descuentoTipo)
                ? subtotal * Math.min(descuentoValor, 100.0) / 100.0
                : descuentoValor;
        return Math.round(Math.min(d, subtotal));
    }

    /** "10 %" o "$50.000". */
    @Transient
    public String getTextoDescuento() {
        if (!isTieneDescuento()) return "";
        if (DESCUENTO_PORCENTAJE.equals(descuentoTipo)) {
            double v = descuentoValor;
            return (v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.of("es", "CO"), "%.1f", v)) + " %";
        }
        return "$" + String.format(Locale.of("es", "CO"), "%,.0f", descuentoValor);
    }
}