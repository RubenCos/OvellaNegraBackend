package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.MenuPlato;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface MenuPlatoRepository extends JpaRepository<MenuPlato, Long> {

    @Query("SELECT mp FROM MenuPlato mp JOIN FETCH mp.plato WHERE mp.menu.id = :menuId ORDER BY mp.id")
    List<MenuPlato> delMenu(Long menuId);

    @Query("SELECT mp FROM MenuPlato mp JOIN FETCH mp.menu JOIN FETCH mp.plato ORDER BY mp.id")
    List<MenuPlato> todos();

    void deleteByMenuId(Long menuId);

    Optional<MenuPlato> findFirstByPlatoId(Long platoId);
}
