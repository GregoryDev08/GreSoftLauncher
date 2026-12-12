# Publicar una versión y avisar a los launchers

El launcher consulta la hoja de Google Sheets (Apps Script, `RemoteManager.DEFAULT_ENDPOINT`) cada 6 h y al abrir
Ajustes → Sistema. Con la respuesta guarda la versión disponible, muestra el aviso verde en el inicio y deja
descargar e instalar el APK desde Ajustes.

## 1. Preparar la versión
1. Sube `android:versionCode` (entero, siempre mayor) y `android:versionName` en `AndroidManifest.xml`.
2. `sh build.sh` → `build/GreSoftLauncher.apk` (ligero: las voces se descargan aparte).
   - `FULL_VOICES=1 sh build.sh` genera el APK grande con las dos voces dentro (para equipos sin internet).
3. Prueba en una radio (`adb install -r`), commit y `git tag v9.4`.

## 2. Publicar en GitHub
1. GitHub → Releases → *Draft a new release* → tag `v9.4` → sube `GreSoftLauncher.apk`
   (renómbralo, por ejemplo `GreSoftLauncher-9.4.apk`) → *Publish*.
2. Copia el enlace directo del APK, con esta forma:
   `https://github.com/GregoryDev08/GreSoftLauncher/releases/download/v9.4/GreSoftLauncher-9.4.apk`

## 3. Avisar desde la hoja
En la hoja, en la fila de configuración general (o la del vehículo), rellena:

| Campo | Ejemplo | Qué hace |
|---|---|---|
| `version_code` | `13` | Entero igual al `versionCode` del APK. Si es mayor al instalado, aparece el aviso. |
| `version_name` | `9.4` | Texto que se muestra. |
| `apk_url` | enlace del paso 2 | De dónde se descarga. |
| `notas` | `Mapa sin internet y voz GreSoft` | Novedades que se ven en Ajustes. |
| `mensaje` | `Feliz Navidad` | Aviso destacado en el inicio (se puede cerrar y no reaparece mientras no cambies el texto). |

El script de Apps Script debe devolver un JSON con `ota: {version_code, version_name, apk_url, notas}` y
`config: {mensaje, ...}` (es lo que ya lee `RemoteManager`). El launcher manda `id` (identificador del equipo) y
`v` (versión instalada), por eso la hoja también sirve de registro de vehículos.

## 4. Qué ve el usuario
- Banner verde arriba del inicio: «Nueva versión 9.4 disponible · toca para actualizar». La X lo oculta 24 h.
- Al tocarlo abre Ajustes → Sistema, que descarga el APK y abre el instalador de Android
  (el usuario debe permitir «instalar apps desconocidas» para GreSoft la primera vez).
- Si la hoja trae `mensaje`, se muestra en el mismo banner cuando no hay versión nueva.

## Firma
Todas las versiones deben ir firmadas con la misma llave (`keys/gresoft.keystore`, no se sube a git); si cambia,
Android no deja actualizar encima.

## Automático con GitHub Actions
`.github/workflows/publish-release.yml` avisa a la hoja cuando publicas un release: lee `versionCode` y
`versionName` de `AndroidManifest.xml`, toma el enlace del `.apk` adjunto y las notas del release, y los envía por
POST al Apps Script (`SHEETS_WEBHOOK_URL`, con la clave `SHEETS_WEBHOOK_TOKEN`). Con eso los pasos 3 y 4 de arriba
dejan de ser manuales. Requiere que el Apps Script tenga la acción `release` (ver `tools/sheets/`).
