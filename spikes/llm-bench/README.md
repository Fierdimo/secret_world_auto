# Banco de modelos de lenguaje

Empezó con una pregunta: **¿puede un modelo más pequeño sustituir a Gemma 3 1B
en la app sin entender peor?** (Qwen3 0.6B, abajo). Desde 2026‑12 responde a
otra: **¿hace falta un modelo propio, y cuánto pesa en Pleos?** La gramática
sola confunde órdenes por palabras parecidas, y el SDK de LLM de Pleos se
retiró en Playground v2.6.0 en favor de Gleo Interface. Esa interfaz no da un
modelo a la app: solo invoca hasta tres funciones, y únicamente en inglés.

| | Gemma 3 1B (el de la app) | Qwen3 0.6B |
|---|---|---|
| Fichero | `gemma3-1b-it-int4.task` | `Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm` |
| Tamaño | 555 MB | **343 MB** |
| Motor | MediaPipe LLM Inference 0.10.35 | **LiteRT-LM 0.18.1** |
| Prefijo procesado una sola vez | Sí, clonando la sesión | **No**: LiteRT-LM 0.18 no clona sesiones |

Lo que se compara es **lo que hace la app**, no un prompt de juguete: el
`LlmIntentResolver` y el `IntentPrompt` de `:core:domain`, y para Gemma el
`GemmaLanguageModel` de producción. Qwen va por
[LiteRtLanguageModel.kt](src/main/kotlin/com/secretworld/auto/llmbench/LiteRtLanguageModel.kt),
que imita a Gemma: continuación en crudo sin plantilla de chat, muestreo
determinista y corte en la primera línea.

**No es parte del producto.** Si Qwen gana, la integración se hace en
`:feature:voice` aparte.

## Uso

Con un móvil Android conectado por USB y la depuración activada:

```bash
spikes/llm-bench/run.sh            # los dos modelos, uno detrás de otro
spikes/llm-bench/run.sh qwen       # solo uno
```

El script compila el APK si hace falta, lo instala y descarga Qwen si no está en
`dist/models/` (verifica su sha256). Saca Gemma del zip de la demo y copia cada
modelo al teléfono solo si no está ya. Después ejecuta cada modelo en un proceso
nuevo y deja en [results/](results/) el log y un TSV por modelo.

### En el emulador de Pleos

`run.sh` no sirve aquí: la app corre en el usuario 10, adb no puede escribir
en sus carpetas y la imagen no tiene root. El banco descarga el modelo del Mac
a su carpeta interna:

```bash
# En el Mac, con los modelos en una carpeta
python3 -m http.server 8765
adb reverse tcp:8765 tcp:8765
adb shell am start --user 10 -S -n com.secretworld.auto.llmbench/.BenchActivity \
  --es model gemma4 --es cache none \
  --es fetch http://localhost:8765/gemma4.litertlm --es to models/gemma4-e2b/model.litertlm
adb logcat -s SWLlmBench -v raw      # hasta "BENCH DONE"
```

- `--es model`: `grammar` (sin modelo), `gemma`, `gemma4` o `qwen`.
- Con `--es fetch`, si el archivo ya está y tiene el mismo tamaño, no se
  descarga otra vez.
- `--es cache none` desactiva la caché de pesos de XNNPack, que va en disco.
  Esa caché no cabe junto a Gemma 4 en los 5,8 GB de `/data`. Sin ella los pesos
  se reempaquetan en memoria en cada carga: más RAM y más tiempo de carga.
- En un Mac con Apple Silicon, el AVD necesita
  `kernel.parameters = arm64.nosve arm64.nosme` en su `config.ini`. Sin eso el
  sistema invitado anuncia SVE y SME, que el hipervisor no ejecuta, y LiteRT
  muere con SIGILL en la primera respuesta.

## Qué mide

[38 frases](src/main/kotlin/com/secretworld/auto/llmbench/BenchCases.kt), cada
una con la orden esperada. 24 son normales: 12 en italiano, 6 en inglés y 6 en
español. Las otras 14 son **trampas**: negaciones y cambios de idea que
confunden a una gramática por palabras parecidas («don't stop, tell me more»,
«no me cuentes más de la fuente, llévame al castillo»). Los lugares son el
Panteón, la Fontana de Trevi, el Castel Sant'Angelo y la Piazza Navona, a
propósito distintos de los de los ejemplos del prompt.

