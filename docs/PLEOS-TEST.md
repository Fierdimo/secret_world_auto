# Testing Secret World Auto on the Pleos emulator

This guide covers installing the official **Pleos Connect Emulator v2.1.0**,
installing the app, and what to check. It runs on a Mac with Apple Silicon or
on a Windows or Linux PC. Connect Waterfall is no longer needed.

Measured results and background are in
[PLEOS-EMULATOR-V210.md](PLEOS-EMULATOR-V210.md) (Spanish).

## 1. What you need

| | Requirement |
|---|---|
| Computer | A Mac with Apple Silicon, or a Windows or Linux PC with hardware virtualization enabled |
| Memory | 16 GB of RAM recommended. The emulator takes 4 GB, and on an 8 GB Mac it cannot run while you compile |
| Disk | About 25 GB free: the download is 4.7 GB and the unpacked image 18 GB |
| Software | Android Studio with Android Emulator and Platform-Tools (`adb`) |
| Network | Internet in the emulator: the map, the catalogue and the Pleos navigation need it |

## 2. Installing the emulator

Follow Pleos's guide ("Installing and Running Pleos Connect Emulator"): in
Android Studio, *SDK Manager › SDK Update Sites*, add the Pleos system image
repository, install the API 34 image, and create an **Automotive** device with
**cold boot**, **4 GB of RAM** and a **2560 × 1440** screen.

If you already have another Pleos emulator installed, note that the SDK Manager
installs this one in the same folder and replaces it.

## 3. Starting it

Start it from the command line, not from Device Manager. Both extra steps
matter:

```bash
emulator -avd <your_avd_name> -gpu host -no-snapshot \
  -dns-server 8.8.8.8,1.1.1.1 -allow-host-audio
adb emu avd hostmicon
```

- `-dns-server`: on some networks the Pleos navigation app cannot reach its
  servers without it, and never loads its map.
- `adb emu avd hostmicon`: without it, the emulator's microphone records
  silence.

Wait 2–3 minutes after the home screen appears: the platform unpacks its speech
models in the background, and tests run earlier fail for no real reason.

## 4. Installing the app

There are two builds of the Pleos version:

| Build | For | Includes |
|---|---|---|
| `app-pleos-release.apk` | Trying the app | The app only |
| `app-pleos-debug.apk` | Diagnosing the platform | The app plus **Pleos check**, a test screen |

```bash
adb install -r app-pleos-release.apk
```

The app opens in the emulator's user 10. Grant location, microphone and vehicle
speed when asked, or from the command line:

```bash
for p in android.permission.ACCESS_FINE_LOCATION android.permission.RECORD_AUDIO android.car.permission.CAR_SPEED; do
  adb shell pm grant --user 10 com.secretworld.auto.pleos $p
done
```

## 5. What to check

The emulator's car is fixed in **South Korea**, and the Pleos navigation app
only calculates routes there. To try navigation, put the app's position in
Seongnam:

```bash
adb emu geo fix 127.0947 37.4127
```

| Area | How | Expected |
|---|---|---|
| Places | Open the app | Places around you, as a list and on the map |
| Voice | Select a place and press ▶ | English and Spanish: Pleos's voice. Italian: the app's own voice |
| Listening | Say "Secret, show me restaurants" | The restaurant list. Speak close to the microphone, in a quiet room |
| Itinerary | *My itineraries › + Suggested* | Two questions, an animation and a proposal to save or start |
| Navigation | Select a place in Korea and press the arrow | The Pleos navigation app comes to the front and starts guidance |
| Navigation outside Korea | The same from Cartagena or Rome | The app says the car's navigation couldn't find a route |
| Small slot | Drag the divider between the two apps | The app fits the narrow window |

## 6. Pleos check

In the debug build, **Pleos check** tests the platform's services one by one
and shows each error as it is:

```bash
adb shell am start --user 10 -n com.secretworld.auto.pleos/com.secretworld.auto.PleosCheckActivity --es run all
adb logcat -s SWCheck
```

The buttons run each part separately: **TTS** (English, Spanish and Korean),
**STT** (speak when `stt ready` appears), **NAV** (a route to 42dot in Seoul)
and **OWN** (the app's own Italian voice).

## 7. What to send back

- What you heard and saw at each step in section 5.
- The `SWCheck` log from `=== RESULT` to `=== END`.
- For anything unexpected, the log from that moment:
  `adb logcat -d -s SWVoice SWVoiceInput SWPleos SWPleosNavi SWVehicle > log.txt`
