# Plan de optimización: ZonaPrincipal fluida sin perder calidad

Datos sacados del repositorio (rama `feature/unity`, 2026-12-16). Todavía no se han medido con el Profiler.

## Qué cuesta ahora

| Origen | Dato | Por qué pesa |
|---|---|---|
| Luces en tiempo real | 192 `PrefabLamp` (spot, rango 100), 32 `ventanaConLuz` (point, **sombras suaves**), 52 `AntorchaPeque` con `Fuego_Iluminado` (point, **sombras suaves**), 13 `cupula` (spot, rango 200). Son **~290 luces**, todas en modo Realtime (`m_Lightmapping: 4`). | Cada luz point con sombra renderiza la escena 6 veces (un cubemap). Con unas 84 de ellas, es casi seguro el cuello de botella de la GPU. Los rangos de 100 y 200 hacen que cada luz toque casi todos los píxeles. |
| Vídeos | 211 `Cuadro` con un `VideoPlayer` cada uno y `PlayOnAwake: 1` | Hay 211 decodificaciones de vídeo a la vez, aunque solo se vean 3 o 4 cuadros. Gastan CPU y memoria. |
| Objetos estáticos | 0 objetos con `StaticEditorFlags` en la escena | Sin eso no hay batching estático, ni occlusion culling, ni lightmaps. |
| Sombras de URP (`PC_RPAsset`) | 4 cascadas, distancia 100, 2048 en la principal y en las adicionales, suaves | Es demasiado para un interior. |
| Texturas | Hay mapas de 4k y de 10k (`bw10k.jpg`, normales de 35 MB) con `maxTextureSize` de 2048. Unity ya los recorta, pero muchas no están comprimidas como debería y `floor_tiles_08_disp_4k`/`*_disp_4k` no se usan en URP Lit. | Gastan VRAM y alargan la importación. |
| Modelos | `medieval_flag.glb` (86 MB), `medieval_gothic_window.glb` (40 MB), estatuas de 32 MB | Tienen millones de triángulos para objetos de fondo. |
| Scripts | Son ligeros. `HechizoRevelio` llama a `FindObjectsByType` al lanzarse (no cada frame), así que vale. | No es la prioridad. |

## Orden de trabajo (de más ganancia y menos riesgo a menos)

1. **Medir primero.** Profiler y Frame Debugger en una build de desarrollo, con 3 puntos fijos de cámara. Se anotan los ms de CPU y de GPU y los draw calls. Sin esta base no se puede decir si algo ha mejorado.
2. **Hornear la iluminación** (es la mayor ganancia y la calidad sube):
   - Marcar como `Static` (Contribute GI + Batching + Occluder/Occludee) paredes, suelo, techo, columnas, ventanas y decoración que no se mueve.
   - `PrefabLamp`, `cupula` y `ventanaConLuz` pasan a **Baked**. Las antorchas pasan a **Mixed** (Shadowmask) para mantener el parpadeo de `LuzFuego` sobre la luz directa.
   - Quitar las sombras en tiempo real a todas las luces adicionales menos a unas 4-6 antorchas cercanas a zonas de juego. Las sombras horneadas dan el mismo aspecto.
   - Bajar los rangos a lo que se ve de verdad: lámparas de 100 a 8-12 y cúpula de 200 a 20-30.
   - Hornear Light Probes por la sala para que los NPC y el jugador reciban esa luz.
3. **Vídeos de los cuadros bajo demanda:** `PlayOnAwake = false`. Se reproducen solo cuando el cuadro es visible y está a menos de unos 15 m (`OnBecameVisible`/`OnBecameInvisible` más la distancia) y se pausan fuera. Cuando no se reproducen, muestran el primer fotograma como textura. Así se pasa de 211 decodificaciones a unas 4.
4. **URP (`PC_RPAsset`):** 2 cascadas, distancia de sombra 30-40, 1024 en las sombras adicionales y Forward+, que ya está activo. Se mantienen HDR, MSAA x2 y las sombras suaves en la luz principal.
5. **Occlusion Culling:** hornearlo una vez que la geometría sea estática. En un castillo de interiores es una ganancia grande y gratis.
6. **Modelos pesados:** pasar Decimate en Blender (a un 10-25 % de los triángulos) a la bandera, la ventana gótica, las estatuas y el reloj. Añadir `LODGroup` a los que se repiten (antorchas, lámparas, cuadros). No se nota a la distancia de juego.
7. **Texturas:** compresión BC7/DXT5 en las base y BC5 en las normales. Generar mipmaps en todas. Quitar los mapas `disp` y las `.exr` sin uso del build. 2048 de máximo, y 1024 en los objetos pequeños de las vitrinas.
8. **Ajustes de calidad del jugador:** VSync activado (`vSyncCount: 1`) o `Application.targetFrameRate`, para quitar el tearing y no quemar GPU en el menú. Incluir un preset "Bajo" para portátiles.

