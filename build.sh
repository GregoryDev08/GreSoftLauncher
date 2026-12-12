#!/bin/sh
# Compila el APK de GreSoft Launcher sin Gradle y opcionalmente lo instala por ADB.
#
#   sh build.sh            -> build/GreSoftLauncher.apk (produccion: armeabi-v7a + arm64-v8a)
#   DEV_X86=1 sh build.sh  -> incluye tambien lib/x86_64/ para probar en emulador x86_64
#   sh build.sh install    -> compila e instala con `adb install -r` (RADIO=<ip>:5555 para Wi-Fi)
#
# Variables opcionales:
#   DEV_X86                           1 para incluir librerias nativas x86_64 en el APK (por defecto 0)
#   ANDROID_HOME / ANDROID_SDK_ROOT   Ruta del Android SDK
#   ANDROID_PLATFORM                  Plataforma de compilacion (por defecto android-33)
#   BUILD_TOOLS                       Version de build-tools (por defecto la mas reciente)
#   JAVA_HOME                         JDK 17+ (por defecto javac en PATH o JBR de Android Studio)
#   KEYSTORE / KEYSTORE_PASS / KEY_ALIAS   Firma del APK (por defecto keys/gresoft.keystore)
set -e
cd "$(dirname "$0")"

MIN_SDK=21
TARGET_SDK=28
APK_NAME=GreSoftLauncher.apk

die() { echo "error: $*" >&2; exit 1; }

# ---------- Sistema operativo anfitrion ----------
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) WIN=1; EXE=.exe; BAT=.bat ;;
    *)                    WIN=0; EXE=;     BAT=     ;;
esac

# ---------- Android SDK ----------
SDK=${ANDROID_HOME:-$ANDROID_SDK_ROOT}
if [ -z "$SDK" ]; then
    for d in "$LOCALAPPDATA/Android/Sdk" "$HOME/Library/Android/sdk" "$HOME/Android/Sdk"; do
        [ -d "$d" ] && SDK=$d && break
    done
fi
[ -n "$SDK" ] && [ -d "$SDK" ] || die "Android SDK no encontrado. Define ANDROID_HOME (o ANDROID_SDK_ROOT)."
[ "$WIN" = 1 ] && command -v cygpath >/dev/null && SDK=$(cygpath -u "$SDK")

PLATFORM=${ANDROID_PLATFORM:-android-33}
JAR=$SDK/platforms/$PLATFORM/android.jar
[ -f "$JAR" ] || die "Falta $PLATFORM. Instalalo con: sdkmanager \"platforms;$PLATFORM\""

if [ -z "$BUILD_TOOLS" ]; then
    BUILD_TOOLS=$(ls "$SDK/build-tools" 2>/dev/null | sort -t. -k1,1n -k2,2n -k3,3n | tail -n 1)
fi
BT=$SDK/build-tools/$BUILD_TOOLS
[ -n "$BUILD_TOOLS" ] && [ -x "$BT/aapt2$EXE" ] \
    || die "Android build-tools no encontrados. Instalalos con: sdkmanager \"build-tools;36.0.0\""

# ---------- JDK 17+ ----------
if [ -n "$JAVA_HOME" ]; then
    JDK=$JAVA_HOME/bin
elif command -v javac >/dev/null 2>&1; then
    JDK=$(dirname "$(command -v javac)")
else
    for d in "/c/Program Files/Android/Android Studio/jbr" "/c/Program Files/Android/Android Studio1/jbr" \
             "/Applications/Android Studio.app/Contents/jbr/Contents/Home" "/opt/android-studio/jbr"; do
        [ -x "$d/bin/javac$EXE" ] && JDK=$d/bin && break
    done
fi
[ -n "$JDK" ] && [ -x "$JDK/javac$EXE" ] || die "Se requiere JDK 17+. Instalalo o define JAVA_HOME."
[ "$WIN" = 1 ] && command -v cygpath >/dev/null && JDK=$(cygpath -u "$JDK")
export JAVA_HOME="${JDK%/bin}"

