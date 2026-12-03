# Decisiones abiertas y riesgos

Versión 0.3, actualizada el 2026‑12‑03. Ordenado por urgencia.

> Cambios respecto a 0.2: el emulador oficial **v2.1.0** funciona en el Mac y
> respondió buena parte de lo que bloqueaba: NaviHelper está publicado y funciona,
> la voz de Pleos habla inglés y español, y no hay LLM. Lo medido está en
> [PLEOS-EMULATOR-V210.md](PLEOS-EMULATOR-V210.md). Lo que queda depende sobre todo
> de Hyundai/42dot, a quienes se preguntó a través de Antonio el 2026‑11‑25.

## La decisión que va antes que las demás

| # | Pregunta | Por qué importa | Cómo se resuelve |
|---|---|---|---|
| 0 | **¿En qué mercado se lanza?** | El navegador de Pleos solo calcula rutas en Corea del Sur, y no se sabe cuándo habrá App Market en Italia, España o Latinoamérica. El contenido y los idiomas del producto apuntan a Europa | Respuesta de 42dot (preguntas 1 y 13 del envío) y decisión de negocio |

## Preguntas enviadas a Hyundai/42dot

| # | Pregunta | Por qué bloquea | Estado |
|---|---|---|---|
| 1 | **¿Qué navegador y qué cobertura de mapas tendrán los coches de Italia, España y Latinoamérica?** Connect v2.1.0 trae `ai.umos.maps…` y Waterfall `com.autoever.navi` | Sin rutas fuera de Corea, el traspaso al navegador no sirve en nuestros mercados | Enviada |
| 2 | **El navegador rechaza el GPS del emulador** (suma NMEA `*47` fija). ¿Arreglo, o cómo simular un trayecto? | Sin trayecto no se prueba la llegada a las paradas | Enviada |
| 3 | Solo dos paradas intermedias en NaviHelper: ¿subirá el límite? | Un itinerario de seis paradas se pasa de una en una | Enviada |
| 4 | ¿Cuotas, costes o certificación para pedir rutas desde una app? | Coste por coche | Enviada |
| 5 | **¿Se puede publicar usando la voz y la escucha de Pleos en `ON_DEVICE`**, aún *Coming Soon* en el portal? | La voz en inglés y español depende de ello | Enviada |
| 6 | ¿Vienen instalados los modelos de voz en todos los coches y mercados? | Si dependen de la región, hay que llevar voz propia | Enviada |
| 7 | ¿Italiano y español de España en la hoja de ruta? | Hoy el italiano es voz propia | Enviada |
| 8 | ¿Cómo se comparte el micrófono con Gleo, y se permite escuchar en marcha? | La palabra de activación propia depende de ello | Enviada |
| 9 | ¿Volverá un LLM para terceros? | Sin LLM, solo la gramática | Enviada |
| 10 | **Gleo Interface**: ¿más de tres funciones, conversación de varios turnos, respuesta con nuestra voz? | Es el único sustituto oficial del LLM | Enviada |
| 11 | ¿Reglas para usar un modelo propio en la nube? | Alternativa a Gleo | Enviada |
| 12 | ¿Límites de tamaño, memoria y descargas tras instalar? | El APK pesa 356 MB | Enviada |
| 13 | ¿En qué mercados y cuándo habrá App Market? | Decide el mercado de lanzamiento | Enviada |
| 14 | **¿Acceso a un coche o devbox?** | Sin hardware real no se puede homologar | Enviada |

También se pidió el Client ID y el Client Secret del proyecto en Playground, que
activan los modos con servidor de la voz y la escucha.

## Resueltas desde la versión 0.2

