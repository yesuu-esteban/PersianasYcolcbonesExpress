package Colcones_Persinas.proyecto_express.servicio.chat;

import Colcones_Persinas.proyecto_express.modelo.chat.ClavePush;
import Colcones_Persinas.proyecto_express.modelo.chat.SuscripcionPush;
import Colcones_Persinas.proyecto_express.repository.chat.ClavePushRepository;
import Colcones_Persinas.proyecto_express.repository.chat.SuscripcionPushRepository;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Notificaciones al celular ("Web Push"), como las de WhatsApp, sin pagar nada y sin librerías extra.
 *
 *  - Funciona con Chrome / Edge / Firefox en Android y computador, y en iPhone (iOS 16.4 o más)
 *    solo si la página se agregó a la pantalla de inicio.
 *  - Google, Apple o Mozilla entregan la notificación; el mensaje va cifrado (RFC 8291),
 *    ellos no pueden leerlo.
 *  - Las llaves para firmar (VAPID, RFC 8292) las crea el programa solo la primera vez y
 *    las guarda en la tabla chat_clave_push. No hay que poner nada en Railway.
 *  - Se envía en segundo plano: el que escribe en el chat no espera.
 */
@Service
public class WebPushServicio {

    private static final Logger log = LoggerFactory.getLogger(WebPushServicio.class);

    /** Contacto que se le da a Google/Apple en la firma (lo piden; no es secreto). */
    static final String CONTACTO = "https://persianasycortinasexpress.com";

    private static final int ID_CLAVE = 1;
    private static final SecureRandom AZAR = new SecureRandom();
    private static final Base64.Encoder B64URL = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64URL_LEER = Base64.getUrlDecoder();