JAVA_MAJOR=$("$JDK/javac$EXE" -version 2>&1 | sed -E 's/^javac ([0-9]+).*/\1/')
[ "$JAVA_MAJOR" -ge 17 ] 2>/dev/null || die "Se requiere JDK 17+ (encontrado: $("$JDK/javac$EXE" -version 2>&1))."

# ---------- Firma del APK (GreSoft keystore local o debug fallback en CI) ----------
if [ -z "$KEYSTORE" ] && [ -f "keys/gresoft.keystore" ]; then
    KEYSTORE="keys/gresoft.keystore"
    KEYSTORE_PASS=${KEYSTORE_PASS:-gresoft2026}
    KEY_ALIAS=${KEY_ALIAS:-gresoft}
else
    KEYSTORE=${KEYSTORE:-$HOME/.android/debug.keystore}
    KEYSTORE_PASS=${KEYSTORE_PASS:-android}
    KEY_ALIAS=${KEY_ALIAS:-androiddebugkey}
    if [ ! -f "$KEYSTORE" ]; then
        echo "Creando keystore de debug en $KEYSTORE"
        mkdir -p "$(dirname "$KEYSTORE")"
        "$JDK/keytool$EXE" -genkeypair -keystore "$KEYSTORE" -storepass "$KEYSTORE_PASS" \
            -keypass "$KEYSTORE_PASS" -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
            -dname "CN=GreSoft Automotive,O=GreSoft,C=EC"
    fi
fi

echo "SDK $SDK | $PLATFORM | build-tools $BUILD_TOOLS | JDK $JAVA_MAJOR | Keystore $KEYSTORE ($KEY_ALIAS)"

# ---------- osmdroid (minimapa offline) ----------
OSM_VERSION=6.1.18
OSM_AAR=libs/osmdroid-android-$OSM_VERSION.aar
OSM_JAR=libs/osmdroid-classes-$OSM_VERSION.jar
if [ ! -f "$OSM_JAR" ]; then
    command -v curl >/dev/null 2>&1 || die "Se requiere curl para descargar osmdroid."
    echo "Descargando osmdroid $OSM_VERSION"
    mkdir -p libs/_osm
    curl -fL -o "$OSM_AAR" \
        "https://repo1.maven.org/maven2/org/osmdroid/osmdroid-android/$OSM_VERSION/osmdroid-android-$OSM_VERSION.aar" \
        || die "No se pudo descargar osmdroid desde Maven Central."
    (cd libs/_osm && "$JDK/jar$EXE" xf "../osmdroid-android-$OSM_VERSION.aar" classes.jar) \
        || die "No se pudo extraer classes.jar del AAR de osmdroid."
    mv libs/_osm/classes.jar "$OSM_JAR"
    rm -rf libs/_osm
fi

# ---------- Sherpa-ONNX + Piper VITS (TTS neural offline) ----------
SHERPA_VERSION=1.12.40
SHERPA_AAR=libs/sherpa-onnx-$SHERPA_VERSION.aar
SHERPA_JAR=libs/sherpa-onnx-classes-$SHERPA_VERSION.jar
if [ ! -f "$SHERPA_AAR" ]; then
    command -v curl >/dev/null 2>&1 || die "Se requiere curl para descargar sherpa-onnx."
    echo "Descargando sherpa-onnx $SHERPA_VERSION"
    mkdir -p libs
    curl -fL -o "$SHERPA_AAR" \
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$SHERPA_VERSION/sherpa-onnx-$SHERPA_VERSION.aar" \
        || die "No se pudo descargar sherpa-onnx."
fi
if [ ! -f "$SHERPA_JAR" ]; then
    mkdir -p libs/_sherpa
    (cd libs/_sherpa && "$JDK/jar$EXE" xf "../sherpa-onnx-$SHERPA_VERSION.aar" classes.jar) \
        || die "No se pudo extraer classes.jar de sherpa-onnx."
    mv libs/_sherpa/classes.jar "$SHERPA_JAR"
    rm -rf libs/_sherpa
