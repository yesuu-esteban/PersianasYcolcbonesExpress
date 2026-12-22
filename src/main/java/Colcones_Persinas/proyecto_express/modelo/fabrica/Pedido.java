package Colcones_Persinas.proyecto_express.modelo.fabrica;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Entity
@Table(name = "pedido")
@Getter @Setter @NoArgsConstructor
public class Pedido {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;

    private String nombreDecorador = "";
    private String nombreClienteFinal = "";
    private String descripcion = "";

    private int cantidad = 1;
    private double altura = 0.0;
    private double ancho = 0.0;

    private String medidaCuerda = "0 metros";
    private String estado = "Pendiente";
    private String tipoControl = "";
    private String ladoControl = "";
    private String colorTelaDeseado = "";
    private String tuboRecomendado = "";
    private String rolloParaCortar = "";

    @Column(name = "tipo", nullable = false, columnDefinition = "VARCHAR(255) DEFAULT 'FABRICACION'")
    private String tipo = "FABRICACION";

    @Column(name = "usa_cabezal", nullable = false)
    private Boolean usaCabezal = false;

    @Column(nullable = false)
    private Boolean ensamblado = false;

    @Column(name = "despachado", nullable = false, columnDefinition = "BOOLEAN DEFAULT false")
    private Boolean despachado = false;

    @Column(name = "usa_pitillo_pesa", nullable = false)
    private Boolean usaPitilloPesa = true;

    @Column(name = "usa_conector_tope", nullable = false)
    private Boolean usaConectorTope = true;

    @Column(name = "usa_polea", nullable = false, columnDefinition = "BOOLEAN DEFAULT false")
    private Boolean usaPolea = false;

    @Column(name = "tubo_manual_elegido")
    private String tuboManualElegido;

    /**
     * Control escogido a mano por el jefe ("Control R16", "Control R8 A",
     * "Control R8 B", "Control R24"…). Si está vacío, el control se escoge
     * solo según la medida, como siempre.
     */
    @Column(name = "control_manual_elegido")
    private String controlManualElegido;

    /** Solo aplica a Riel de Onda Serena sin polea: cuál de los bastones fijos elegido eligió el jefe. */
    @Column(name = "baston_elegido")
    private String bastonElegido;

    /**
     * Solo aplica a Riel de Onda Serena: hacia qué lado abre.
     * Valores: "Izquierda", "Derecha" o "Hacia los extremos".
     */
    @Column(name = "lado_apertura")
    private String ladoApertura;

    /**
     * Valor del m² con que se vendió esta persiana. Se guarda al crearla (sale de
     * "Precios de venta"), así si después se cambia el estándar los pedidos viejos
     * conservan su precio. null = pedido viejo: se usa el valor de siempre.
     */
    @Column(name = "precio_venta_m2")
    private Double precioVentaM2;

    /**
     * Solo riel de onda serena: valor por metro de ancho con que se vendió (sale de
     * "Precios de venta" → Riel con polea / con bastón). Se guarda al crearlo para que
     * los pedidos viejos conserven su precio si después se cambia el estándar.
     */
    @Column(name = "precio_riel_metro")
    private Double precioRielMetro;

    /**
     * Orden a la que pertenece: todos los productos que se guardaron juntos en un solo pedido
     * (persianas, rieles y venta directa) llevan el mismo número, que es el id del primero.
     * Los pedidos viejos lo tienen vacío: cada uno es su propia orden.
     */
    @Column(name = "orden_id")
    private Integer ordenId;

    /** Solo venta directa: total vendido (suma de sus líneas con precio). */
    @Column(name = "total_venta")
    private Double totalVenta;

    /**
     * Color del perfil plano y de sus 2 tapas (siempre el mismo color):
     * "Blanco", "Ivory" o "Gris". Vacío o "auto" = el programa usa el primero que tenga material.
     */
    @Column(name = "color_perfil")
    private String colorPerfil;

    /** Color de la cadenilla de enrollable: "Blanca" o "Negra". Vacío o "auto" = la que tenga material. */
    @Column(name = "color_cadenilla")
    private String colorCadenilla;

