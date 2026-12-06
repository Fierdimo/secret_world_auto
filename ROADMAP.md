# ROADMAP

Versión 0.5, actualizada el 2026‑12‑03.

> Cambios respecto a 0.4: con el **emulador oficial v2.1.0** en el Mac ya se
> conocen los límites de la plataforma ([docs/PLEOS-EMULATOR-V210.md](docs/PLEOS-EMULATOR-V210.md)),
> así que la hoja de ruta pasa de spikes a **fases de producto**. La fase 0 de la
> 0.4 está cerrada o superada; su detalle queda en el historial de git.
>
> - **Navegación**: NaviHelper oficial, funcionando de punta a punta, pero solo en
>   Corea del Sur.
> - **Voz**: la de Pleos en inglés y español; la propia en italiano.
> - **Escucha**: la propia. La de Pleos funciona, pero aún no se puede publicar.
> - **IA**: ninguna. Pleos retiró su LLM y el propio pesa demasiado.
>   *(2026‑12‑06: Gemma 4 E2B, a descargar, para lo que la gramática no
>   entiende. Ver fase 3.)*
> - **Fuera Connect Waterfall**: ya no hace falta un PC.

Supuesto para las estimaciones: **1 desarrollador Android a tiempo completo**,
con apoyo editorial para el contenido.

---

## Dónde estamos

**Una app completa que funciona en el emulador oficial de Pleos**, por tacto y
por voz: lugares alrededor, fichas con su historia narrada, búsquedas,
itinerarios sugeridos o a mano, «Mis itinerarios», ajustes y traspaso de la ruta
al navegador de Pleos. Se adapta a los dos huecos de pantalla. La demo para
teléfono sigue existiendo, con su voz, escucha y LLM propios.

Lo que todavía no demuestra: que funcione **en un coche de verdad**, en marcha, y
**fuera de Corea**.

### La decisión que va antes que las fases

**¿En qué mercado se lanza?** El navegador de Pleos solo calcula rutas en Corea
y no se sabe cuándo habrá App Market en Italia, España o Latinoamérica; el
contenido y los idiomas apuntan a Europa. Las fases 1 y 2 sirven para cualquier
mercado. La 3 y la 5 dependen de esta respuesta y del contenido piloto. Ver
[docs/OPEN-QUESTIONS.md](docs/OPEN-QUESTIONS.md).

---

## Fase 1 — Base publicable · 2–3 semanas · *en curso*

Todo depende de nosotros. Deja la app lista para publicar en cuanto 42dot
conteste.

- [x] **Fuera lo que no se puede publicar** *(2026‑12‑03)*: los clientes del LLM
      y de la voz hechos a partir del bytecode de la caas (la licencia prohíbe
      descompilar el SDK) y el permiso `LLM_SERVICE`. Pleos check pasa a la build
      `pleosDebug`: el APK de publicación ya no lo lleva, verificado.
- [x] **Modo conducción real** *(2026‑12‑03)*: restricciones de interfaz, marcha y
      velocidad del coche por la vía estándar de Android Automotive
      (`CarVehicleSource`). El Vehicle SDK de Pleos para terceros no da velocidad
      ni marcha. *Comprobado en el emulador que se conecta y arranca en
      «detenido»; el paso a «conduciendo» no se puede simular en él (ver
      [PLEOS-EMULATOR-V210](docs/PLEOS-EMULATOR-V210.md)) y queda cubierto por
      pruebas unitarias.*
- [x] **NaviHelper completo** *(2026‑12‑03)*: la llegada que avisa el navegador
      cuenta como llegar a la parada; si no encuentra ruta, la app lo dice.
      *Comprobado el aviso de ruta imposible desde Cartagena. Falta la llegada:
      el emulador no puede simular un trayecto.*
- [x] **Navegador a elegir** *(2026‑12‑06)*: en los ajustes, Pleos (por
      defecto, por NaviHelper, sin cambios) o cualquier otro instalado que abra
      destinos (`geo:`, `google.navigation:`, Waze, Organic Maps). *Comprobado
      en el emulador con Organic Maps y el mapa del Lacio: la ruta en coche
      desde el Coliseo al Panteón sale hecha. Sirve para probar fuera de Corea.*