fi

# Cachea las 4 librerias nativas (.so) para armeabi-v7a, arm64-v8a y x86_64 desde sherpa-onnx AAR
SHERPA_NATIVE_DIR=libs/native
NEED_NATIVE_EXTRACT=0
for abi in armeabi-v7a arm64-v8a x86_64; do
    for so in libonnxruntime.so libsherpa-onnx-c-api.so libsherpa-onnx-cxx-api.so libsherpa-onnx-jni.so; do
        [ -f "$SHERPA_NATIVE_DIR/$abi/$so" ] || NEED_NATIVE_EXTRACT=1
    done
done
if [ "$NEED_NATIVE_EXTRACT" = "1" ]; then
    echo "Extrayendo y cacheando librerias nativas Sherpa-ONNX (armeabi-v7a, arm64-v8a, x86_64)"
    python -c 'import zipfile, os
abis = ("armeabi-v7a", "arm64-v8a", "x86_64")
sos = ("libonnxruntime.so", "libsherpa-onnx-c-api.so", "libsherpa-onnx-cxx-api.so", "libsherpa-onnx-jni.so")
with zipfile.ZipFile("'"$SHERPA_AAR"'", "r") as aar:
    for abi in abis:
        for so in sos:
            src = "jni/" + abi + "/" + so
            dst = os.path.join("'"$SHERPA_NATIVE_DIR"'", abi, so)
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            with open(dst, "wb") as f:
                f.write(aar.read(src))
' || die "No se pudieron extraer las librerias nativas (.so) de $SHERPA_AAR."
fi

# kotlin-stdlib requerido por OfflineTts.class
KOTLIN_VERSION=1.9.24
KOTLIN_JAR=libs/kotlin-stdlib-$KOTLIN_VERSION.jar
if [ ! -f "$KOTLIN_JAR" ]; then
    command -v curl >/dev/null 2>&1 || die "Se requiere curl para descargar kotlin-stdlib."
    echo "Descargando kotlin-stdlib $KOTLIN_VERSION"
    curl -fL -o "$KOTLIN_JAR" \
        "https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/$KOTLIN_VERSION/kotlin-stdlib-$KOTLIN_VERSION.jar" \
        || die "No se pudo descargar kotlin-stdlib."
fi

# commons-compress para descomprimir voces .tar.bz2 offline en Ajustes
COMPRESS_VERSION=1.21
COMPRESS_JAR=libs/commons-compress-$COMPRESS_VERSION.jar
if [ ! -f "$COMPRESS_JAR" ]; then
    command -v curl >/dev/null 2>&1 || die "Se requiere curl para descargar commons-compress."
    echo "Descargando commons-compress $COMPRESS_VERSION"
    curl -fL -o "$COMPRESS_JAR" \
        "https://repo1.maven.org/maven2/org/apache/commons/commons-compress/$COMPRESS_VERSION/commons-compress-$COMPRESS_VERSION.jar" \
        || die "No se pudo descargar commons-compress."
fi

# Classpath de javac y librerias para d8
SEP=:
CP_JAR=$JAR
if [ "$WIN" = 1 ]; then
    SEP=";"
    command -v cygpath >/dev/null && CP_JAR=$(cygpath -w "$JAR")
fi