    /** Blackout enrollado al contrario (la tela baja por delante). Solo es una indicación para el taller. */
    @Column(name = "enrollado_contrario")
    private Boolean enrolladoContrario = false;

    /** Cuántos "Soporte de Unión Intermedio" lleva (0 = ninguno). */
    @Column(name = "soportes_union_intermedio")
    private Integer soportesUnionIntermedio = 0;

    /** Colores que existen de perfil plano (y tapa perfil), en el orden en que se prueban en automático. */
    public static final String[] COLORES_PERFIL = {"Blanco", "Ivory", "Gris"};
    /** Colores que existen de cadenilla de enrollable, en el orden en que se prueban en automático. */
    public static final String[] COLORES_CADENILLA = {"Blanca", "Negra", "Gris", "Ivory"};

    /** "blanco" → "Blanco"; "auto", vacío o un color que no existe → null. */
    public static String normalizarColor(String valor, String[] colores) {
        if (valor == null) return null;
        String v = valor.trim();
        for (String c : colores) {
            if (c.equalsIgnoreCase(v)) return c;
        }
        return null;
    }

    @Column(name = "fecha_creacion")
    private LocalDateTime fechaCreacion;

    @Column(name = "fecha_actualizacion")
    private LocalDateTime fechaActualizacion;

    @PrePersist
    protected void alCrear() {
        LocalDateTime ahora = LocalDateTime.now();
        // Si el formulario ya trajo una fecha de inicio elegida manualmente
        // (fechaCreacion viene distinta de null), se respeta tal cual; si no
        // se especificó, se usa el momento actual como antes.
        if (this.fechaCreacion == null) {
            this.fechaCreacion = ahora;
        }
        this.fechaActualizacion = ahora;
        if (this.tipo == null || this.tipo.isBlank()) {
            this.tipo = "FABRICACION";
        }
    }

    @PreUpdate
    protected void alActualizar() {
        this.fechaActualizacion = LocalDateTime.now();
    }

    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    @Transient
    public String getFechaCreacionFormateada() {
        return this.fechaCreacion != null ? this.fechaCreacion.format(FORMATO_FECHA) : "";
    }

    @Transient
    public String getFechaActualizacionFormateada() {
        return this.fechaActualizacion != null ? this.fechaActualizacion.format(FORMATO_FECHA) : "";
    }

    /** Número de la orden (si es un pedido viejo sin orden, su propio id). */
    @Transient
    public int getOrdenClave() {
        return ordenId != null ? ordenId : id;
    }

    @Transient
    public boolean isVentaDirecta() {
        return "VENTA_DIRECTA".equalsIgnoreCase(this.tipo);
    }

    @Transient
    public boolean isRielOndaSerena() {
        return "RIEL_ONDA_SERENA".equalsIgnoreCase(this.tipo);
    }

    @Transient
    public double getCorteTelaAncho() {
        double descuento = Boolean.TRUE.equals(usaCabezal) ? 0.035 : 0.03;
        return Math.round((this.ancho - descuento) * 1000.0) / 1000.0;
    }

    @Transient
    public double getCorteTelaAlto() {
        return Math.round((this.altura + 0.20) * 1000.0) / 1000.0;
    }

    @Transient
    public double getCorteTuberia() {
        double descuento = Boolean.TRUE.equals(usaCabezal) ? 0.03 : 0.025;
        return Math.round((this.ancho - descuento) * 1000.0) / 1000.0;
    }

    @Transient
    public double getMedidaCabezal() {
        return Math.round((this.ancho - 0.005) * 1000.0) / 1000.0;
    }

    /** Cadenilla: el alto que se ingresa más la mitad de ese alto (alto × 1.5). */
    @Transient
    public double getMetrosCuerda() {
        return Math.round(this.altura * 1.5 * 1000.0) / 1000.0;
    }

    @Transient
    public String getTipoSistema() {
        return Boolean.TRUE.equals(this.usaCabezal) ? "CON CABEZAL" : "SIN CABEZAL";
    }

