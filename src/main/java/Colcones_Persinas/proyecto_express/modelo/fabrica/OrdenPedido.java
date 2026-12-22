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

    /** Lo que se cobra por los insumos adicionales de la orden (suma de cantidad × precio). */
    @Column(name = "total_extras")
    private Double totalExtras;

    /**
     * Precio con que se cobró cada insumo adicional, para volver a mostrarlo al editar.
     * Formato: "INS:12=5000;LIB:silicona=3000" (INS = insumo del catálogo por id, LIB = escrito a mano).
     */
    @Column(name = "precios_extras", length = 2000)
    private String preciosExtras;

    /** Total de los insumos adicionales (0 si no hay). */
    @Transient
    public double getValorExtras() {
        return totalExtras != null ? totalExtras : 0.0;
    }

    /** Clave de un insumo adicional para guardar su precio. */
    public static String claveExtra(Integer insumoId, String nombreLibre) {
        if (insumoId != null) return "INS:" + insumoId;
        String n = nombreLibre != null ? nombreLibre.trim().toLowerCase(Locale.ROOT) : "";
        return "LIB:" + n.replace(";", ",").replace("=", "-");
    }

    /** El precio con que se cobró ese insumo adicional (null si no se guardó). */
    public Double precioExtra(Integer insumoId, String nombreLibre) {
        if (preciosExtras == null || preciosExtras.isBlank()) return null;
        String clave = claveExtra(insumoId, nombreLibre);
        for (String parte : preciosExtras.split(";")) {
            int igual = parte.lastIndexOf('=');
            if (igual > 0 && parte.substring(0, igual).equals(clave)) {
                try { return Double.parseDouble(parte.substring(igual + 1)); } catch (NumberFormatException e) { return null; }
            }
        }
        return null;
    }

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