    private final ClavePushRepository claveRepository;
    private final SuscripcionPushRepository suscripcionRepository;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ExecutorService envios = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "chat-notificaciones");
        t.setDaemon(true);
        return t;
    });

    private KeyPair llaves;
    private String clavePublica;

    public WebPushServicio(ClavePushRepository claveRepository, SuscripcionPushRepository suscripcionRepository) {
        this.claveRepository = claveRepository;
        this.suscripcionRepository = suscripcionRepository;
    }

    // ═══════════════════════════════════════════════════════════════
    // SUSCRIPCIONES
    // ═══════════════════════════════════════════════════════════════

    /** Llave pública que necesita el navegador para suscribirse. */
    public synchronized String clavePublica() {
        cargarLlaves();
        return clavePublica;
    }

    /** Guarda (o actualiza) el celular/computador que aceptó notificaciones. */
    public void suscribir(String usuario, String endpoint, String p256dh, String auth, String navegador) {
        if (vacio(usuario) || vacio(endpoint) || vacio(p256dh) || vacio(auth)) {
            throw new IllegalArgumentException("Suscripción incompleta");
        }
        if (!endpoint.startsWith("https://") || endpoint.length() > 1000) {
            throw new IllegalArgumentException("Dirección de notificación no válida");
        }
        // Que las llaves sean de verdad (si no, fallaría al enviar)
        if (decodificar(p256dh).length != 65 || decodificar(auth).length < 16) {
            throw new IllegalArgumentException("Llaves de la suscripción no válidas");
        }
        SuscripcionPush s = suscripcionRepository.findByEndpoint(endpoint).orElseGet(SuscripcionPush::new);
        if (s.getId() == null) s.setFechaCreacion(LocalDateTime.now());
        s.setUsername(usuario.trim().toLowerCase());
        s.setEndpoint(endpoint);
        s.setP256dh(p256dh);
        s.setAuth(auth);
        s.setNavegador(navegador != null && navegador.length() > 300 ? navegador.substring(0, 300) : navegador);
        suscripcionRepository.save(s);
    }

    public void quitar(String endpoint) {
        if (vacio(endpoint)) return;
        suscripcionRepository.findByEndpoint(endpoint).ifPresent(suscripcionRepository::delete);
    }

    public boolean tieneSuscripcion(String usuario) {
        return !suscripcionRepository.findByUsernameIgnoreCase(usuario).isEmpty();
    }

    // ═══════════════════════════════════════════════════════════════
    // ENVIAR
    // ═══════════════════════════════════════════════════════════════

    /**
     * Manda una notificación a todos los aparatos de esos usuarios (en segundo plano).
     *
     * @param silenciosa true = aparece sin sonido ni vibración (la agenda de la medianoche)
     */
    public void enviar(Collection<String> usuarios, String titulo, String cuerpo, String url, String etiqueta,
                       boolean silenciosa) {
        List<SuscripcionPush> destinos = new ArrayList<>();
        for (String u : usuarios) destinos.addAll(suscripcionRepository.findByUsernameIgnoreCase(u));
        if (destinos.isEmpty()) return;

        byte[] contenido;
        try {
            Map<String, Object> datos = new LinkedHashMap<>();
            datos.put("title", recortar(titulo, 100));
            datos.put("body", recortar(cuerpo, 400));
            datos.put("url", url);
            datos.put("tag", etiqueta);
            datos.put("silent", silenciosa);
            contenido = json.writeValueAsBytes(datos);
        } catch (Exception e) {
            log.warn("[Chat] No se pudo armar la notificación: {}", e.toString());
            return;
        }
        envios.submit(() -> {
            for (SuscripcionPush s : destinos) enviarUna(s, contenido, silenciosa);
        });
    }

    private void enviarUna(SuscripcionPush s, byte[] contenido, boolean silenciosa) {
        try {
            byte[] cuerpo = cifrar(contenido, decodificar(s.getP256dh()), decodificar(s.getAuth()));
            URI destino = URI.create(s.getEndpoint());
            String audiencia = destino.getScheme() + "://" + destino.getHost()
                    + (destino.getPort() > 0 ? ":" + destino.getPort() : "");
            HttpRequest pedido = HttpRequest.newBuilder(destino)
                    .timeout(Duration.ofSeconds(15))
                    .header("TTL", "86400")
                    .header("Urgency", silenciosa ? "normal" : "high")
                    .header("Content-Type", "application/octet-stream")
                    .header("Content-Encoding", "aes128gcm")
                    .header("Authorization", "vapid t=" + firmaVapid(audiencia) + ", k=" + clavePublica())
                    .POST(HttpRequest.BodyPublishers.ofByteArray(cuerpo))
                    .build();
            HttpResponse<String> r = http.send(pedido, HttpResponse.BodyHandlers.ofString());
            int code = r.statusCode();
            if (code == 404 || code == 410) {
                // El celular ya no la quiere (desinstaló, borró datos o quitó el permiso)
                suscripcionRepository.findByEndpoint(s.getEndpoint()).ifPresent(suscripcionRepository::delete);
            } else if (code >= 400) {
                log.warn("[Chat] Notificación rechazada ({}) para {}: {}", code, s.getUsername(),
                        recortar(r.body(), 200));
            }
        } catch (Exception e) {
            log.warn("[Chat] No se pudo enviar la notificación a {}: {}", s.getUsername(), e.toString());
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // LLAVES VAPID
    // ═══════════════════════════════════════════════════════════════

    private void cargarLlaves() {
        if (llaves != null) return;
        try {
            Optional<ClavePush> guardada = claveRepository.findById(ID_CLAVE);
            if (guardada.isPresent()) {
                byte[] pub = decodificar(guardada.get().getClavePublica());
                KeyFactory kf = KeyFactory.getInstance("EC");
                ECPrivateKey priv = (ECPrivateKey) kf.generatePrivate(
                        new PKCS8EncodedKeySpec(Base64.getDecoder().decode(guardada.get().getClavePrivada())));
                llaves = new KeyPair(publicaDesdeBytes(pub), priv);
                clavePublica = guardada.get().getClavePublica();
                return;
            }
            KeyPair nuevas = generarPar();
            ClavePush c = new ClavePush();
            c.setId(ID_CLAVE);
            c.setClavePublica(B64URL.encodeToString(bytesDePublica((ECPublicKey) nuevas.getPublic())));
            c.setClavePrivada(Base64.getEncoder().encodeToString(nuevas.getPrivate().getEncoded()));
            claveRepository.save(c);
            llaves = nuevas;
            clavePublica = c.getClavePublica();
            log.info("[Chat] Se crearon las llaves de notificaciones.");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudieron preparar las llaves de notificación", e);
        }
    }

    /** JWT firmado (ES256) que le dice a Google/Apple que la notificación viene de este programa. */
    String firmaVapid(String audiencia) throws GeneralSecurityException {
        cargarLlavesSincronizado();
        long vence = System.currentTimeMillis() / 1000 + 12 * 3600;
        String cabecera = B64URL.encodeToString("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));
        String datos = B64URL.encodeToString(("{\"aud\":\"" + audiencia + "\",\"exp\":" + vence
                + ",\"sub\":\"" + CONTACTO + "\"}").getBytes(StandardCharsets.UTF_8));
        String aFirmar = cabecera + "." + datos;
        Signature firma = Signature.getInstance("SHA256withECDSAinP1363Format");
        firma.initSign(llaves.getPrivate());
        firma.update(aFirmar.getBytes(StandardCharsets.US_ASCII));
        return aFirmar + "." + B64URL.encodeToString(firma.sign());
    }

    private synchronized void cargarLlavesSincronizado() { cargarLlaves(); }

    // ═══════════════════════════════════════════════════════════════
    // CIFRADO (RFC 8291, "aes128gcm")
    // ═══════════════════════════════════════════════════════════════

    byte[] cifrar(byte[] contenido, byte[] publicaNavegador, byte[] secretoAuth) throws GeneralSecurityException {
        byte[] sal = new byte[16];
        AZAR.nextBytes(sal);
        return cifrar(contenido, publicaNavegador, secretoAuth, generarPar(), sal);
    }

    static byte[] cifrar(byte[] contenido, byte[] publicaNavegador, byte[] secretoAuth,
                         KeyPair parServidor, byte[] sal) throws GeneralSecurityException {
        ECPublicKey llaveNavegador = publicaDesdeBytes(publicaNavegador);
        KeyAgreement acuerdo = KeyAgreement.getInstance("ECDH");
        acuerdo.init(parServidor.getPrivate());
        acuerdo.doPhase(llaveNavegador, true);
        byte[] secretoEcdh = acuerdo.generateSecret();

        byte[] publicaServidor = bytesDePublica((ECPublicKey) parServidor.getPublic());

        byte[] prkLlave = hmac(secretoAuth, secretoEcdh);
        byte[] infoLlave = unir("WebPush: info\0".getBytes(StandardCharsets.US_ASCII),
                publicaNavegador, publicaServidor, new byte[]{1});
        byte[] ikm = hmac(prkLlave, infoLlave);

        byte[] prk = hmac(sal, ikm);
        byte[] cek = Arrays.copyOf(hmac(prk, unir("Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII),
                new byte[]{1})), 16);
        byte[] nonce = Arrays.copyOf(hmac(prk, unir("Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII),
                new byte[]{1})), 12);

        Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
        byte[] cifrado = aes.doFinal(unir(contenido, new byte[]{2}));   // 0x02 = último (y único) bloque

        ByteBuffer cabecera = ByteBuffer.allocate(16 + 4 + 1 + publicaServidor.length);
        cabecera.put(sal).putInt(4096).put((byte) publicaServidor.length).put(publicaServidor);
        return unir(cabecera.array(), cifrado);
    }

    // ── utilidades de llaves ────────────────────────────────────────

    static KeyPair generarPar() throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"), AZAR);
        return g.generateKeyPair();
    }

    /** Llave pública en el formato del navegador: 0x04 + X (32) + Y (32). */
    static byte[] bytesDePublica(ECPublicKey k) {
        byte[] r = new byte[65];
        r[0] = 4;
        copiar32(k.getW().getAffineX(), r, 1);
        copiar32(k.getW().getAffineY(), r, 33);
        return r;
    }

    static ECPublicKey publicaDesdeBytes(byte[] b) throws GeneralSecurityException {
        if (b.length != 65 || b[0] != 4) throw new GeneralSecurityException("Llave pública no válida");
        AlgorithmParameters p = AlgorithmParameters.getInstance("EC");
        p.init(new ECGenParameterSpec("secp256r1"));
        ECParameterSpec curva = p.getParameterSpec(ECParameterSpec.class);
        ECPoint punto = new ECPoint(new BigInteger(1, Arrays.copyOfRange(b, 1, 33)),
                new BigInteger(1, Arrays.copyOfRange(b, 33, 65)));
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(punto, curva));
    }

    private static void copiar32(BigInteger n, byte[] destino, int desde) {
        byte[] b = n.toByteArray();
        int largo = Math.min(b.length, 32);
        System.arraycopy(b, b.length - largo, destino, desde + 32 - largo, largo);
    }

    private static byte[] hmac(byte[] llave, byte[] datos) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(llave, "HmacSHA256"));
        return mac.doFinal(datos);
    }

    private static byte[] unir(byte[]... partes) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : partes) o.writeBytes(p);
        return o.toByteArray();
    }

    static byte[] decodificar(String b64) {
        String s = b64.trim().replace('+', '-').replace('/', '_');
        while (s.endsWith("=")) s = s.substring(0, s.length() - 1);
        return B64URL_LEER.decode(s);
    }

    private static boolean vacio(String s) { return s == null || s.isBlank(); }

    private static String recortar(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}