- [x] **Voz italiana** *(2026‑11‑25)*: ya no se rompe con números que empiezan
      por cero.
- [x] **Documentación** *(2026‑12‑03)*: [PLEOS-EMULATOR-V210](docs/PLEOS-EMULATOR-V210.md)
      nueva; [PLEOS-TEST](docs/PLEOS-TEST.md), [OPEN-QUESTIONS](docs/OPEN-QUESTIONS.md),
      [PLEOS-SDK-SURFACE](docs/PLEOS-SDK-SURFACE.md),
      [NAVIGATION-AND-MAP-DECISIONS](docs/NAVIGATION-AND-MAP-DECISIONS.md) y
      [PLAN](PLAN.md), al día.
- [x] Probar en el emulador *(2026‑12‑03, reinstalado)*: conexión con el coche y
      aviso de ruta imposible. La marcha no se puede simular en esta imagen.
- [x] **Interfaz según el modo** *(2026‑12‑06)*: revisada pantalla a pantalla
      en el emulador con el coche simulado. Sin animaciones al conducir, la
      ficha cerrada venga de donde venga, y «Mis itinerarios» y la vista del
      itinerario con los mismos límites que la lista. Ver
      [docs/DRIVING-RESTRICTIONS.md](docs/DRIVING-RESTRICTIONS.md).
- [ ] Licencia de la voz italiana (M‑AILABS) para uso comercial.

**Hito 1**: un APK de publicación limpio, con la conducción y la navegación
reales del coche.

## Fase 2 — Experiencia en el coche · 4–6 semanas · *en curso*

- [x] **Interfaz para conducir** *(2026‑12‑03)*: la app declara la optimización
      contra distracción (sin ella, el sistema la bloquea al moverse) y la
      categoría audio, y aplica las restricciones que manda el coche: lista de 3,
      sin filtros, sin ajustes ni edición de itinerarios, sin ficha larga y sin
      animaciones. Ver [docs/DRIVING-RESTRICTIONS.md](docs/DRIVING-RESTRICTIONS.md).
      *Falta probarlo con la marcha real del coche.*
- [x] Los controles del simulador, fuera de la build de publicación.
- [x] **Zonas sin conexión** *(2026‑12‑03)*: la primera vez que se pasa por una
      zona con red se guardan sus sitios y textos, sus fotos, las búsquedas
      rápidas y el mapa del radio de acción. Ver
      [docs/OFFLINE-ZONES.md](docs/OFFLINE-ZONES.md).
- [x] **Zonas sin conexión de un itinerario** *(2026‑12‑03)*: al empezarlo, las
      de sus paradas y del camino, hasta 14 zonas (~55 km).
- [x] **Servidores de OpenStreetMap configurables** *(2026‑12‑03)*: búsqueda,
      rutas y mapa se cambian en `local.properties`, sin tocar el código. Ver
      [docs/OSM-SERVERS.md](docs/OSM-SERVERS.md).
- [ ] **Elegir los servidores** propios o de pago: los públicos no aguantan un
      producto. Decisión de negocio, según el mercado.
- [x] **Gramática ampliada, primera vuelta** *(2026‑12‑03)*: unas 260 maneras
      corrientes de pedir cada orden en inglés, español e italiano
      (`VoiceParaphraseTest`); 103 no se entendían y ahora sí, sin cambiar lo
      que ya se entendía. Es lo que sustituye al LLM.
- [ ] Segunda vuelta con las frases de conductores reales, cuando haya pruebas en
      coche: el registro `SWVoiceInput` dice qué se oyó.
- [x] La maniobra de OSRM en bruto («depart right…») fuera de la tarjeta de ruta
      *(2026‑11‑18, `0cbb133`)*: la tarjeta dice solo adónde se va y cuánto falta.

