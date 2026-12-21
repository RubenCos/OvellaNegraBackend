# Lecciones

## Git: nada de ramas ni pull requests
- **Error:** abrí la PR #3 (1.0.3) en una rama y luego propuse fusionarla, aunque el usuario ya había dicho que no quería PRs.
- **Regla:** en los repos de OvellaNegra se hace commit en la rama principal (`master` en el backend, `main` en el frontend) y se sube directamente con `git push`, sea cual sea el tamaño del cambio. Sin ramas de feature ni PRs. Solo se hace commit o push cuando el usuario lo pide.
- **Antes de hacer commit:** comprobar `git status -sb`. Hay que estar en la rama principal y al día con `origin`.