    @Transient
    public String getRolloTela() {
        double ladoMenor = Math.min(this.ancho, this.altura);
        if (ladoMenor <= 1.83) {
            return "Rollo 1.83m";
        } else if (ladoMenor <= 2.50) {
            return "Rollo 2.50m";
        } else {
            return "Rollo 3.00m";
        }
    }

    @Transient
    public double getCortePitilloPesa() {
        return getCorteTelaAncho();
    }

    /**
     * Cadenilla: lleva 1 "Conector" + 1 "Tope de Cadenilla".
     * Con Control R16 o Control R24 (paquete) no lleva tope: lleva 2 conectores.
     */
    @Transient
    public int getCantidadConectores() {
        return usaDosConectoresCadenilla() ? 2 : 1;
    }

    @Transient
    public int getCantidadTopes() {
        return usaDosConectoresCadenilla() ? 0 : 1;
    }

    /** Control R16 o Control R24 (paquete): la cadenilla va con 2 conectores y sin tope. */
    @Transient
    public boolean usaDosConectoresCadenilla() {
        String c = this.tipoControl != null ? this.tipoControl.trim() : "";
        return c.toLowerCase().startsWith("control r16") || isUsaPaqueteControlR24();
    }

    /**
     * Acoples: SOLO cuando el tubo es R24 y el control va suelto (Control R16 o
     * Control R8 B): 2 acoples. Con el Paquete de Control R24 no se descuentan
     * porque ya vienen adentro. Con tubo R8 o R16 no llevan acoples.
     */
    @Transient
    public int getCantidadAcoples() {
        if (isUsaPaqueteControlR24()) return 0;
        return "R24".equalsIgnoreCase(this.tuboRecomendado) ? 2 : 0;
    }

    /**
     * Terminal R16: 1 con Control R16 o Control R8 B. El Mecanismo R8 A ya trae su
     * terminal adentro y el Paquete de Control R24 también, así que ahí es 0.
     */
    @Transient
    public int getCantidadTerminal() {
        if (isUsaMecanismoR8A() || isUsaPaqueteControlR24()) return 0;
        return 1;
    }

    /** Tubo R8: va con el "Mecanismo R8 A" (control R8 A + su terminal, en un solo ítem). */
    @Transient
    public boolean isUsaMecanismoR8A() {
        return "Mecanismo R8 A".equalsIgnoreCase(this.tipoControl != null ? this.tipoControl.trim() : "");
    }

    @Transient
    public int getCantidadTapas() {
        return Boolean.TRUE.equals(usaCabezal) ? 2 : 0;
    }

    @Transient
    public int getCantidadSoportes() {
        return 2;
    }

    /** Soportes de unión intermedio que se descuentan (nunca negativo). */
    @Transient
    public int getCantidadSoportesUnion() {
        return soportesUnionIntermedio != null && soportesUnionIntermedio > 0 ? soportesUnionIntermedio : 0;
    }

    @Transient
    public boolean isAlContrario() {
        return Boolean.TRUE.equals(enrolladoContrario);
    }

    /**
     * Tapa Perfil (antes había también un ítem separado llamado "Tope Pesa",
     * que se fusionó aquí: eran el mismo accesorio físico, así que ahora solo
     * existe UN ítem — "Tapa Perfil" — con 2 unidades, obligatorio en TODO
     * pedido de fabricación, con o sin cabezal.
     */
    @Transient
    public int getCantidadTapasPerfil() {
        return 2;
    }

    /**
     * Tornillos normales: 2 (soportes). Con cabezal, 12: los 8 de siempre más los 4
     * que antes eran "Tornillo Perforante" (ahora se usan tornillos normales).
     */
    @Transient
    public int getCantidadTornillos() {
        return Boolean.TRUE.equals(usaCabezal) ? 12 : 2;
    }

    /** Ya no se usan: ahora son tornillos normales. Se deja en 0 por los pedidos viejos. */
    @Transient
    public int getCantidadTornillosPerforantes() {
        return 0;
    }