**Hito 2**: un recorrido completo en el emulador, con la app junto al navegador,
sin red en una zona ya visitada.

## Fase 3 — Asistente · 3–5 semanas · *según 42dot*

- [x] **Gemma 4 en el dispositivo, detrás de la gramática** *(2026‑12‑06)*: se
      baja desde los ajustes (2,6 GB) y atiende lo que la gramática no entiende
      o puede entender al revés —negaciones y cambios de idea—, con un máximo de
      7 s. Corre en su propio proceso. En el banco, 38 de 38 frases, 6 de ellas
      por el modelo; mediana 25 ms. Ver [spikes/llm-bench](spikes/llm-bench/README.md).
      *Falta saber cuánta RAM y almacenamiento tiene el coche: en el emulador
      ocupa 1,5 GB y compite con Pleos.*
- [ ] Si Gleo Interface está disponible: `assets/schema.json` con tres funciones
      (planificar un itinerario, contar un lugar, llevar a él) y su revisión.
- [ ] Si no: un modelo en la nube, solo para lo que la gramática no entiende,
      con revisión de privacidad.
- [ ] Si se puede publicar la escucha de Pleos: usarla en inglés y español y
      quitar 103 MB del APK.

**Hito 3**: lo que la gramática no entiende tiene respuesta.

## Fase 4 — Cuenta y acceso · 3–4 semanas

- [ ] Vinculación por código corto o QR.
- [ ] Sincronización de favoritos e itinerarios con el móvil.
- [ ] Nivel gratuito por lugares y desbloqueo con la suscripción existente
      (modelo A de [docs/MONETIZATION.md](docs/MONETIZATION.md)).
- [ ] Analítica propia, sin SDK de atribución.

**Hito 4**: candidata a publicación según [SPEC.md §7](SPEC.md).

## Fase 5 — Homologación y publicación · 3–4 semanas

- [ ] Pruebas en coche real o devbox: en marcha, llegada a paradas, pantalla
      partida, sin cobertura.
- [ ] Auditoría de distracción y de permisos.
- [x] Licencias y créditos: Wikipedia y el autor de cada foto en la ficha,
      OpenStreetMap en lo que viene de una búsqueda, y la lista completa en
      Ajustes. Queda confirmar la licencia de la voz italiana (arriba).
- [ ] Privacidad y consentimiento de ubicación y micrófono.
- [ ] Envío al App Market e iteración sobre la revisión.

**Hito 5**: app aprobada y publicada.

---

## Vista agregada

| Fase | Duración | Acumulado | Depende de |
|---|---|---|---|
| 1 · Base publicable | 2–3 sem | ~3 sem | Nada externo |
| 2 · Experiencia en el coche | 4–6 sem | ~9 sem | Normas de distracción |
| 3 · Asistente | 3–5 sem | ~14 sem | Respuesta de 42dot sobre Gleo |
| 4 · Cuenta y acceso | 3–4 sem | ~18 sem | Backend actual |
| 5 · Homologación | 3–4 sem | **~5 meses** | Devbox, mercado y contenido |

## La ruta crítica no es el código

El **contenido** —unos 200 lugares escritos para ser oídos, de 60 a 90 s cada
uno, en los idiomas del mercado elegido— corre en paralelo a todas las fases y no
depende del desarrollo. Si no está, la fase 5 no cierra aunque el software
funcione.

En paralelo también, la conversación con Hyundai/42dot y la de negocio
([docs/B2B-STRATEGY.md](docs/B2B-STRATEGY.md)).

## Después de la v1

1. **Android Auto**, reutilizando `:core:domain` casi entero.
2. Pantallas de pasajero traseras.
3. Venta dentro del coche con la pasarela de Pleos, si el revenue share compensa.
4. **CarPlay**, como capa Swift dentro de la app iOS actual.
5. Comisión sobre servicios del vehículo: carga y aparcamiento.

Ver [docs/PLATFORM-STRATEGY.md](docs/PLATFORM-STRATEGY.md).
