# La app sin conexión: zonas guardadas

Versión 0.2, 2026‑12‑03. Cubre RF‑1.3 y RNF‑4 de [SPEC.md](../SPEC.md).

Un coche pierde la cobertura en túneles, montaña y garajes, y en carreteras
enteras de Colombia o del sur de Italia. La regla es que **una zona por la que ya
se ha pasado con red funcione sin ella**.

## Qué se guarda

La primera vez que la app está en una zona con red, guarda en segundo plano lo
que hará falta si la red se va. Una zona es un cuadrado de unos 5 km
([OfflineZones](../core/data/src/main/kotlin/com/secretworld/auto/core/data/OfflineZones.kt)).
La descarga se repite pasada una semana y se conservan las 20 zonas más recientes.

**Al empezar un itinerario** se guardan también las zonas de sus paradas y del
camino hasta ellas: desde donde está el coche, cada parada y, entre una y otra,
un punto cada 4 km en línea recta, hasta 14 zonas
([OfflineZones.along](../core/data/src/main/kotlin/com/secretworld/auto/core/data/OfflineZones.kt)).
Se descargan de una en una, en el orden del viaje, y las ya guardadas se saltan.

| Qué | Dónde | Cómo |
|---|---|---|
| Sitios y sus textos | `files/places` | [PlaceCache](../core/data/src/main/kotlin/com/secretworld/auto/core/data/PlaceCache.kt), al pedirlos: catálogo y Wikipedia, por celdas de 2 km |
| Búsquedas rápidas | `files/places` | Las seis de los botones (restaurantes, gasolina, parqueaderos, hoteles, farmacias, cajeros), en su primer radio |
| Fotos | `cache/image_cache`, hasta 200 MB | La foto de cada sitio se busca y se descarga, aunque no se haya visto |
| Mapa | Base de datos de MapLibre | [OfflineMap](../app/src/bench/kotlin/com/secretworld/auto/map/OfflineMap.kt): el radio de acción, entre 5 y 12 km, del zoom 10 al 14, con el estilo del tema. Además, 150 MB de lo visto |
| Narraciones | No hace falta | La voz va en el coche (la de Pleos o la propia) y el texto, con el sitio |

Sin red, cada parte cae a lo guardado: el catálogo y las búsquedas, a la caché
aunque sea vieja, y si la celda de 2 km no tiene nada, a la guardada más cercana
(hasta unos 6 km); las fotos y el mapa, a su disco.

## Lo que no funciona sin red

- **Rutas**: las calcula el navegador de Pleos, con sus propios mapas.
- **Buscar un sitio por su nombre** («llévame al Hotel Caribe»): no se guarda,
  no se sabe de antemano qué se va a pedir.
- **Ampliar una búsqueda** más allá de su primer radio.
- **Dónde estoy** (el nombre del barrio en la cabecera).

## Lo que falta

- **Viajes largos**: un itinerario guarda hasta 14 zonas, unos 55 km de camino.
  Más allá, lo que se haya visto. La línea recta tampoco es la carretera: en un
  trayecto con curvas grandes (una costa, un puerto de montaña) quedarán tramos
  sin guardar. Con las rutas del navegador de Pleos se podría seguir la
  carretera, pero NaviHelper no da la geometría de la ruta.
- **Servidores propios de OpenStreetMap**: OpenFreeMap no pone límites, pero
  descargar zonas para muchos coches no es un uso para un servidor gratuito (ver
  [ROADMAP](../ROADMAP.md), fase 2).
- **Ajustes**: borrar lo guardado y ver cuánto ocupa.

## Medido en el emulador

Emulador Pleos v2.1.0, 3 de diciembre de 2026, en el Coliseo:

```
SWOffline: mapa de la zona 838_250: 74 teselas, 11030 KB
SWOffline: zona 838_250: 52/52 fotos, 6/6 búsquedas, mapa sí · 48s
```

Después, en modo avión y con la app cerrada y reabierta: salieron los sitios con
sus fotos, el mapa y la búsqueda de restaurantes. La cabecera dice «Roma» en vez
del barrio.

Y a 2,5 km, en el Pincio, también sin red: otra celda, sin nada guardado desde
allí. Salen los sitios de la celda guardada más cercana, con sus fotos y el mapa.

![Sin red en el Pincio](img/offline-pincio.png)

Un itinerario de 6 paradas en el centro de Roma, arrancado con el coche a 18 km
(hacia Ostia): 5 zonas en el camino; 4 nuevas, guardadas en 38 s, y la del
Coliseo, que ya estaba.

```
SWOffline: itinerario: 5 zonas que guardar
SWOffline: zona 836_246: 48/50 fotos, 2/6 búsquedas, mapa sí · 15s
SWOffline: zona 836_247: 44/53 fotos, 2/6 búsquedas, mapa sí · 8s
SWOffline: zona 837_248: 49/52 fotos, 3/6 búsquedas, mapa sí · 9s
SWOffline: zona 837_249: 50/52 fotos, 5/6 búsquedas, mapa sí · 6s
```

Fuera de la ciudad, menos búsquedas con resultado: no hay farmacia ni cajero a
1 km. Sin ninguna, la zona se da por no guardada y se reintenta.

## Cómo comprobarlo

El registro `SWOffline` dice qué guardó de cada zona. Luego, en modo avión
(`adb shell cmd connectivity airplane-mode enable`), reabrir la app en la misma
zona.
