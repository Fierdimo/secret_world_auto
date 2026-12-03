# El emulador oficial Pleos Connect v2.1.0

Medido entre el 24 y el 25 de noviembre de 2026 en un Mac con Apple Silicon.
Es el emulador que publica Pleos para desarrollar y **el de referencia del
proyecto**. Sustituye a la v2.1.5 local y a Connect Waterfall en PC
([PLEOS-WATERFALL-PC.md](PLEOS-WATERFALL-PC.md)), que quedan como historia.

## Conclusión

- **La navegación funciona de punta a punta, pero solo en Corea del Sur.**
  NaviHelper pasa la ruta al navegador de Pleos, que la calcula, guía giro a giro
  y devuelve sus eventos. Fuera de Corea responde con un error de búsqueda de ruta.
- **La voz de Pleos habla inglés y español** en el dispositivo, sin credenciales,
  por su SDK oficial. No hay italiano.
- **Su escucha reconoce inglés y español**, también sin credenciales, pero con
  ruido devuelve frases incompletas.
- **No hay LLM**: la imagen lo trae desactivado y Pleos retiró su SDK.
- **Lo que decide la app**: voz de Pleos en inglés y español, la nuestra en
  italiano, escucha propia y sin LLM. Ver [§ La app](#la-app-con-lo-que-hay).

## Instalación

La imagen es `release_connect_v2.1.0` (compilada el 16 de octubre de 2026),
arm64, con API 34.

1. Descargar `crp_car_arm64_emulator.zip` (4,7 GB) del repositorio que indica la
   documentación oficial (`…/connect-avd/2.x/crp-arm64-sys-img.xml`) y comprobar
   su SHA‑1 contra el que publica ese XML. Descomprimida ocupa 18 GB.
2. **No instalarla con el SDK Manager**: escribe en
   `system-images/android-34/pleos_car_emulator/arm64-v8a`, la misma ruta que
   usaba la v2.1.5, y la sustituye. Se descomprimió en
   `system-images/android-34/pleos_connect_2_1_0/arm64-v8a`.
3. Crear el AVD con arranque en frío, 4 GB de RAM (la imagen propone 8, demasiado
   para un Mac de 8 GB) y **pantalla de 2560 × 1440**, la del dispositivo oficial.

> El 27 de noviembre de 2026 se borraron del Mac los AVD y las imágenes de los
> emuladores de Pleos. Se reinstaló así el 3 de diciembre.
>
> **El primer arranque tras instalar es inestable**: el sistema optimiza todas
> sus apps y se cuelgan el asistente, el escritorio e incluso el proceso del
> sistema. Hay que cerrar el emulador, volver a arrancarlo y esperar unos minutos
> antes de probar nada.

## Cómo arrancarlo

```bash
emulator -avd Pleos_Connect_v2.1.0_oficial -gpu host -no-snapshot \
  -dns-server 8.8.8.8,1.1.1.1 -allow-host-audio
adb emu avd hostmicon
```

Tres detalles que costó encontrar:

- **`-dns-server`**: sin él, el navegador no conecta con los servidores de 42dot
  (`api-coral.umos.ai`, `connect-gw-coral.umos.ai`). El router de la oficina no
  contesta las consultas IPv6 (AAAA) de dominios que solo tienen IPv4, el
  navegador las espera y se rinde a los 5 s. No es una clave ni un bloqueo: con
  un DNS público, se autentica y carga su mapa.
- **`adb emu avd hostmicon`**: sin él, el micrófono del emulador entrega silencio
  aunque se arranque con `-allow-host-audio`.
- **Esperar 2–3 minutos tras el arranque** antes de medir voz o escucha: la
  plataforma descomprime sus modelos y, entretanto, todo da fallos falsos.

Y dos de siempre: no compilar con el emulador abierto, porque el Mac de 8 GB se
queda sin memoria; y la app de pruebas se abre en el usuario 10
(`am start --user 10 …`).

## Lo que se midió

### Navegación (NaviHelper 3.0.5)

| | Resultado |
|---|---|
| Conexión al servicio | Funciona, con `NAVI_ROUTE` y `NAVI_ROUTE_SEARCH` |
| `requestRoute` en Corea | El navegador calcula la ruta y guía giro a giro: 12 km a 42dot, 375 km a Busan con tres alternativas |
| Eventos recibidos | Ruta iniciada, estado de navegación, estado de ruta, datos de conducción, ruta cancelada y error |
| `requestRoute` fuera de Corea | `CAUSE_SEARCH_ROUTE`: Roma y Cartagena. El mapa enseña las costas de China y Japón, sin calles |
| `poiId` vacío | Funciona |
| Llegada al destino | **Sin probar**: no se puede simular el viaje (ver abajo) |
| `requestNavigationScreen` | Pide `NAVI_CUSTOM_MAP`, que no tenemos: el navegador se abre por su paquete |

**La posición del coche está fija en Corea.** El navegador lee las frases NMEA
del GPS y rechaza todas las del emulador: llegan con la suma de comprobación
`*47` fija y su analizador las descarta (`NMEA checksum mismatch`). Por eso no se
puede simular un trayecto ni probar fuera de Corea. Preguntado a 42dot.

**Arrancar una ruta tarda 9–14 s.** El navegador enseña las alternativas con una
cuenta atrás antes de empezar. La app solo repite la petición si en 20 s no ha
recibido ninguna señal suya; antes la repetía a los 10 s y la reiniciaba.

### Voz (TextToSpeech 3.3.1, `ON_DEVICE`)

| Idioma | Resultado |
|---|---|
| Inglés (`en-US`) | Suena, confirmado de oído |
| Español (`es-US`) | Suena, confirmado de oído |
| Coreano (`ko-KR`) | Suena |
| Italiano | No está entre los idiomas de la documentación |

El SDK habla con `speakWithAudioConfig`. La caas de la v2.1.5 (2.2.7.1) no
atendía esa llamada, así que allí el SDK no sonaba en ningún idioma; la de la
v2.1.0 (4.2.10) sí.

### Escucha (SpeechToText 3.3.1, `ON_DEVICE`)

Carga el motor del idioma y reconoce: «show me restaur» al decir «Show me
restaurants» y «demuestra en el restauran» al decir «Muéstrame restaurantes», en
una sala con más ruido que la voz. Falta repetirlo en silencio. El reconocedor del
sistema (`ai.umos.ambientai`) no devolvió nada.

### LLM

`startLLM ignored: on-device LLM is disabled`. El paquete de modelos de la imagen
(`LLMModelProviderSerivce`) solo trae los de voz. La alternativa de Pleos es Gleo
Interface: hasta tres funciones de la app, declaradas en `assets/schema.json` y
revisadas por Pleos.

## La app con lo que hay

La variante `pleos`:

- **Voz**: la de Pleos en inglés y español; la nuestra (Piper, `riccardo`) en
  italiano. Solo va en el APK la voz italiana.
- **Escucha**: la nuestra (sherpa‑onnx), con los dos reconocedores de la demo.
  Con ruido, una de cada tres órdenes salió bien.
- **Sin LLM**: lo que la gramática no entiende se contesta con «no te entendí».
- **Navegación**: NaviHelper. Si el navegador no puede calcular la ruta, la app lo
  dice. Una llegada que avisa el navegador cuenta como llegar a la parada.
- **Modo conducción**: las restricciones de interfaz del sistema, la marcha y la
  velocidad del coche, por la vía estándar de Android Automotive
  ([CarVehicleSource](../core/platform/src/main/kotlin/com/secretworld/auto/core/platform/CarVehicleSource.kt)).
  El Vehicle SDK de Pleos para terceros (2.3.x) no da ni velocidad ni marcha.
- **Tamaño**: 356 MB, casi todo de los reconocedores (206 MB).

### Un fallo de la voz italiana, ya corregido

La voz italiana volvía ininteligible **la frase entera** si contenía un número
que empezara por cero: el «000» de «50 000», un código postal como `00184` o
`007`. El texto del Coliseo dice «tra 50 000 e 87 000». Desde el commit `e77c58a`
se unen los miles y, en italiano, los ceros iniciales se escriben con palabras
([SpokenText](../core/domain/src/main/kotlin/com/secretworld/auto/domain/SpokenText.kt)).
Se comprobó sintetizando y volviendo a reconocer el audio.

## Herramientas

- **Pleos check**: en la build `pleosDebug`, nunca en la que se publica. Prueba
  por separado la voz, la escucha y la navegación de la plataforma, y la voz
  italiana propia, con el error de cada una (registro `SWCheck`):

  ```bash
  adb shell am start --user 10 -n com.secretworld.auto.pleos/com.secretworld.auto.PleosCheckActivity --es run all
  ```

  Con `--es run nav --ez keep true --es lat … --es lon … --es name …` pide una
  ruta concreta y la deja puesta en el navegador.
- **Grabar**: `adb emu screenrecord start --time-limit 170 --fps 20 x.webm`
  graba también el audio. A 30 fps, con la síntesis propia en marcha, el
  emulador se satura: mejor 20.

### Simular la conducción: no se pudo

- `cmd car_service emulate-driving-state`, `inject-vhal-event` y
  `get-property-value` están bloqueadas: la imagen es de usuario.
- La **Virtual Console** (`adb forward tcp:8088 tcp:8088`, en
  `http://127.0.0.1:8088/`) responde, pero indica **DDS OFFLINE** y rechaza los
  cambios (`emulator_inactive`). La guía oficial no dice qué la activa.
- Además, su marcha es una propiedad del fabricante (`VENDOR_GEAR_SELECTION`,
  `0x21400400`), no la estándar (`GEAR_SELECTION`) que lee la app. No incluye la
  velocidad.

Lo que sí se comprobó (3 de diciembre): la app se conecta al servicio del coche,
recibe las restricciones de interfaz y la velocidad, y arranca en «detenido». La
decisión entre detenido y conduciendo tiene pruebas unitarias
(`DrivingSignalsTest`).

## Lo que queda abierto

Preguntado a Hyundai/42dot por Antonio (ver [OPEN-QUESTIONS.md](OPEN-QUESTIONS.md)):
cobertura de mapas fuera de Corea, el fallo del NMEA, publicar con la voz de
Pleos, Gleo como sustituto del LLM y acceso a un coche o devbox.