## Qué no se toca (la calidad)
El post-procesado del Volume, la luz principal con sombras suaves, la resolución nativa (`RenderScale` 1) y los materiales PBR.

## Cómo se sabe que está hecho
Con los mismos 3 puntos de cámara, la build mantiene **60 FPS estables (≤16,6 ms)** en el portátil de referencia. Las capturas antes y después se comparan una al lado de la otra y no se ven diferencias de aspecto.

## Cómo se reparte (cuando se ejecute)
- Los pasos 2, 5 y 6 necesitan el editor de Unity y el criterio de arte. Los hace una persona del equipo.
- El paso 3 (script `VideoCuadroBajoDemanda.cs`) y el paso 8 son scripts autocontenidos y se pueden encargar a Codex.
- Los pasos 4 y 7 son cambios de assets/ajustes y se hacen en el editor para que Unity regenere los `.meta` bien.

## Corrección y lo ya aplicado (2026-12-16, tarde)
- Vídeos: de los 211 `VideoPlayer`, solo unos 9 tienen clip asignado en la escena; los demás no decodifican nada. El coste es menor de lo estimado arriba.
- Aplicado sin tocar escena ni prefabs, con `Assets/Scripts/Rendimiento/OptimizadorEscena.cs` (arranca solo):
  - sombras solo en las 4 luces puntuales/focos más cercanas a la cámara (se revisa cada 0,25 s; atlas de sombras adicionales 2048 → 4096, porque el log de URP mostraba que ya recortaba la resolución con 1–2 luces); el resto conserva la luz y pierde la sombra, que de lejos no se ve;
  - vídeos a más de 20 m en pausa (tras pintar su primer fotograma, para que no queden en negro) y todos en pausa con el menú abierto;
  - VSync activado.
- `PC_RPAsset`: distancia de sombra 100 → 60 m. El salón mide unos 48 m, así que las 4 cascadas cubren lo mismo con más resolución.
- Sigue pendiente lo que necesita el editor: Static, iluminación horneada, rangos de luz, occlusion culling, LOD/decimado y compresión de texturas.

## Corrección 2 (17 FPS medidos a 1920x1080 en el editor)
- **Datos corregidos:** contando instancias reales (`m_SourcePrefab`), la escena tiene unas 20 luces: 12 lámparas spot, 1 cúpula, 2 ventanas y unas 4 antorchas. Tiene menos de 1 M de triángulos y no hay luz direccional. Las cifras de "~290 luces" de arriba contaban también las líneas de override y estaban mal.
- **Cuello de botella:** la GPU es una Intel UHD 770 integrada. El coste es por píxel.
- **Aplicado:**
  - `m_RequireOpaqueTexture` 1 → 0: ningún shader la usa y era una copia de pantalla por frame.
  - SSAO a media resolución (`Downsample` 1).
  - Bloom con `highQualityFiltering` desactivado y `skipIterations` 1.
  - Sombras suaves en calidad media.
  - Sombras solo en las 2 luces puntuales más cercanas (cada una renderiza la escena 6 veces); atlas de vuelta a 2048.
  - Tope de 60 FPS en lugar de VSync.
  - En GPU integradas, render scale 0.8 con reescalado FSR. Se restaura al salir de Play, para no dejar el asset de URP modificado.
- **Para medir bien:** cerrar la vista Scene y el otro editor de Unity, o mejor medir en una build. El editor añade bastante coste.
