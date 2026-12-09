# GreSoft Launcher

![GreSoft Launcher](docs/preview.jpg)

Launcher Android nativo, ligero y modular desarrollado por **GreSoft Automotive** para radios Android automotrices **Jancar** (Android 7.1+, `minSdk 25`).

## Funciones principales

- **Pantalla principal nativa** (`WebHomeActivity` + `PctLayout`): diseño proporcional con tema Día/Noche automático según las luces reales del vehículo (`LightsMonitor` vía Binder a `com.jancar[...]
- **Minimapa offline** (`MiniMap`): `osmdroid` + `Mapsforge` 100% sin conexión usando `/sdcard/osmdroid/ecuador.map`.
- **Clima resiliente** (`Weather`): Open-Meteo por GPS y catálogo offline de ciudades de Ecuador (sin depender de geolocalización por IP), con caché de 7 días y pronóstico por horas.
- **Reproductor unificado** (`NowPlaying` + `JancarMedia`): carátulas, progreso con onda interactiva (`WaveformProgressView`) y controles para Spotify/apps (`NotificationListenerService`), reproducción inteligente y recuperación de portadas.
- **Telemetría, Odómetro y SCV** (`Odometer`, `SpeedVolume`, `LoudnessInit`, `FuelBarView`):
  - Velocímetro analógico/digital, lectura de voltaje de batería (`ICar`), TRIP reiniciable, control de combustible y recordatorio de cambio de aceite.
  - **SCV**: compensación automática de volumen por velocidad conectada directamente al amplificador Jancar (`IAudio`).
  - Activación automática de *Loudness* al encender y despertar de ACC.
- **Asistente de voz modular** (`VoiceAnnouncer`): selección de conductor al encender/despertar, saludo por voz con hora, clima, estado del vehículo y *autoplay* automático de su fuente musical preferida.
- **Calendario y reportes** (`CalendarDialog`, `MonthlyReportExporter`): notas diarias, feriados, *Pico y Placa* de Quito y exportación mensual de estadísticas en PNG (`1920x1080`).
- **Nube y actualizaciones OTA** (`RemoteManager`, `ApkFileProvider`, `SettingsDialog`): sincronización de licencia, configuración remota, descarga de packs `.zip`, instalación OTA de nuevos APKs y gestión avanzada desde ajustes.

## Releases

Descarga la última versión publicada:

- **[GreSoft Launcher v9.3 — APK](https://github.com/GregoryDev08/GreSoftLauncher/releases/download/v9.3/GreSoftLauncher.apk)**
- [Ver release y notas de la versión](https://github.com/GregoryDev08/GreSoftLauncher/releases/tag/v9.3)
- [Ver todos los releases](https://github.com/GregoryDev08/GreSoftLauncher/releases)

## Compilar

No usa Gradle: [`build.sh`](build.sh) invoca directamente a `aapt2`, `javac`, `d8`, `zipalign` y `apksigner` (compatible con Linux, macOS y Windows Git Bash).

### Requisitos

| Herramienta | Versión |
|---|---|
| JDK | 17 o superior |
| Android SDK Platform | `android-33` |
| Android SDK Build-Tools | `36.0.0` (o superior) |
| Platform-Tools (`adb`) | Cualquiera (opcional para `install`) |

### Comandos

```sh
sh build.sh                                   # Genera build/GreSoftLauncher.apk
sh build.sh install                           # Compila e instala por USB con adb
RADIO=192.168.1.15:5555 sh build.sh install   # Instala por ADB Wi-Fi
```

Si existe `keys/gresoft.keystore`, `build.sh` firma automáticamente el APK con la llave de lanzamiento de GreSoft Automotive (también puedes sobreescribir `KEYSTORE`, `KEYSTORE_PASS` y `KEY_ALIAS` por variables de entorno).

---
Desarrollado por **Gregory Damián · GreSoft Automotive** (Ecuador) · `gtipan393@gmail.com`