| # | Pregunta | Respuesta |
|---|---|---|
| 1b | ¿Cómo se obtiene la librería de navegación? | **NaviHelper 3.0.5**, en el Maven público. Integrada y probada en el emulador v2.1.0 |
| 2b | ¿Cuándo se publican los servicios de Gleo? | La voz y la escucha funcionan en el emulador; el LLM **se retiró** en la v2.1.0 |
| 3 | ¿Qué calidad e idiomas da el TTS de Pleos? | Inglés, español y coreano, aceptables. Sin italiano |
| 6b | ¿Cómo se registra el CRN del emulador? | Desde la v2.1.0 no hace falta |
| 7 | ¿Mapa nativo por SDK o licenciado? | La ruta la dibuja el navegador de Pleos; nuestro mapa, de OpenStreetMap, solo enseña puntos |
| 2h | ¿Dónde se prueba el audio? | En el emulador v2.1.0, que sí tiene audio y micrófono (con `hostmicon`) |
| — | ¿Hace falta Connect Waterfall? | No: el emulador oficial corre en el Mac |
| — | ¿Da el Vehicle SDK la velocidad y la marcha? | **No** el de terceros (2.3.x). Se leen por la vía estándar de Android Automotive |

## Siguen abiertas, sin depender de 42dot

| # | Pregunta | Estado |
|---|---|---|
| 2d | **¿Qué voz italiana podemos publicar?** | `riccardo`, entrenada sobre M‑AILABS. Falta confirmar la licencia de M‑AILABS para uso comercial. Bloquea publicar en italiano |
| 2f | ¿Qué hace la app si en el primer arranque no hay cobertura? | Ya no aplica a la voz y la escucha, que van dentro del APK. Sí al catálogo |
| 2 | ¿Se puede desbloquear contenido comprado fuera del coche? | Sin respuesta. Decide el modelo de acceso |
| 5 | Revenue share, países y monedas de la pasarela de Pleos | Sin respuesta |
| 7c | ¿Puede una app poner puntos en el mapa del navegador? | Pide `NAVI_CUSTOM_MAP`, sin aprobar. Hoy nuestro mapa enseña los puntos |
| 14 | Origen de las fotos de los negocios | Pendiente de autorización (Google Places o Mapillary) |

## Decisiones de producto

| # | Pregunta | Decisión o recomendación |
|---|---|---|
| 8 | Idiomas | Inglés, español e italiano: los dos primeros con la voz de Pleos, el italiano con la propia |
| 9 | Métrica del nivel gratuito | Por lugares, no por tiempo |
| 10 | ¿Publicidad en v1? | No |
| 11 | Nombre en el App Market | Secret World |
| 12 | ¿Cuenta obligatoria para el nivel gratuito? | No |
| 13 | ¿A qué se ata el entitlement? | A la cuenta, no al coche |
| 15 | **¿LLM?** | No en el APK: son 392 MB y en gama baja no contesta a tiempo. Se valora Gleo Interface o un modelo en la nube cuando 42dot conteste |

## Riesgos abiertos

- **Mercado.** El producto apunta a Europa y la plataforma, hoy, a Corea.
- **El contenido es la ruta crítica**, y no es código: reescribir el catálogo en
  segmentos de 60 a 90 segundos para ser oídos.
- **Sin hardware real.** El emulador no puede simular un trayecto: la llegada a
  las paradas y el comportamiento en marcha están sin probar.
- **Servidores de OpenStreetMap.** Los públicos limitan el uso; el producto
  necesita servidores propios o un proveedor de pago. La app ya se puede
  apuntar a cualquiera que hable el mismo protocolo
  ([OSM-SERVERS.md](OSM-SERVERS.md)); falta decidir cuál.
- **Tamaño.** 356 MB, sobre todo por los reconocedores de voz (206 MB). Si la
  escucha de Pleos se puede publicar, sobraría el de inglés y español (103 MB); el
  italiano seguiría siendo propio.
- **Densidad del catálogo en carretera**, **ventana temporal** y **dependencia de
  un fabricante**: siguen como en la versión 0.2. Ver
  [PLATFORM-STRATEGY.md](PLATFORM-STRATEGY.md).
