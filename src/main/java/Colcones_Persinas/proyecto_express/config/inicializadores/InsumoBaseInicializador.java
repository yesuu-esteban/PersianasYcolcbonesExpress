package Colcones_Persinas.proyecto_express.config.inicializadores;

import Colcones_Persinas.proyecto_express.modelo.fabrica.Insumo;
import Colcones_Persinas.proyecto_express.repository.fabrica.InsumoRepository;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class InsumoBaseInicializador implements CommandLineRunner {

    private final InsumoRepository insumoRepository;

    public InsumoBaseInicializador(InsumoRepository insumoRepository) {
        this.insumoRepository = insumoRepository;
    }

    // NOTA: los insumos propios del blackout (Perfil Plano y Tapa Perfil por color,
    // Cadenilla de Enrollable Blanca/Negra, Terminal R16, Mecanismo R8 A) los
    // crea / renombra InsumoControlesInicializador. Aquí ya NO se crean "Pesa",
    // "Terminal", "Tapa Perfil" ni "Control R8 A", para que no vuelvan a aparecer repetidos después de cambiarles
    // el nombre o de borrarlos.

    @Override
    public void run(String... args) {
        crearSiNoExiste("Tubo R16",              true,  "Tubo recomendado para pedidos livianos. Se carga por barras con medida.");
        crearSiNoExiste("Tubo R24",              true,  "Tubo recomendado para pedidos pesados o con cabezal. Se carga por barras con medida.");
        crearSiNoExiste("Tubo R8",    true,  "Tubo pequeño. Se carga por barras con medida.");
        crearSiNoExiste("Control R16",           false, "Control para pedidos con ancho > 1.50 m. Se maneja por unidad.");
        crearSiNoExiste("Paquete de Control R24", false, "Combo completo para pedidos con Control R24: incluye el control, terminal, acoples y soportes (más grandes) en un solo paquete físico. Se descuenta 1 unidad por pedido, en vez de descontar cada pieza por separado.");
        crearSiNoExiste("Acople",                false, "Acople: 2 por pedido SOLO cuando el tubo es R24 y el control va suelto (Control R16 o R8 B). El Paquete de Control R24 ya los trae. Se maneja por unidad.");
        crearSiNoExiste("Control R8 B",          false, "Control para pedidos con ancho <= 1.50 m. Se maneja por unidad.");
        crearSiNoExiste("Soporte",               false, "Soporte de instalación. Se usan 2 en todo pedido de fabricación que NO use Control R24 (ese ya trae sus propios soportes, más grandes, dentro del Paquete).");
        crearSiNoExiste("Tornillo",              false, "Tornillo normal: 2 por persiana; con cabezal 12 (ya no se usa Tornillo Perforante).");
        crearSiNoExiste("Cabezal",               true,  "Cabezal de la persiana. Por medida: el ancho menos 0.5 cm. Solo en pedidos CON cabezal.");
        crearSiNoExiste("Tapa Cabezal",          false, "Tapa de cabezal. Se usan 2 únicamente en pedidos CON cabezal.");
        crearSiNoExiste("Soporte de Unión Intermedio", false, "Soporte de unión intermedio: se descuentan los que se pidan en el pedido (0 o más).");
        crearSiNoExiste("Pitillo",               true,  "Pitillo de la pesa (perfil plano). Por medida: el ancho de corte de la tela.");
        crearSiNoExiste("Conector",              false, "Conector de la cadenilla: 1 por persiana; 2 si el control es R16 o R24 (sin tope).");

        // ── Riel de Onda Serena ──────────────────────────────────────────
        crearSiNoExiste("Polea",                 false, "Polea del riel de onda serena. Obligatoria (2 por pedido) cuando el riel lleva polea.");
        crearSiNoExiste("Crusador",              false, "Terminal/control de la polea del riel de onda serena (antes 'Terminal Control Polea'). Obligatorio cuando el riel lleva polea: 1 normalmente, 2 si abre \"Hacia los extremos\".");
        crearSiNoExiste("Tapa Riel",             false, "Tapa de riel de onda serena. Obligatoria (2 por pedido) cuando el riel NO lleva polea.");
        // Antes se llamaban "Riel Onda Serena" y "Cuerda Onda Serena": se les cambia el nombre (conservan stock y piezas)
        migrarNombreInsumo("Riel Onda Serena", "Riel");
        migrarNombreInsumo("Cuerda Onda Serena", "Cordón");
        crearSiNoExiste("Riel",                  true,  "Riel de onda serena. Por medida: el ancho menos 7.5 cm.");
        crearSiNoExiste("Cordón",                true,  "Cordón del riel de onda serena (con polea). Por medida: el doble del riel + 4 m.");
        crearSiNoExiste("Roachina",              true,  "Riel de pines del riel de onda serena (antes 'Riel de Pines'). Por medida, obligatoria siempre.");
        crearSiNoExiste("Riata",                 true,  "Riata del riel de onda serena. Por medida, se corta al mismo ancho que el riel. Obligatoria SIEMPRE, con o sin polea.");

        crearSiNoExiste("Soporte Riel", false, "Soporte de instalación del riel de onda serena. Cantidad variable según el ancho del pedido.");

        // ── Bastones de riel: piezas FIJAS por unidad (NO se cortan ni se
        // miden). Cada uno tiene una longitud fija de fábrica, y esa medida ES
        // el nombre del insumo. El jefe elige manualmente cuál usar; el
        // sistema descuenta 1 unidad completa del tipo elegido normalmente,
        // o 2 si el riel abre "Hacia los extremos". Se usan cuando el riel
        // NO lleva polea. ──
        crearSiNoExiste("Bastón 0.80", false, "Bastón fijo de 0.80 m del riel de onda serena. Se descuenta como unidad completa, no se corta.");
        crearSiNoExiste("Bastón 1.20", false, "Bastón fijo de 1.20 m del riel de onda serena. Se descuenta como unidad completa, no se corta.");
        crearSiNoExiste("Bastón 1.50", false, "Bastón fijo de 1.50 m del riel de onda serena. Se descuenta como unidad completa, no se corta.");

        // ── FIX de migración: renombra los insumos viejos "Bastón Tipo A/B/C" a
        // los nombres nuevos por medida ("Bastón 0.80" etc.) si ya existían en
        // la base de datos, conservando su stock actual. También corrige a
        // tieneMedida = false si por error habían quedado como por medida. ──
        migrarNombreInsumo("Bastón Tipo A", "Bastón 0.80");
        migrarNombreInsumo("Bastón Tipo B", "Bastón 1.20");
        migrarNombreInsumo("Bastón Tipo C", "Bastón 1.50");
        corregirBastonAPorUnidad("Bastón 0.80");
        corregirBastonAPorUnidad("Bastón 1.20");
        corregirBastonAPorUnidad("Bastón 1.50");

        // ── FIX de migración: renombra el insumo viejo "Tapa" a "Tapa Cabezal"
        // si ya existía en la base de datos, conservando su stock actual. ──
        migrarNombreInsumo("Tapa", "Tapa Cabezal");

        // ── FIX: "Tope Pesa" se fusiona con "Tapa Perfil" (eran el mismo
        // accesorio físico). Si "Tope Pesa" existía con stock, ese stock se
        // suma al de "Tapa Perfil" para no perder inventario físico real, y
        // luego se elimina el insumo "Tope Pesa". ──
        fusionarTopePesaConTapaPerfil();
    }

    private void fusionarTopePesaConTapaPerfil() {
        Optional<Insumo> topePesaOpt = insumoRepository.findByNombreIgnoreCase("Tope Pesa");
        if (topePesaOpt.isEmpty()) return;

        Insumo topePesa = topePesaOpt.get();
        Optional<Insumo> tapaPerfilOpt = insumoRepository.findByNombreIgnoreCase("Tapa Perfil Blanco");
        if (tapaPerfilOpt.isEmpty()) tapaPerfilOpt = insumoRepository.findByNombreIgnoreCase("Tapa Perfil");

        if (tapaPerfilOpt.isPresent()) {
            Insumo tapaPerfil = tapaPerfilOpt.get();
            int stockTope = topePesa.getStockUnidades() != null ? topePesa.getStockUnidades() : 0;
            int stockTapa = tapaPerfil.getStockUnidades() != null ? tapaPerfil.getStockUnidades() : 0;
            tapaPerfil.setStockUnidades(stockTope + stockTapa);
            insumoRepository.save(tapaPerfil);
            System.out.println("[InsumoBaseInicializador] Fusionado \"Tope Pesa\" (stock " + stockTope
                    + ") dentro de \"Tapa Perfil\" (stock ahora: " + (stockTope + stockTapa) + "). Eliminando \"Tope Pesa\".");
        }
        insumoRepository.delete(topePesa);
    }

    private void migrarNombreInsumo(String nombreViejo, String nombreNuevo) {
        Optional<Insumo> viejo = insumoRepository.findByNombreIgnoreCase(nombreViejo);
        if (viejo.isPresent() && insumoRepository.findByNombreIgnoreCase(nombreNuevo).isEmpty()) {
            Insumo insumo = viejo.get();
            insumo.setNombre(nombreNuevo);
            insumoRepository.save(insumo);
            System.out.println("[InsumoBaseInicializador] Renombrado \"" + nombreViejo + "\" a \"" + nombreNuevo + "\".");
        }
    }

    private void corregirBastonAPorUnidad(String nombre) {
        Optional<Insumo> existente = insumoRepository.findByNombreIgnoreCase(nombre);
        if (existente.isPresent()) {
            Insumo insumo = existente.get();
            if (Boolean.TRUE.equals(insumo.getTieneMedida())) {
                insumo.setTieneMedida(false);
                if (insumo.getStockUnidades() == null) {
                    insumo.setStockUnidades(0);
                }
                insumoRepository.save(insumo);
                System.out.println("[InsumoBaseInicializador] Corregido \"" + nombre
                        + "\": ahora es por UNIDAD. Revisa /inventario/insumo/" + insumo.getId()
                        + "/cargar para cargarle stock si hace falta.");
            }
        }
    }

    private void crearSiNoExiste(String nombre, boolean tieneMedida, String descripcion) {
        if (insumoRepository.findByNombreIgnoreCase(nombre).isEmpty()) {
            Insumo insumo = new Insumo();
            insumo.setNombre(nombre);
            insumo.setTieneMedida(tieneMedida);
            insumo.setDescripcion(descripcion);
            insumo.setStockUnidades(0);
            insumoRepository.save(insumo);
        }
    }
}