    /** Terminal que se descuenta con el control suelto. */
    @Transient
    public String getNombreTerminal() {
        return "Terminal R16";
    }

    /** Color del perfil escogido en el pedido ("Blanco", "Ivory", "Gris") o null si es automático. */
    @Transient
    public String getColorPerfilElegido() {
        return normalizarColor(this.colorPerfil, COLORES_PERFIL);
    }

    /** Color de la cadenilla escogido en el pedido ("Blanca", "Negra") o null si es automático. */
    @Transient
    public String getColorCadenillaElegido() {
        return normalizarColor(this.colorCadenilla, COLORES_CADENILLA);
    }

    /**
     * Color del perfil plano que va con el color de la TELA (lo que se usa en automático):
     * Blanco → Blanco · Gris → Gris · Fawn, Vainilla (y tonos crema) → Ivory.
     * Si la tela es de otro color devuelve null.
     */
    @Transient
    public String getColorPerfilSegunTela() {
        String t = this.colorTelaDeseado != null ? this.colorTelaDeseado.trim().toLowerCase() : "";
        if (t.startsWith("blanc")) return "Blanco";
        if (t.startsWith("gris")) return "Gris";
        if (t.startsWith("fawn") || t.startsWith("vainilla") || t.startsWith("ivory")
                || t.startsWith("beige") || t.startsWith("crema") || t.startsWith("arena")) return "Ivory";
        return null;
    }

    /** "Blanco" → "Blanca" (la cadenilla se nombra en femenino); Gris e Ivory quedan igual. */
    public static String colorCadenillaDePerfil(String colorPerfil) {
        if (colorPerfil == null) return null;
        if ("Blanco".equalsIgnoreCase(colorPerfil)) return "Blanca";
        return normalizarColor(colorPerfil, COLORES_CADENILLA);
    }

    /** Color de perfil que se va a usar: el escogido a mano o, si es automático, el de la tela. */
    @Transient
    public String getColorPerfilFinal() {
        String c = getColorPerfilElegido();
        return c != null ? c : getColorPerfilSegunTela();
    }

    /** Color de cadenilla que se va a usar: el escogido a mano o, si es automático, el mismo del perfil. */
    @Transient
    public String getColorCadenillaFinal() {
        String c = getColorCadenillaElegido();
        return c != null ? c : colorCadenillaDePerfil(getColorPerfilFinal());
    }

    /** Para mostrar: "Perfil plano Blanco" o "Perfil plano (color automático)". */
    @Transient
    public String getTextoPerfil() {
        String c = getColorPerfilFinal();
        return c != null ? "Perfil plano " + c : "Perfil plano (color automático)";
    }

    /** Para mostrar: "Cadenilla Blanca" o "Cadenilla (color automático)". */
    @Transient
    public String getTextoCadenilla() {
        String c = getColorCadenillaFinal();
        return c != null ? "Cadenilla " + c : "Cadenilla (color automático)";
    }

    /**
     * Cuando el pedido usa Control R24, el control, terminal, acoples y
     * soportes ya NO se descuentan por separado del inventario: todo eso
     * viene físicamente empacado junto en un solo ítem, "Paquete de Control
     * R24", del que se descuenta 1 unidad. Este helper le indica a
     * InventarioServicio y a CalculadoraCostoFabricacionServicio cuándo
     * tomar esa ruta especial en vez de la normal (Control + Acople +
     * Terminal + Soporte por separado).
     *
     * Nota: esto responde SOLO a lo que diga tipoControl en este momento,
     * sea cual sea el origen (la recomendación automática de
     * calcularFichaTecnica() o un cambio manual que haga el jefe al editar
     * el pedido). Si el jefe fuerza manualmente "Control R24" aunque el
     * tamaño automático no lo hubiera elegido, el sistema igual usa el
     * Paquete completo — y viceversa.
     */
    @Transient
    public boolean isUsaPaqueteControlR24() {
        return "Control R24".equals(this.tipoControl);
    }

