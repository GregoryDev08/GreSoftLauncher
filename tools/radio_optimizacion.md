# Optimización aplicada a la radio (8227L, 1 GB de RAM)

Todo es reversible desde adb (`adb connect 192.168.0.102:5555`).

## Qué se cambió
- Animaciones de ventana y transición en 0 (antes 0.5), animador en 0.5.
- Escaneo permanente de Wi‑Fi y Bluetooth desactivado.
- Paquetes desactivados (ninguno es necesario para la radio, el Bluetooth ni la navegación):
  `com.google.android.googlequicksearchbox` (app Google, consumía ~10 % de CPU),
  `com.mediatek.mtklogger`, `com.mediatek.mtklogger.proxy` (registros de depuración),
  `com.android.wallpaperbackup`, `com.android.sharedstoragebackup`, `com.android.companiondevicemanager`,
  `com.android.bluetoothmidiservice`, `com.mediatek.calendarimporter`, `com.android.soundrecorder`,
  `com.android.htmlviewer`.
- GreSoft Launcher fijado como pantalla de inicio predeterminada.

## Cómo deshacerlo
```
adb shell pm enable com.google.android.googlequicksearchbox   (y cada paquete de la lista)
adb shell settings put global window_animation_scale 0.5
adb shell settings put global transition_animation_scale 0.5
adb shell settings put global wifi_scan_always_enabled 1
adb shell pm clear-home   (o elegir otro inicio al pulsar Home)
```

## Lo que NO se tocó a propósito
Servicios `com.jancar.*`, `com.autochips.*`, `com.mediatek` de núcleo, `com.android.phone`, Google Play Services
(los necesitan Waze y Maps), Play Store, y las apps instaladas por ti (Spotify, Waze, WhatsApp, Facebook Lite, Xender…).