- **Aciertos** por idioma, y por separado en frases normales y trampas. Una
  búsqueda cuenta como acierto con cualquier palabra. Las demás órdenes tienen
  que coincidir, lugar incluido. Navegar a un lugar por su nombre también
  cuenta si el nombre es el del lugar esperado.
- **Tiempo por orden**: la mediana, el máximo y la primera orden.
- **Memoria** (PSS) antes y después de cargar el modelo, y la máxima durante
  la prueba.
- **La frase que diría**, para juzgar a mano si contesta en el idioma del conductor.

## Resultado (2026‑11‑03): Qwen3 0.6B descartado

Medido en un Huawei Y9 2019 (JKM-LX3, Kirin 710, Android 8.1, 2,7 GB de RAM).
La prueba se canceló a la tercera frase, porque lo visto ya bastaba.

| | Qwen3 0.6B |
|---|---|
| Aciertos | **1 de 3** |
| Tiempo por orden | **60 a 72 s**; la app cancela a los 8 s |
| Carga | 4 a 11 s |
| Memoria | De 360 a 730 MB, según la ejecución |

- **Copia los ejemplos del prompt** en vez de entender la frase. Ante "che cosa
  c'è da vedere qua intorno" contestó `find_places shawarma … find_places coffee`.
  Ante "portami al castello" eligió `tell_me_about 2` (otra herramienta y otro
  lugar) y se inventó un "old market" sacado de otro ejemplo.
- **Contesta en inglés** a frases en italiano.
- **Leer el prefijo** (unos 700 tokens) cuesta más de 15 s en este procesador, y
  LiteRT-LM no permite reutilizarlo entre órdenes.

Gemma no pudo servir de referencia en este teléfono: MediaPipe necesita Android 9.

**Decisión: la demo sigue con Gemma 3 1B dentro del APK.** Ninguna alternativa
compensa ahí. Gemma 4 E2B (2,58 GB) llevaría el APK a unos 3 GB. Qwen3.5 0.8B
(965 MB) suma unos 400 MB sin una mejora demostrada. El producto usará la IA de
Pleos a través de la interfaz `LanguageModel`, así que el modelo de la demo es
provisional por diseño. Ver
[../../docs/PLEOS-SDK-SURFACE.md](../../docs/PLEOS-SDK-SURFACE.md).

## Resultado (2026‑12‑06): Gemma 4 E2B entiende, pero aún es lento

Medido en el emulador oficial de Pleos Connect v2.1.0:
- 4 núcleos arm64 sobre un Mac con Apple A18 Pro y 8 GB;
- 4 GB de RAM, de los que quedaban unos 1,6 GB libres con el navegador de Pleos
  en marcha;
- Organic Maps cerrado.

No había un coche ni el moto g75 a mano. Las 38 frases:

| | Gramática | Gemma 3 1B | Gemma 4 E2B |
|---|---|---|---|
| Frases normales | 16/24 | 0/10, y se cae | **20/24** |
| Trampas | 6/14 | — | **9/14** |
| Total | 22/38 | — | **29/38** |
| Tiempo por orden | mediana 17 ms | 3 a 8 s | **mediana 9,5 s**; la primera, 29 s |
| Carga | — | 2,6 s + 15,6 s el prefijo | 55 a 60 s, sin caché de pesos |
| Memoria máxima | 90 MB | 923 MB | **2,74 GB**, sin caché de pesos |
| Descarga | 0 | 530 MB | **2,6 GB** |

Motores: Gemma 3 1B con MediaPipe 0.10.35 y `GemmaLanguageModel`; Gemma 4 E2B
con LiteRT-LM 0.20.1 y `LiteRtLanguageModel`, en CPU.

**Gemma 3 1B, descartado.**
- No sigue el formato: contesta en lenguaje natural («What's nearby | This place
  serves pizza!») en vez de con una herramienta.
