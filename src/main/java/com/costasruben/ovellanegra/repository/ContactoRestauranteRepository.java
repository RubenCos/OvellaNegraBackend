package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.ContactoRestaurante;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ContactoRestauranteRepository extends JpaRepository<ContactoRestaurante, Long> {
    List<ContactoRestaurante> findAllByOrderByNombreAsc();
}
