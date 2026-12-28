package Colcones_Persinas.proyecto_express.repository.adjuntos;

import Colcones_Persinas.proyecto_express.modelo.adjuntos.Adjunto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/** Fotos y videos. Las listas traen solo los datos (Info), sin el archivo, para que sean rápidas. */
public interface AdjuntoRepository extends JpaRepository<Adjunto, Long> {

    /** Lo que se muestra en una galería (sin el archivo). */
    interface Info {
        Long getId();
        String getTipoRef();
        Integer getReferenciaId();
        String getNombre();
        String getContentType();
        Long getTamano();
        String getNota();
        String getSubidoPor();
        LocalDateTime getFecha();
    }

    interface Conteo {
        Integer getReferenciaId();
        Long getCantidad();
    }

    List<Info> findByTipoRefAndReferenciaIdOrderByIdAsc(String tipoRef, Integer referenciaId);

    @Query("select a.referenciaId as referenciaId, count(a) as cantidad from Adjunto a "
            + "where a.tipoRef = :tipo and a.referenciaId in :ids group by a.referenciaId")
    List<Conteo> contarPor(@Param("tipo") String tipo, @Param("ids") Collection<Integer> ids);
}