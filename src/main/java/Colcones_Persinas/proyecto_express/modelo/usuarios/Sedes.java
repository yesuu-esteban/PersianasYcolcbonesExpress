package Colcones_Persinas.proyecto_express.modelo.usuarios;

import java.util.List;
import java.util.Locale;

/**
 * Las SEDES de la empresa. Cada usuario pertenece a una sede y (cuando esté todo separado)
 * solo ve lo de su sede. El SUPER USUARIO ve todas.
 *
 * Hoy solo existe ARMENIA (el almacén, la fábrica y la tienda virtual que se han usado siempre).
 *
 * ⚠ Para agregar una sede nueva (ej. Medellín) NO basta con ponerla aquí: primero hay que separar
 *   los pedidos, cotizaciones, instalaciones, chats y contabilidad por sede. Si se agrega antes,
 *   sus usuarios verían lo de Armenia.
 */
public final class Sedes {

    public static final String ARMENIA = "ARMENIA";

    /** Las sedes que se pueden escoger al crear un usuario (en orden). */
    public static final List<String> LISTA = List.of(ARMENIA);

    private Sedes() {}

    /** La sede escrita bien; si viene vacía o no existe, ARMENIA. */
    public static String normal(String sede) {
        if (sede == null) return ARMENIA;
        String s = sede.trim().toUpperCase(Locale.ROOT);
        return LISTA.contains(s) ? s : ARMENIA;
    }

    public static boolean existe(String sede) {
        return sede != null && LISTA.contains(sede.trim().toUpperCase(Locale.ROOT));
    }

    /** "ARMENIA" → "Armenia". */
    public static String nombre(String sede) {
        String s = normal(sede);
        switch (s) {
            case ARMENIA: return "Armenia";
            default: return s.substring(0, 1) + s.substring(1).toLowerCase(Locale.ROOT);
        }
    }
}