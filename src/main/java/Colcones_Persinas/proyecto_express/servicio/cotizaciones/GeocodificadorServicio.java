package Colcones_Persinas.proyecto_express.servicio.cotizaciones;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Busca las coordenadas de una dirección de Colombia para poner el punto en el mapa.
 *
 * Usa el buscador gratuito de OpenStreetMap (Nominatim), sin clave. Prueba de lo más
 * exacto a lo más general y se queda con lo primero que encuentre:
 *   1. la dirección completa con el barrio/ciudad,
 *   2. la calle o carrera principal en esa ciudad,
 *   3. el barrio (lo que va después de la palabra "barrio") en esa ciudad,
 *   4. solo la ciudad.
 * Así, aunque no encuentre la casa exacta (pasa mucho con "Mz P Casa 14"), el punto
 * queda lo más cerca posible y se dice qué tan exacto es.
 * Si no hay internet o el buscador no responde, no pasa nada: se usa la dirección escrita.
 */
@Service
public class GeocodificadorServicio {

    /** Resultado: coordenadas y qué tan exacto es ("la dirección", "el barrio Recreo"…). */
    public static class Punto {
        public final double latitud;
        public final double longitud;
        public final String precision;
        public Punto(double latitud, double longitud, String precision) {
            this.latitud = latitud; this.longitud = longitud; this.precision = precision;
        }
    }

    private static final String URL = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&countrycodes=co&accept-language=es&q=";
    private static final String AGENTE = "PCExpress-Cotizaciones/1.0 (https://persianasycortinasexpress.com)";

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final ObjectMapper json = new ObjectMapper();
    private long ultimaConsulta = 0;

    public Optional<Punto> buscar(String direccion, String barrioCiudad) {
        Map<String, String> intentos = intentos(direccion, barrioCiudad);
        for (Map.Entry<String, String> e : intentos.entrySet()) {
            Optional<double[]> r = consultar(e.getKey());
            if (r.isPresent()) return Optional.of(new Punto(r.get()[0], r.get()[1], e.getValue()));
        }
        return Optional.empty();
    }

    /** Las búsquedas que se prueban, en orden (texto → cómo se dice qué tan exacta es). */
    static Map<String, String> intentos(String direccion, String barrioCiudad) {
        String dir = limpiar(direccion);
        String ciudad = limpiar(barrioCiudad);
        String sufijo = (ciudad.isEmpty() ? "" : ", " + ciudad) + ", Colombia";
        Map<String, String> lista = new LinkedHashMap<>();

        if (!dir.isEmpty()) lista.put(dir + sufijo, "la dirección");

        String via = viaPrincipal(dir);
        if (via != null) lista.putIfAbsent(via + sufijo, "la " + via);

        String barrio = barrioDe(dir);
        if (barrio != null) lista.putIfAbsent(barrio + sufijo, "el barrio " + barrio);

        // La dirección sin manzana/casa/apto (por si el resto sí existe en el mapa)
        String sinCasa = dir.replaceAll("(?i)\\b(mz|manzana|casa|cs|apto|apartamento|ap|torre|int|interior|lote|lt|bloque)\\b\\.?\\s*[\\w-]*", "")
                .replaceAll("\\s{2,}", " ").replaceAll("^[ ,]+|[ ,]+$", "").trim();
        if (!sinCasa.isEmpty() && !sinCasa.equalsIgnoreCase(dir)) lista.putIfAbsent(sinCasa + sufijo, "la zona de " + sinCasa);

        if (!ciudad.isEmpty()) lista.putIfAbsent(ciudad + ", Colombia", "la ciudad (" + ciudad + ")");
        return lista;
    }

    /** "Cra 7 # 12-30" → "Carrera 7 12-30"; quita "No.", "#" y espacios de más. */
    static String limpiar(String s) {
        if (s == null) return "";
        String t = s.trim()
                .replace("#", " ")
                .replaceAll("(?i)\\bn[oº°]\\.?\\s*(?=\\d)", " ")
                .replaceAll("(?i)\\b(cra|kra|kr|cr|carr)\\.?\\s*(?=\\d)", "Carrera ")
                .replaceAll("(?i)\\b(cll|cl|clle)\\.?\\s*(?=\\d)", "Calle ")
                .replaceAll("(?i)\\b(av|avda)\\.?\\s+", "Avenida ")
                .replaceAll("(?i)\\b(dg|diag)\\.?\\s*(?=\\d)", "Diagonal ")
                .replaceAll("(?i)\\b(tv|tr|transv)\\.?\\s*(?=\\d)", "Transversal ")
                .replaceAll("\\s{2,}", " ");
        return t.trim();
    }

    private static final Pattern VIA = Pattern.compile(
            "(?i)\\b(Calle|Carrera|Avenida|Diagonal|Transversal|Autopista)\\s+(\\d+\\s*[A-Za-z]?(?:\\s*bis)?)\\b");

    /** "Calle 15 14-20" → "Calle 15". */
    static String viaPrincipal(String dir) {
        Matcher m = VIA.matcher(dir);
        if (!m.find()) return null;
        String tipo = m.group(1).substring(0, 1).toUpperCase(Locale.ROOT) + m.group(1).substring(1).toLowerCase(Locale.ROOT);
        return tipo + " " + m.group(2).replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    private static final Pattern BARRIO = Pattern.compile(
            "(?i)\\b(?:barrio|br|b/|urbanizaci[oó]n|urb|conjunto|conj)\\.?\\s+(.+?)(?=\\s+(?:mz|manzana|casa|cs|apto|torre|lote|bloque|calle|carrera|#)\\b|,|$)");

    /** "barrio recreo mz p casa 14" → "Recreo". */
    static String barrioDe(String dir) {
        Matcher m = BARRIO.matcher(dir);
        if (!m.find()) return null;
        String b = m.group(1).trim();
        if (b.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (String p : b.split("\\s+")) {
            if (p.isEmpty()) continue;
            sb.append(sb.length() > 0 ? " " : "").append(Character.toUpperCase(p.charAt(0))).append(p.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    /** Una consulta a Nominatim (respetando 1 por segundo). */
    private synchronized Optional<double[]> consultar(String texto) {
        try {
            long espera = 1100 - (System.currentTimeMillis() - ultimaConsulta);
            if (espera > 0) Thread.sleep(espera);
            ultimaConsulta = System.currentTimeMillis();

            HttpRequest req = HttpRequest.newBuilder(URI.create(URL + URLEncoder.encode(texto, StandardCharsets.UTF_8)))
                    .timeout(Duration.ofSeconds(6))
                    .header("User-Agent", AGENTE)
                    .header("Accept", "application/json")
                    .GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) return Optional.empty();
            JsonNode arr = json.readTree(resp.body());
            if (!arr.isArray() || arr.isEmpty()) return Optional.empty();
            JsonNode r = arr.get(0);
            double lat = Double.parseDouble(r.path("lat").asText());
            double lon = Double.parseDouble(r.path("lon").asText());
            return Optional.of(new double[]{lat, lon});
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            System.err.println("[Mapa cotizaciones] No se pudo buscar \"" + texto + "\": " + e.getMessage());
            return Optional.empty();
        }
    }
}