- Una vez entró en bucle («This one – This one – …»).
- MediaPipe se cae con SIGSEGV en `OutputStreamObserver::Notify`, al usar una
  referencia JNI inválida. Pasó tras diez frases en una ejecución, y antes de la
  primera en otra. Con la app depurable, CheckJNI detiene el proceso en el
  mismo punto.
- **La app usa el mismo `GemmaLanguageModel`**, así que es un riesgo también
  fuera del banco.

**Gemma 4 E2B es el primero que entiende la intención**:
- «forget the coffee, what's around here» → `what_is_nearby`
- «basta con le chiese, portami alla fontana» → `take_me_there` Trevi
- «non voglio mangiare, dimmi cosa c'è qui intorno» → `what_is_nearby`
- «no more stories for now please» → `stop`

Falla en otros casos:
- «sigue contando» → `tell_me_about`
- «non fermarti, continua» → `stop`
- «tell me about this stop» → otro lugar
- «che bel tempo oggi eh» → `tell_me_about`

**La gramática y Gemma 4 se complementan.** La gramática acierta «sigue
contando», «non fermarti» y «qué es eso de la plaza», que es justo donde Gemma 4
falla. Juntos acertarían 13 de las 14 trampas.

**La frase que diría no vale para decirla en voz alta**: contesta en inglés a
frases en italiano o español («Routing you to Castel Sant'Angelo…»).

**¿Es tolerable el peso?**
- **Disco:** la descarga de 2,6 GB es asumible como descarga opcional por wifi,
  del tamaño de un mapa sin conexión. Además hace falta la caché de pesos de
  XNNPack, de tamaño sin medir: no cupo en los 270 MB que quedaban libres en
  el emulador.
- **Memoria:** 2,74 GB sin caché. Con caché los pesos se leen del disco a
  demanda, y Google da 1,7 GB de pico en CPU.
- **Tiempo:** 9,5 s por orden no sirve para voz. El asistente de Pleos corta a
  los 7 s. Dos causas:
  - LiteRT-LM vuelve a leer el prefijo, unos 700 tokens, en cada orden;
  - son cuatro núcleos emulados, compartidos con el navegador de Pleos.

**Decisión provisional:**
- La gramática contesta al instante solo cuando la orden es inequívoca; lo demás
  pasa al modelo.
- El modelo es Gemma 4 E2B, descargado al primer uso y no dentro del APK.
- Solo decide la orden. Lo que se dice sale del `Phrasebook`.
- Antes de integrarlo:
  - reutilizar el prefijo entre órdenes, o acortarlo;
  - probar la GPU;
  - preguntar a 42dot cuánta RAM y cuánto almacenamiento tiene una app, y si
    hay acceso a GPU o NPU.

  El emulador no puede medir el SoC real (posiblemente un Snapdragon SA8255).

## Resultado (2026‑12‑06, segunda medida): la gramática y Gemma 4 juntos

Lo que hace ahora la app (`--es model hybrid`):
- la gramática contesta al instante;
- pasan al modelo solo las frases que no entiende y las que llevan una negación
  o un cambio de idea (`Ambiguity`): «forget…», «basta con…», «no me…»,
  «invece…»;
- del modelo solo cuenta la herramienta: corta en la barra y no escribe la frase.

Gemma 4 lee el prefijo una vez (`runPrefill` y `Session.clone()`, que LiteRT-LM
0.20.1 sí tiene), con 2048 tokens de contexto y la caché de pesos en disco.
Medido en el mismo emulador, ya con `/data` de 12 GB:

| | Gramática | Gemma 4 E2B solo | **Gramática + Gemma 4** |
|---|---|---|---|
| Frases normales | 19/24 | 22/24 | **24/24** |
| Trampas | 8/14 | 9/14 | **11/14** |
| Total | 27/38 | 31/38 | **35/38** |
| Tiempo por orden | mediana 21 ms | mediana 4,4 s | **mediana 23 ms** |
| Las que van al modelo | — | todas | 12 de 38: de 1,8 a 4 s, una de 8,9 s |
| Carga | — | 3 a 5 s, con la caché ya hecha | igual |
| Memoria máxima | 80 MB | 1,57 GB | 1,49 GB |

- **La caché de pesos lo cambia todo.** Sin ella, la carga eran 55 a 60 s y la
  memoria 2,7 GB. Con ella, la primera carga son 9 s y las siguientes de 3 a 5 s,
  con 1,5 GB.
- **Leer el prefijo una vez** baja la mediana de Gemma 4 de 9,5 a 4,4 s. Cortar
  en la barra, sin redactar la frase, la deja en 2 a 3 s.
- **La gramática también mejoró**, de 22 a 27, con cinco arreglos que salieron
  de aquí:
  - «castel» es castillo;
  - el plural italiano solo cambia o→i, a→e y e→i: «posto» buscaba correos;
  - «andiamo in…» es ir;
  - «don't stop» y «non fermarti» son seguir, no callar;
  - «this stop» es la parada, no la orden de callar.
- **Fallan 3**:
  - «tell me about this stop» → otro lugar, en la gramática;
  - «cosa c'è dentro il castello» → pregunta qué hacer, en la gramática;
  - «no me cuentes más de la fuente, llévame al castillo» → contar en vez de
    ir, en el modelo.
- **Con contexto de 1024 tokens**, las peticiones en italiano no cabían junto al
  prefijo: `FAILED_PRECONDITION: prefill work group size exceeds available state
  entries`, y la respuesta salía vacía en milisegundos.

En la app, Gemma 4:
- se baja desde Ajustes («Entender frases complejas · Descargar 2,6 GB»), con
  reanudación y comprobación de espacio;
- corre en su propio proceso (`:llm`, `LanguageModelService`): si el sistema lo
  mata por memoria o se cae el código nativo, la app y la narración siguen;
- se espera un máximo de 7 s; si tarda más, vale lo que entendió la gramática.

## Resultado (2026‑12‑06, tercera medida): con el foco y la lista que faltaban

**Las medidas anteriores salieron sin contexto.** `Case.memory()` creaba la
memoria con `apply { focus?.let { focusOn(it) }; listed(listed) }`. Dentro de
`apply`, `focus` y `listed` son los de la memoria, vacíos, no los del caso. Ni la
gramática ni el modelo sabían qué sonaba ni qué se acababa de enumerar.
«el tercero», «il secondo» y «this stop» fallaban por eso.

Arreglado eso, y con tres cambios en la gramática y en la mezcla:
- tras un cambio de idea, si la última parte de la frase no lleva otro, la lee
  la gramática y no se pregunta al modelo (`Ambiguity.settled`): «olvida los
  museos, llévame al Coliseo»;
- «dentro» e «inside» piden la historia del sitio nombrado;
- lo que sigue al destino («instead», «invece», «por favor») no es parte del
  nombre que se busca.

| | Gramática | Gemma 4 E2B solo | **Gramática + Gemma 4** |
|---|---|---|---|
| Frases normales | 21/24 | 23/24 | **24/24** |
| Trampas | 10/14 | 11/14 | **14/14** |
| Total | 31/38 | 34/38 | **38/38** |
| Tiempo por orden | mediana 13 ms | mediana 4 s | **mediana 25 ms** |
| Las que van al modelo | — | todas | 6 de 38: de 1,9 a 7,2 s |
| Memoria máxima | — | 1,58 GB | 1,48 GB |

- La columna «Gramática» es la gramática sola, sin la lectura de la última
  parte: esa vive en la mezcla (`LayeredIntentResolver`).
- La etiqueta «por el modelo» cuenta ahora las veces que se le pregunta de
  verdad. Antes se deducía y marcaba frases que contestaba la gramática.
- Gemma 4 solo falla en «va bene basta così grazie» (sí, en vez de callar), «no
  me cuentes más de la fuente, llévame al castillo» (contar), «qué es eso de la
  plaza» (qué hay cerca) y «non fermarti, continua» (callar). La gramática acierta
  las cuatro, y en la mezcla no llegan al modelo.

## Límites

- Ni un teléfono ni el emulador son el coche. Sirven para comparar los modelos
  entre sí, no para prometer tiempos en Pleos.
- Con `--es model gemma4` las frases no pasan antes por la gramática, así que
  al modelo se le exige más que en la app. `hybrid` es lo que hace la app.
