<div align="center">

# MankeList

<img src="src/main/resources/assets/mankelist/icon.png" alt="MankeList icon" width="220">

**Lista de materiales compartida para proyectos comunitarios: HUD en vivo, checks por chat, claims, control de stock y un board de Discord que se actualiza solo. Un solo jar.**

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21%20%2F%2026.4.1-brightgreen?logo=minecraft)](https://www.minecraft.net/)
[![Fabric](https://img.shields.io/badge/Loader-Fabric-blue)](https://fabricmc.net/)
[![Requires Fabric API](https://img.shields.io/badge/Requiere-Fabric%20API-blue)](https://modrinth.com/mod/fabric-api)
[![Environment](https://img.shields.io/badge/Entorno-Server%20%2B%20cliente%20opcional-orange)](#instalación)
[![License](https://img.shields.io/badge/Licencia-MIT-yellow.svg)](LICENSE)

[English](README.md) | Español

</div>

Una lista de materiales compartida para proyectos grandes de la comunidad, para que todos vean
qué falta, quién está farmeando qué y cuánto llevan.

<div align="center">
<img src="docs/img/demo.gif" alt="Check de un material y claim de otro, en vivo en el HUD" width="820">
</div>

- Un menú para todos: escribe `/ml`, elige qué farmear y di cuánto. Sin el mod sale igual, en el
  chat y con botones.
- Importa la lista directo de un `.litematic` en el server con `/ml import`.
- Cualquiera marca un material terminado, y el server lo anuncia.
- Claims: `/ml claim obsidian` avisa a todos que estás con eso, `/ml take 5sb obsidian` deja el
  resto libre para los demás.
- Lo que falta como materia prima, y cuánto de la obra ya está en pie, por zona.
- Stocking areas: marcás el cuarto de cofres y lo guardado cuenta como progreso (shulkers incluidos).
- El aviso de Manke (si te apuntás con `/ml follow`): un mensaje privado clickeable cuando tu
  inventario cubre un material pendiente. Funciona sin el mod.
- Un board de Discord que el mod va editando, con un webhook. Sin bot.
- HUD opcional en el cliente, con conteo en vivo contra tu inventario.

## Instalación

- Minecraft 1.21 / 1.21.1, 26.3, 26.4 o 26.4.1, con [Fabric API](https://modrinth.com/mod/fabric-api).
  Java 21 para 1.21; Java 25 y Fabric Loader 0.19.5+ para 26.3. Usa Loader 0.20.1+ para 26.4 y 26.4.1.
- **Server (obligatorio):** poné el jar en `mods/` del server. Todo funciona con clientes vanilla.
- **Cliente (opcional):** el mismo jar agrega el HUD. A los clientes vanilla no les llega nada.

Al actualizar, conservá `config/mankelist/` y los archivos `mankelist-*.json`; se mantienen las
listas, los checks, los claims, los seguidores y las zonas de almacenamiento.

## Uso

```
/ml import mi_proyecto.litematic           arma y activa la lista desde la schematic
/ml                                        el menú
/ml follow                                 te apuntás a los avisos de Manke
/ml stockarea add 100 60 100 120 70 120    el cuarto de cofres de entrega
/ml check <material>                       marca un material como hecho
```

<img src="docs/img/manke_prompt.png" alt="El aviso de inventario de Manke" width="700">

En el cliente, `J` muestra u oculta el HUD y `Shift+J` abre sus ajustes.

## Referencia

Todos los comandos, opciones y detalles están en [docs/reference_es.md](docs/reference_es.md).

## Licencia

[MIT](LICENSE). El layout del HUD está inspirado en la material list de
Litematica; escrito de cero, sin código copiado.