CP_LIBS=""
D8_LIBS=""
for j in libs/*.jar; do
    [ -f "$j" ] || continue
    jp=$j
    [ "$WIN" = 1 ] && command -v cygpath >/dev/null && jp=$(cygpath -w "$j")
    CP_LIBS="$CP_LIBS$SEP$jp"
    D8_LIBS="$D8_LIBS $j"
done

# ---------- Compilacion ----------
rm -rf build && mkdir -p build/gen build/classes build/dex build/native/lib

# Prepara assets/ reescribiendo "jar:" -> "assets:" en los temas de Mapsforge
ASSET_ARGS=""
if [ -d assets ]; then
    rm -rf build/assets-pkg
    cp -r assets build/assets-pkg
    # Las voces Piper (~50 MB) ya no viajan dentro del APK: se descargan desde Ajustes o el aviso del inicio.
    # FULL_VOICES=1 sh build.sh genera el APK grande con las dos voces incluidas (uso sin internet).
    if [ "$FULL_VOICES" != "1" ]; then rm -rf build/assets-pkg/voices; fi
    for t in build/assets-pkg/mapsforge/*.xml; do
        if [ -f "$t" ]; then
            sed 's#"jar:#"assets:#g' "$t" > "$t.tmp" && mv "$t.tmp" "$t"
        fi
    done
    ASSET_ARGS="-A build/assets-pkg"
fi

"$BT/aapt2$EXE" compile --dir res -o build/res.zip
"$BT/aapt2$EXE" link -I "$JAR" --manifest AndroidManifest.xml \
    --min-sdk-version $MIN_SDK --target-sdk-version $TARGET_SDK \
    $ASSET_ARGS \
    --java build/gen -o build/unsigned.apk build/res.zip

"$JDK/javac$EXE" -nowarn -Xlint:-options --release 8 -encoding UTF-8 \
    -classpath "$CP_JAR$CP_LIBS" -d build/classes \
    $(find src build/gen -name '*.java')

# Las clases se empaquetan en un jar: la lista completa excede el largo maximo de linea de comandos en Windows
(cd build/classes && "$JDK/jar$EXE" cf ../classes.jar .)
"$BT/d8$BAT" --min-api $MIN_SDK --lib "$JAR" --output build/dex build/classes.jar $D8_LIBS

(cd build/dex && "$JDK/jar$EXE" uf ../unsigned.apk classes.dex)

# Empaqueta librerias nativas (.so) cacheadas sin compresion en lib/
# Por defecto solo armeabi-v7a + arm64-v8a; con DEV_X86=1 incluye tambien x86_64 para emulador.
DEV_X86=${DEV_X86:-0}
python -c 'import zipfile, os, sys
dev_x86 = sys.argv[1] == "1"
abis = ["armeabi-v7a", "arm64-v8a"] + (["x86_64"] if dev_x86 else [])
sos = ("libonnxruntime.so", "libsherpa-onnx-c-api.so", "libsherpa-onnx-cxx-api.so", "libsherpa-onnx-jni.so")
print("ABIs nativas empaquetadas:", ", ".join(abis))

src, tmp = "build/unsigned.apk", "build/unsigned_fixed.apk"
with zipfile.ZipFile(src, "r") as zin, zipfile.ZipFile(tmp, "w") as zout:
    for item in zin.infolist():
        data = zin.read(item.filename)
        item.filename = item.filename.replace("\\", "/")
        zout.writestr(item, data, compress_type=item.compress_type)
    for abi in abis:
        for so in sos:
            full = os.path.join("'"$SHERPA_NATIVE_DIR"'", abi, so)
            arc = "lib/" + abi + "/" + so
            zout.write(full, arc, compress_type=zipfile.ZIP_STORED)
os.replace(tmp, src)
' "$DEV_X86"

"$BT/zipalign$EXE" -p -f 4 build/unsigned.apk build/aligned.apk
"$BT/apksigner$BAT" sign --ks "$KEYSTORE" --ks-pass "pass:$KEYSTORE_PASS" --ks-key-alias "$KEY_ALIAS" \
    --out "build/$APK_NAME" build/aligned.apk

echo "APK: build/$APK_NAME"

if [ "$1" = "install" ]; then
    ADB=$SDK/platform-tools/adb$EXE
    [ -x "$ADB" ] || die "adb no encontrado. Instalalo con: sdkmanager \"platform-tools\""
    if [ -n "$RADIO" ]; then
        "$ADB" connect "$RADIO" >/dev/null 2>&1 || true
        "$ADB" -s "$RADIO" install -r "build/$APK_NAME"
    else
        "$ADB" install -r "build/$APK_NAME"
    fi
fi
