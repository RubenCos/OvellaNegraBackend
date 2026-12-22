# Lecciones

## Git: nada de ramas ni pull requests
- **Error:** abrí la PR #3 (1.0.3) en una rama y luego propuse fusionarla, aunque el usuario ya había dicho que no quería PRs.
- **Regla:** en los repos de OvellaNegra se hace commit en la rama principal (`master` en el backend, `main` en el frontend) y se sube directamente con `git push`, sea cual sea el tamaño del cambio. Sin ramas de feature ni PRs. Solo se hace commit o push cuando el usuario lo pide.
- **Antes de hacer commit:** comprobar `git status -sb`. Hay que estar en la rama principal y al día con `origin`.

## Tests en paralelo: solo un proceso con la base de datos
- **Error:** lancé en dos procesos tests que arrancan la aplicación entera. Uno hacía `alter table tickets` al arrancar mientras el otro cobraba, y MySQL cortó el cobro con un «Deadlock» que parecía un fallo del código.
- **Regla:** los `@SpringBootTest` van todos en el mismo proceso; en paralelo, solo los que no tocan la base de datos.
- **Antes de dar por malo un 500 en un test:** buscar en el registro qué otro proceso trabajaba en ese segundo.