    @Transient
    public double getAnchoComercialUsado() {
        double largo = getCorteTelaAlto();
        if (largo <= 1.83) return 1.83;
        if (largo <= 2.50) return 2.50;
        return 3.00;
    }

    @Transient
    public double getPrecioVenta() {
        if (isVentaDirecta()) return this.totalVenta != null ? this.totalVenta : 0.0;
        if (isRielOndaSerena()) {
            if (this.precioRielMetro == null || this.precioRielMetro <= 0) return 0.0;
            return Math.round(this.ancho * this.precioRielMetro);
        }

        double metrosCuadrados = this.ancho * this.altura;
        double anchoComercial = getAnchoComercialUsado();

        double valorPorM2;
        if (this.precioVentaM2 != null && this.precioVentaM2 > 0) {
            valorPorM2 = this.precioVentaM2;
        } else if (anchoComercial <= 1.83) {
            valorPorM2 = 51200.0;
        } else if (anchoComercial <= 2.50) {
            valorPorM2 = 53800.0;
        } else {
            valorPorM2 = 74250.0;
        }

        return Math.round(metrosCuadrados * valorPorM2);
    }

    // ─── CÁLCULOS TRANSIENT — RIEL DE ONDA SERENA ────────────────────────────

    @Transient
    public double getCorteRiel() {
        return Math.round((this.ancho - 0.075) * 1000.0) / 1000.0;
    }

    @Transient
    public double getCorteRielPines() {
        return getCorteRiel();
    }

    @Transient
    public double getMedidaRiata() {
        return getCorteRiel();
    }

    @Transient
    public double getCorteCuerdaOnda() {
        // Cuerda del riel de cuerda: el doble del ANCHO DEL RIEL (el corte del riel) + 4 metros
        return Math.round((getCorteRiel() * 2 + 4.0) * 1000.0) / 1000.0;
    }

    @Transient
    public int getCantidadPoleas() {
        return Boolean.TRUE.equals(this.usaPolea) ? 2 : 0;
    }

    /**
     * Crusador: obligatorio solo cuando el riel lleva polea.
     * Normalmente 1, pero si el riel abre "Hacia los extremos" se necesitan
     * 2 (uno en cada extremo).
     */
    @Transient
    public int getCantidadTerminalPolea() {
        if (!Boolean.TRUE.equals(this.usaPolea)) return 0;
        return "Hacia los extremos".equalsIgnoreCase(this.ladoApertura) ? 2 : 1;
    }

    @Transient
    public int getCantidadTapasRiel() {
        return Boolean.TRUE.equals(this.usaPolea) ? 0 : 2;
    }

    /**
     * Bastón: pieza fija por unidad (0.80 / 1.20 / 1.50 m según el elegido).
     * Solo aplica cuando el riel NO lleva polea. Normalmente 1 unidad
     * completa, pero si el riel abre "Hacia los extremos" se necesitan 2
     * unidades del mismo tipo elegido (una en cada extremo).
     */
    @Transient
    public int getCantidadBaston() {
        if (Boolean.TRUE.equals(this.usaPolea)) return 0;
        return "Hacia los extremos".equalsIgnoreCase(this.ladoApertura) ? 2 : 1;
    }

    /**
     * Tensor del riel: solo cuando el riel es de CUERDA (lleva polea). 1 unidad.
     * Con bastón no lleva tensor.
     */
    @Transient
    public int getCantidadTensorRiel() {
        return Boolean.TRUE.equals(this.usaPolea) ? 1 : 0;
    }

    /**
     * Frenos laterales del riel: los lleva siempre, sea de cuerda o de bastón.
     * 2 si abre "Hacia los extremos" (uno en cada extremo); si abre a un solo lado, 1.
     */
    @Transient
    public int getCantidadFrenosLaterales() {
        return "Hacia los extremos".equalsIgnoreCase(this.ladoApertura) ? 2 : 1;
    }

