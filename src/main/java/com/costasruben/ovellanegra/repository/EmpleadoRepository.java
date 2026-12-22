package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.Empleado;
import com.costasruben.ovellanegra.enums.RolEmpleado;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EmpleadoRepository extends JpaRepository<Empleado, Long> {
    List<Empleado> findByActivoTrueOrderByNombreAsc();
    List<Empleado> findByActivoTrueAndRolOrderByNombreAsc(RolEmpleado rol);
    List<Empleado> findAllByOrderByNombreAsc();
}
