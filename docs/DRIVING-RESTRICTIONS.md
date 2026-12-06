# La app al conducir: normas de Pleos y cómo se cumplen

Versión 0.2, 2026‑12‑06. Resume las guías de Pleos que deciden si la app pasa la
revisión, y cómo las aplica la app.

Fuentes: [Driving Restriction Policy by Region](https://document.pleos.ai/en/docs/pleos-only/vehicle-app-planning-guide/driving-restiction-policy),
[Design Considering Driving Safety](https://document.pleos.ai/en/docs/pleos-only/vehicle-app-planning-guide/driver-distraction-guideline),
[Driving Restriction Development Guide](https://document.pleos.ai/en/docs/pleos-only/vehicle-app-developer-guide/driving-restriction-development-guide)
y [App Categories](https://document.pleos.ai/en/docs/pleos-only/vehicle-app-planning-guide/app-category).

## Lo que exige Pleos

1. **Una app que no declara la optimización contra distracción (DO) no se puede
   usar al conducir**: el sistema la bloquea en cuanto el coche se mueve.
2. **Una app que la declara debe aplicar las restricciones que mande el sistema**
   (`CarUxRestrictions`). La app no decide cuáles: dependen de la región y el
   sistema las entrega ya calculadas.
3. **Categoría de la app** (`android:appCategory`). Algunas categorías tienen
   permitido algo más al conducir. Para **audio**: información visual sencilla,
   reproducir, pausar y pasar.
4. **Principios de diseño**: poco texto, objetivos táctiles grandes, menos
   animaciones y transiciones, la voz antes que el teclado y lo importante en la
   primera pantalla.

### Restricciones por región, al conducir

| Función | Restricción | Norteamérica | Europa | Otras regiones |
|---|---|---|---|---|
| Teclado | `NO_KEYBOARD` | ⛔ | ✅ | ✅ |
| Búsqueda | `NO_KEYBOARD`, `NO_FILTERING` | Solo por voz | ✅ | ✅ |
| Ajustes e inicio de sesión | `NO_SETUP` | ⛔ | ⛔ | ✅ |
| Ajustes del vehículo | `NO_SETUP` | ⛔ | ⛔ | ⛔ |
| Vídeo | `NO_VIDEO` | ⛔ | ⛔ | ⛔ |
| Texto largo (manuales) | `LIMIT_CONTENT`, `LIMIT_STRING_LENGTH` | ⛔ | ⛔ | ⛔ |

Detenido, todo está permitido en todas las regiones.

## Cómo lo cumple la app

**Declaraciones** ([AndroidManifest.xml](../app/src/main/AndroidManifest.xml)):

- `distractionOptimized` en la actividad principal.
- `android:appCategory="audio"`: lo esencial es escuchar historias.

**Las restricciones del sistema**:
[CarVehicleSource](../core/platform/src/main/kotlin/com/secretworld/auto/core/platform/CarVehicleSource.kt)
las lee de `CarUxRestrictionsManager` y las deja en el estado del vehículo
(`VehicleState.activeLimits`, de tipo
[DrivingLimits](../core/domain/src/main/kotlin/com/secretworld/auto/domain/Model.kt)).
Detenida, no se restringe nada. Si se conduce y el coche no dice qué restringir
—un móvil, o un coche sin ese dato—, se restringe todo.

**Lo que cambia en pantalla** al conducir, según cada restricción:

| Restricción | En la app |
|---|---|
| `LIMIT_CONTENT` | Las listas —sitios, paradas del itinerario, itinerarios guardados— enseñan 3 y no se desplazan. No se abre la ficha (texto largo): tocar un sitio lo elige, con sus botones de escuchar y llevar, también en el hueco pequeño |
| `NO_FILTERING` | Sin pestañas de búsqueda; se busca por voz |
| `NO_SETUP` | Sin los botones de ajustes ni de itinerarios, sin «añadir al itinerario», sin los «+» del mapa para añadir paradas, sin avisos de permisos. En «Mis itinerarios», solo empezar: ni crear, ni editar, ni borrar con el dedo |
| `NO_VOICE_TRANSCRIPTION` | No se enseña lo que dijo el conductor, tampoco sobre el mapa del itinerario; sí la respuesta |
| Siempre al conducir | Se cierra lo que no se puede tener abierto, se abra como se abra (toque, voz o desde fuera). **Sin animaciones**: la cámara del mapa salta en vez de volar, las listas no entran escalonadas ni se deslizan, el núcleo de la voz se queda quieto y cambia solo de color |

Por voz se puede todo, también crear, editar y borrar itinerarios: es lo que
las guías de Pleos recomiendan en marcha.

Las animaciones se quitan en un solo sitio: el tema (`SecretWorldTheme(still =
…)`) activa `Motion.reduced` al conducir, el mismo interruptor que cuando el
sistema tiene las animaciones quitadas. Lo que anima tiene que pasar por él.

Escuchar un sitio, llevar a él y hablar con la app funcionan siempre.

| Detenido | Conduciendo |
|---|---|
| ![Detenido](img/rome-parked-sel.png) | ![Conduciendo](img/rome-driving-sel.png) |

*Emulador Pleos v2.1.0, 3 de diciembre de 2026, con el vehículo simulado de la
build de pruebas: sin datos del coche, se aplican todas las restricciones.*

**Fuera de la build de publicación**: los controles del simulador (Ajustes ›
Testing) solo aparecen en las builds de pruebas.

## Medidas

Lo que la [guía de diseño de Pleos](https://document.pleos.ai/en/docs/connect/guide/docs-design/Introduction/intro)
da con número, y cómo queda la app (medido en el emulador, a 160 dpi: 1 dp = 1 px):

| Norma | Valor | En la app |
|---|---|---|
| Contraste de texto e iconos | ≥ 4,5:1 | Tema oscuro, de 7,8 a 16,9. Tema claro: el ámbar pasó de `B07A12` (3,6) a `8B600E` (5,3 sobre el fondo, 5,6 con texto blanco) |
| Letra mínima | 12 sp | La más pequeña, `labelSmall`, son 18 sp antes de escalar; en Pleos la escala la sube |
| Un párrafo | ≤ 3 líneas | La respuesta, 2 líneas; los subtítulos de la lista, 1 |
| Un mensaje | ≤ 120 caracteres | Se corta en 2 líneas en pantalla; entero, se dice |
| Entender de un vistazo | 1–2 s | Listas de 3 al conducir, un nombre y una distancia por fila |

El tamaño de los botones está solo en imágenes, sin cifras. Se toma el de
Android Automotive, **76 dp**. Medido: los botones redondos de la lista,
100 px; los laterales, 145; «Empezar» y «Editar», 101; las filas, 170. Las
pestañas de categoría quedaban justas, a unos 76, y llevan ahora ese mínimo
fijo.

## Lo que falta

- **Probarlo con el coche**: el emulador no deja simular la marcha (ver
  [PLEOS-EMULATOR-V210.md](PLEOS-EMULATOR-V210.md)). Con la marcha real se
  comprobará qué restricciones manda el sistema en cada región.
