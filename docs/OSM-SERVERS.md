# Servidores de OpenStreetMap

Versión 0.1, 2026‑12‑03.

La app usa cuatro servicios de OpenStreetMap. Hoy van a los **servidores
públicos**, que sirven para desarrollar y para la demo, pero cuyas normas no
admiten el tráfico de un producto. Antes de publicar hay que cambiarlos por un
servidor propio o un proveedor de pago. **Se cambian sin tocar el código.**

| Servicio | Para qué | Público, por defecto | Propiedad |
|---|---|---|---|
| Nominatim | Buscar por categoría (restaurantes, gasolina…), zonas («en el centro») y el nombre del barrio | `https://nominatim.openstreetmap.org` | `osm.nominatim` |
| Photon | Buscar un sitio por su nombre («llévame al Hotel Caribe») | `https://photon.komoot.io` | `osm.photon` |
| OSRM | El trazado y la duración de las rutas del itinerario (la guía es del navegador de Pleos) | `https://router.project-osrm.org` | `osm.osrm` |
| Estilo del mapa | Las teselas, de día y de noche | `https://tiles.openfreemap.org/styles/positron` y `…/dark` | `osm.styleDay`, `osm.styleNight` |

## Cómo se cambian

En `local.properties`, que no va al repositorio:

```properties
osm.nominatim=https://nominatim.miservidor.com
osm.photon=https://photon.miservidor.com
osm.osrm=https://osrm.miservidor.com
osm.styleDay=https://mapas.miservidor.com/styles/dia.json
osm.styleNight=https://mapas.miservidor.com/styles/noche.json
```

O al compilar, por ejemplo en un servidor de integración:
`./gradlew :app:assemblePleosRelease -Posm.nominatim=https://…`. Lo de la línea de
órdenes gana a `local.properties`; lo que no se ponga sigue en el público.

- **La base del servicio**, sin la consulta: la app añade `search`, `reverse`,
  `api/` o `route/v1/driving/…` detrás. Puede llevar una ruta
  (`https://api.proveedor.com/osm`) y **parámetros fijos, como la clave del
  proveedor** (`https://api.proveedor.com/v1?key=…`): se conservan en todas las
  consultas.
- **Los estilos**, la dirección completa del JSON del estilo, con su clave si la
  lleva.
- Al arrancar, el registro `SWOsm` avisa de los que siguen en un servidor
  público.

Las direcciones van dentro del APK. Una clave puesta así se puede extraer del
APK; para un proveedor que cobre por uso, mejor una clave restringida a la app o
un servidor intermedio propio.

## Qué tiene que cumplir el servidor

Que hable **el mismo protocolo** que el público:

- **Nominatim**: `search` con `format=json`, `viewbox`, `bounded` y búsqueda por
  `amenity`; `reverse` con `format=jsonv2`.
- **Photon**: `api/` con `q`, `lat`, `lon`, `limit`, `bbox` y `osm_tag`.
- **OSRM**: `route/v1/driving/{lon},{lat};{lon},{lat}` con `overview=full` y
  `geometries=geojson`.
- **Estilo del mapa**: un estilo de MapLibre con teselas vectoriales del esquema
  OpenMapTiles. La descarga de zonas sin conexión pide hasta el zoom 14
  ([OFFLINE-ZONES.md](OFFLINE-ZONES.md)), que es el máximo de ese esquema; un
  proveedor con más detalle necesitaría subirlo.

## Las opciones

- **Servidores propios**: Nominatim, Photon y OSRM son de código abierto y se
  instalan con los datos de OpenStreetMap de los países del lanzamiento; las
  teselas, igual (OpenFreeMap publica cómo montar las suyas). Sin coste por
  consulta, con coste de máquina y de mantenimiento.
- **Un proveedor de pago**: varios ofrecen búsqueda compatible con Nominatim y
  teselas con estilos de MapLibre. Hay que comprobar con cada uno que su API sea
  compatible con lo de arriba, sobre todo la búsqueda por `amenity` y las rutas
  de OSRM, que son lo menos común. Si no lo es, hace falta un adaptador en
  `core/data`.

Es una decisión de negocio pendiente: depende del mercado de lanzamiento y del
volumen. Ver [OPEN-QUESTIONS.md](OPEN-QUESTIONS.md).