    @Transient
    public int getCantidadSoportesRiel() {
        int soportes;
        if (this.ancho >= 3.50) {
            soportes = 5;
        } else if (this.ancho >= 2.50) {
            soportes = 4;
        } else if (this.ancho >= 1.50) {
            soportes = 3;
        } else {
            soportes = 2;
        }
        return soportes;
    }

    // ─── LÓGICA DE NEGOCIO ──────────────────────────────────────────────────

    public void calcularFichaTecnica() {
        if (isVentaDirecta()) {
            return;
        }
        if (isRielOndaSerena()) {
            return;
        }

        // ── Tubo R24: se usa si CUALQUIERA de las dos medidas (ancho O
        // alto) supera 2.50m. ──
        // ── Control R24 (Paquete completo, con acoples/terminal/soportes
        // incluidos): solo se usa si AMBAS medidas superan 2.50m A LA VEZ.
        // Si solo una de las dos supera 2.50m, el tubo ya es R24 (por la
        // regla anterior) pero el control se queda en R16 — y como el tubo
        // R24 igual necesita refuerzo, se agregan 2 Acoples aparte (ver
        // getCantidadAcoples(), que ya revisa si tuboRecomendado es R24).
        // El cabezal no influye en ninguna de estas dos decisiones. ──
        boolean esTuboGrande = (this.ancho > 2.50 || this.altura > 2.50);
        boolean esPaqueteControlR24 = (this.ancho > 2.50 && this.altura > 2.50);

        if (this.tuboManualElegido != null && !this.tuboManualElegido.isBlank()
                && !"auto".equalsIgnoreCase(this.tuboManualElegido.trim())) {
            this.tuboRecomendado = this.tuboManualElegido.trim().toUpperCase();
        } else {
            this.tuboRecomendado = esTuboGrande ? "R24" : "R16";
        }

        // El control usa su PROPIA regla (esPaqueteControlR24), distinta a
        // la del tubo (esTuboGrande) — a propósito, porque un tubo R24
        // "suelto" (sin llegar al tamaño de Paquete) sigue usando Control
        // R16 + Acoples, no el Paquete completo. Si el tubo terminó siendo
        // R8 (elegido manualmente), el control va a Control R8 A sin
        // importar el tamaño.
        if ("R8".equalsIgnoreCase(this.tuboRecomendado)) {
            this.tipoControl = "Mecanismo R8 A";
        } else if (esPaqueteControlR24) {
            this.tipoControl = "Control R24";
        } else {
            this.tipoControl = (this.ancho > 1.50) ? "Control R16" : "Control R8 B";
        }

        // Si el jefe escogió el control a mano, ese manda sobre el automático.
        // (Si escoge "Control R24" se usa el Paquete completo; si escoge otro,
        // el control va suelto con su terminal, acoples y soportes.)
        // Reglas: con tubo R8 siempre va el Mecanismo R8 A; con R16 o R24 el control
        // escogido a mano solo puede ser Control R16, Control R8 B o el Paquete R24.
        if (this.controlManualElegido != null && !this.controlManualElegido.isBlank()
                && !"auto".equalsIgnoreCase(this.controlManualElegido.trim())
                && !"R8".equalsIgnoreCase(this.tuboRecomendado)
                && !this.controlManualElegido.trim().toLowerCase().startsWith("mecanismo")) {
            this.tipoControl = this.controlManualElegido.trim();
        }

        this.medidaCuerda = String.format(java.util.Locale.ROOT, "%.2f metros", getMetrosCuerda());

        this.rolloParaCortar = "Tela: " + getCorteTelaAncho() + " x " + getCorteTelaAlto()
                            + " | Tubo: " + getCorteTuberia()
                            + " | " + getRolloTela();
    }

    public void calcularEstadoGeneral() {
        if (isVentaDirecta()) {
            this.estado = "Vendido";
            return;
        }

        if (Boolean.TRUE.equals(despachado)) {
            this.estado = "Despachado";
        } else if (Boolean.TRUE.equals(ensamblado)) {
            this.estado = "Finalizado";
        } else {
            this.estado = "Pendiente";
        }
    }
}