package Colcones_Persinas.proyecto_express.config;

import jakarta.servlet.MultipartConfigElement;
import org.springframework.boot.web.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

/**
 * Tamaño máximo de lo que se sube (fotos y videos de garantías, cotizaciones y chats).
 * Spring deja solo 1 MB por defecto: un video del celular no alcanzaba.
 * Las fotos se achican en el celular antes de subirlas (js/adjuntos/subir.js).
 */
@Configuration
public class SubidaArchivosConfig {

    /** Un archivo (un video) hasta 60 MB; todo lo que se sube de una vez, hasta 150 MB. */
    @Bean
    public MultipartConfigElement multipartConfigElement() {
        MultipartConfigFactory f = new MultipartConfigFactory();
        f.setMaxFileSize(DataSize.ofMegabytes(60));
        f.setMaxRequestSize(DataSize.ofMegabytes(150));
        return f.createMultipartConfig();
    }
}