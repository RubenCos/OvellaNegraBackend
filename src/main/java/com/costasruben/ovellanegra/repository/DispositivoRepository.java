package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.Dispositivo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DispositivoRepository extends JpaRepository<Dispositivo, Long> {
    boolean existsBySerie(String serie);
    boolean existsByTipoAndActivoTrue(com.costasruben.ovellanegra.enums.TipoDispositivo tipo);
    List<Dispositivo> findAllByOrderByFechaAltaAsc();
}
