package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.OperacionIdempotente;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OperacionIdempotenteRepository extends JpaRepository<OperacionIdempotente, Long> {
    Optional<OperacionIdempotente> findByClave(String clave);
}
