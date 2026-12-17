package Colcones_Persinas.proyecto_express.config.inicializadores;

import Colcones_Persinas.proyecto_express.modelo.fabrica.Insumo;
import Colcones_Persinas.proyecto_express.repository.fabrica.InsumoRepository;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Deja listos en el inventario los insumos que usa la persiana BLACKOUT.
 *
 * Cambios de nombre (conservan su stock y sus piezas):
 *  - "Cuerda"          → "Cadenilla de Enrollable Blanca"
 *  - "Cadenilla Negra" → "Cadenilla de Enrollable Negra"
 *  - "Terminal"        → "Terminal R16"
 *  - "Pesa"            → "Perfil Plano Blanco"
 *  - "Tapa Perfil"     → "Tapa Perfil Blanco"
 *  - "Tope Control"    → "Tope de Cadenilla"
 *
 * Se crean con stock 0 si no existen:
 *  - "Mecanismo R8 A" (por unidad; trae control R8 A y su terminal)
 *  - "Perfil Plano Ivory", "Perfil Plano Gris" (por medida)
 *  - "Tapa Perfil Ivory", "Tapa Perfil Gris" (por unidad)
 *
 * Si el nombre nuevo ya existe, no se toca nada. Los insumos que ya no se usan
 * (Control R16 Gris/Negro, Terminal Gris/Negro, Cabezal, Conector…) NO se borran
 * solos: se borran desde Inventario si ya no se necesitan.
 */
@Component
public class InsumoControlesInicializador implements CommandLineRunner {

    private final InsumoRepository insumoRepository;

    public InsumoControlesInicializador(InsumoRepository insumoRepository) {
        this.insumoRepository = insumoRepository;
    }

    @Override
    public void run(String... args) {
        renombrarOCrear("Cuerda", "Cadenilla de Enrollable Blanca", true,
                "Cadenilla de enrollable blanca (blackout). Por medida: 3 m o 4 m según el alto.");
        renombrarOCrear("Cadenilla Negra", "Cadenilla de Enrollable Negra", true,
                "Cadenilla de enrollable negra (blackout). Por medida: 3 m o 4 m según el alto.");
        renombrarOCrear("Terminal", "Terminal R16", false,
                "Terminal R16: va con Control R16 o Control R8 B (1 por persiana).");
        renombrarOCrear("Pesa", "Perfil Plano Blanco", true,
                "Perfil plano blanco (antes 'Pesa'). Por medida: el largo de la tubería.");
        renombrarOCrear("Tapa Perfil", "Tapa Perfil Blanco", false,
                "Tapa del perfil plano blanco: 2 por persiana.");
        renombrarOCrear("Tope Control", "Tope de Cadenilla", false,
                "Tope de la cadenilla: 1 por persiana. Con Control R16 o R24 no se usa (van 2 conectores).");

        renombrarOCrear(null, "Cadenilla de Enrollable Gris", true,
                "Cadenilla de enrollable gris (blackout). Por medida: el alto más la mitad.");
        renombrarOCrear(null, "Cadenilla de Enrollable Ivory", true,
                "Cadenilla de enrollable ivory (blackout). Por medida: el alto más la mitad.");

        renombrarOCrear(null, "Mecanismo R8 A", false,
                "Mecanismo R8 A: trae el control R8 A y su terminal. Solo con tubo R8.");
        renombrarOCrear(null, "Perfil Plano Ivory", true, "Perfil plano ivory. Por medida: el largo de la tubería.");
        renombrarOCrear(null, "Perfil Plano Gris", true, "Perfil plano gris. Por medida: el largo de la tubería.");
        renombrarOCrear(null, "Tapa Perfil Ivory", false, "Tapa del perfil plano ivory: 2 por persiana.");
        renombrarOCrear(null, "Tapa Perfil Gris", false, "Tapa del perfil plano gris: 2 por persiana.");
    }

    private void renombrarOCrear(String nombreViejo, String nombreNuevo, boolean porMedida, String descripcion) {
        if (insumoRepository.findByNombreIgnoreCase(nombreNuevo).isPresent()) return;

        if (nombreViejo != null) {
            Optional<Insumo> viejo = insumoRepository.findByNombreIgnoreCase(nombreViejo);
            if (viejo.isPresent()) {
                Insumo insumo = viejo.get();
                insumo.setNombre(nombreNuevo);
                insumo.setDescripcion(descripcion);
                insumoRepository.save(insumo);
                System.out.println("[Insumos blackout] \"" + nombreViejo + "\" ahora se llama \"" + nombreNuevo + "\" (conserva su stock).");
                return;
            }
        }

        Insumo insumo = new Insumo();
        insumo.setNombre(nombreNuevo);
        insumo.setTieneMedida(porMedida);
        insumo.setDescripcion(descripcion);
        insumo.setStockUnidades(0);
        insumoRepository.save(insumo);
        System.out.println("[Insumos blackout] Creado \"" + nombreNuevo + "\" con stock 0. Cárgale stock en Inventario.");
    }
}