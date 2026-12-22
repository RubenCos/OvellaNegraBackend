package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.ProveedorDto;
import com.costasruben.ovellanegra.entities.Proveedor;
import com.costasruben.ovellanegra.repository.InventarioRepository;
import com.costasruben.ovellanegra.repository.ProveedorRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ProveedorService {

    private final ProveedorRepository proveedores;
    private final InventarioRepository inventario;

    public ProveedorService(ProveedorRepository proveedores, InventarioRepository inventario) {
        this.proveedores = proveedores;
        this.inventario = inventario;
    }

    @Transactional(readOnly = true)
    public List<ProveedorDto> listar() {
        return proveedores.findAllByOrderByNombreAsc().stream().map(ProveedorService::dto).toList();
    }

    @Transactional
    public ProveedorDto crear(ProveedorDto dto) {
        return guardar(new Proveedor(), dto);
    }

    @Transactional
    public ProveedorDto modificar(Long id, ProveedorDto dto) {
        return guardar(proveedor(id), dto);
    }

    /** Sus ingredientes se quedan sin proveedor; no se borran. */
    @Transactional
    public void borrar(Long id) {
        Proveedor p = proveedor(id);
        inventario.findByProveedorId(id).forEach(i -> i.setProveedorId(null));
        proveedores.delete(p);
    }

    private ProveedorDto guardar(Proveedor p, ProveedorDto dto) {
        p.cambiar(dto.nombre().trim(), limpio(dto.contacto()), limpio(dto.telefono()), limpio(dto.correo()), limpio(dto.notas()));
        return dto(proveedores.save(p));
    }

    private Proveedor proveedor(Long id) {
        return proveedores.findById(id).orElseThrow(() -> new EntityNotFoundException("Proveedor no encontrado: " + id));
    }

    private static String limpio(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ProveedorDto dto(Proveedor p) {
        return new ProveedorDto(p.getId(), p.getNombre(), p.getContacto(), p.getTelefono(), p.getCorreo(), p.getNotas());
    }
}
