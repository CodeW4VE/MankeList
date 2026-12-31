# Referencia de MankeList

La referencia completa. Para saber qué hace el mod y cómo instalarlo, está el [README](../README_es.md).

## Comandos

Para todos: `/ml` (el menú; sin el mod sale en el chat con botones),
`/ml take <cantidad> <material>` (tomar una parte: `320`, `10st`, `5sb`, `2k`
o `all`), `/ml mine` (lo tuyo), `/ml raw` (lo que falta como materia prima),
`/ml progress` (cuánto hay construido, por zona), `/ml open <schematic>` (la
lista de un schematic compartido por Syncmatica), `/ml status`, `/ml check`, `/ml uncheck`, `/ml claim`,
`/ml have <cantidad> <material>` (progreso parcial: "llevo 5.000 azaleas", te
claimea el material y suma a las barras), `/ml unclaim`, `/ml follow`,
`/ml unfollow`, `/ml stock` (reporte compacto de lo ya guardado), `/ml lists`.

Para OPs (nivel 2): `/ml import`, `/ml load` (relee el archivo, **resetea
checks**), `/ml switch` (reactiva una lista guardada **conservando el
progreso**), `/ml unload`, `/ml reset [lista]`, `/ml stockarea add <x1 y1 z1> <x2 y2 z2> [lista]`,
`/ml stockarea list/remove <número>/clear`.

Puede haber varias listas activas a la vez; si un material está en más de
una, se desambigua como `lista/material` (ej. `/ml check xpfarm/hopper`); el
autocompletado y los botones de Manke lo hacen solos. La tabla completa está
en el [README en inglés](reference.md#commands).

## El HUD (mod cliente)

<img src="img/hud.png" alt="El HUD con conteo de inventario en vivo" width="820">

<div align="center">
<img src="img/config.gif" alt="Ajustando el HUD in-game con Shift+J" width="700">
<img src="img/discord.gif" alt="Un check in-game editando el board de Discord en vivo" width="820">
</div>

`J` muestra/oculta, `Shift+J` abre los ajustes in-game (también desde
Mod Menu o una tecla asignable) y `K` cicla la lista enfocada. Todas las teclas se pueden reasignar en
**Opciones → Controles**, categoría *MankeList*, por si `J`/`K` chocan con
otro mod. Las filas pendientes muestran **llevas +
guardado / necesita** con colores rojo/amarillo/verde; las hechas se
contraen a un ✓ y los claims salen como `@Nombre`. Orden por cantidad o
totalmente personalizado (agarrar y soltar, con buscador).

## Board de Discord

1. En tu canal: **Editar canal → Integraciones → Webhooks → Nuevo webhook**,
   copia la URL.
2. Pégala en `config/mankelist-server.json` → `"discordWebhookUrl"`.
3. Reinicia. El mod postea el board y desde ahí **lo edita en el sitio** cada
   vez que la lista cambia (máximo una vez cada 10 s).

La referencia completa de la config del server está en el
[README en inglés](reference.md#server-config).
