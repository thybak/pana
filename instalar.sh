#!/usr/bin/env bash
set -euo pipefail
cd "$HOME/Repos/Pana"
[[ -f app/build.gradle.kts && -f model.sh && -f README.md && ! -L README.md ]] || { echo "No encuentro el proyecto Pana" >&2; exit 1; }
stage=$(mktemp -d .pana-install.XXXXXXXX)
trap 'rm -rf "$stage"' EXIT
cat > "$stage/README.md" <<'PANA_FILE'
# Pana · Android 0.2.0

Asistente de voz en español para Android 12 o superior (ARM64 y x86_64). Vosk reconoce el habla en el dispositivo. La previsión del tiempo se obtiene de Open-Meteo. Pana funciona sin Google Play Services. Comprueba las alarmas en Reloj antes de confiar en ellas.

## Compilar y probar con Distrobox

En Linux x86_64 necesitas Bash, Podman sin privilegios, Distrobox y conexión a Internet para las descargas iniciales. En Fedora puedes instalar las herramientas que falten con `sudo dnf install podman distrobox`. Ejecuta el resto como usuario normal desde la raíz de Pana.

```bash
cd ~/Repos/Pana
bash pana.sh check
```

1. El script crea el contenedor dedicado `pana-android` con Debian 12 y OpenJDK 17. Si ya existe, comprueba su etiqueta antes de reutilizarlo. No instala herramientas Android en Fedora.
2. Dentro del contenedor descarga Gradle 9.1.0 y Android Command-line Tools. Comprueba el SHA-256 de Gradle y el SHA-1 del ZIP de herramientas para detectar errores de descarga.
3. Revisa las licencias que muestre `sdkmanager`. Si las aceptas, instalará la plataforma Android 36, Build Tools 36.0.0 y Platform Tools con ADB. Si interrumpes la instalación, repite el comando.
4. `model.sh` descarga el modelo español Vosk 0.42 de Alpha Cephei si falta. Valida el ZIP descargado e imprime su SHA-256. Antes de distribuir el APK, verifica el modelo con una fuente de confianza y conserva su licencia Apache 2.0. Gradle lo empaqueta en el APK y la aplicación lo extrae al primer uso.
5. Gradle ejecuta `:app:testDebugUnitTest`, `:app:assembleDebug` y `:app:lintDebug`. Con `--continue` intenta terminar las tareas independientes aunque alguna falle. Comprueba el resultado final de Gradle, ya que el APK puede existir aunque falle una prueba.

| Comando | Resultado |
| --- | --- |
| `bash pana.sh test` | 66 comprobaciones de órdenes, bloqueo y favoritos, y una prueba de previsión durante el cambio de hora de Madrid |
| `bash pana.sh build` | `app/build/outputs/apk/debug/app-debug.apk` |
| `bash pana.sh lint` | `app/build/reports/lint-results-debug.html` |
| `bash pana.sh gradle :app:testDebugUnitTest --rerun-tasks` | Fuerza la repetición de las pruebas. Abre `app/build/reports/tests/testDebugUnitTest/index.html` |
| `bash pana.sh shell` | Terminal del contenedor con el SDK y Gradle configurados |

El código y los resultados se comparten con el anfitrión. Las herramientas, las preferencias de Android y la caché de Gradle persisten en `~/.local/share/pana-android/`. El ZIP de Vosk queda en la raíz del proyecto. Si Gradle busca otro SDK, comprueba si `local.properties` contiene una ruta `sdk.dir` ajena al contenedor. Para parar el entorno usa `distrobox stop pana-android`. Para recrearlo, detenlo, ejecuta `distrobox rm pana-android` y repite `bash pana.sh check`. Esto conserva el directorio compartido y la clave de depuración.

## Probar en GrapheneOS

Las pruebas unitarias usan datos simulados y no abren el micrófono. Para validar el audio y las acciones externas, activa la depuración USB, conecta el teléfono, desbloquéalo y autoriza el ordenador.

```bash
bash pana.sh adb devices -l
bash pana.sh adb install -r app/build/outputs/apk/debug/app-debug.apk
bash pana.sh adb shell am start -W -S -n es.pana.local/es.pana.Main
```

Si aparece `unauthorized`, revisa el aviso del teléfono. Si no aparece ningún dispositivo, comprueba el cable de datos y los permisos USB de Fedora. La instalación con `-r` requiere una firma compatible. Desactiva la depuración al terminar.

## Desarrollo e integración continua

La aplicación usa Kotlin, Jetpack Compose y Material 3. Android Gradle Plugin 9.0.1 integra Kotlin 2.2.10. Mantén alineada la versión del plugin de Compose en `gradle/libs.versions.toml`. El módulo `app/build.gradle.kts` define las arquitecturas, el SDK y la preparación del modelo.

- `Main.kt` gestiona permisos, preferencias y acciones externas. `PanaScreen.kt` contiene la interfaz.
- `Listen.kt` controla el servicio, la notificación y la síntesis. `Capture.kt` procesa audio PCM mono de 16 bits a 16 kHz en bloques de 1.600 muestras.
- `Command.kt` interpreta órdenes y comprueba el bloqueo. `Favorite.kt` valida el contacto. `Weather.kt` consulta y formatea la previsión.

En GitHub Actions, **Pana Android** ejecuta las pruebas unitarias y genera el artefacto `pana-debug` al recibir cambios en `main` o al lanzarlo manualmente. El flujo no ejecuta Lint ni publica versiones. La firma de depuración puede variar entre ejecuciones.

## Uso

1. Prueba primero por texto. Escribe «abre música» (MetroList), «abre vídeos» (NewPipe), «pon un temporizador de diez minutos», «alarma a las 07:30» o «qué tiempo hace en París». Reloj puede pedir confirmación. Comprueba el resultado en Reloj. Las alarmas usan formato de 24 horas, sin fechas ni recurrencia.
2. Guarda un alias sencillo, teléfono internacional con + y/o usuario de Telegram. Di «llama a mamá», «llama a mamá por WhatsApp» o «llama a mamá por Telegram». Se confirma y abre el marcador o el chat de la app oficial. No se pulsa llamar. Los paquetes alternativos y los nombres extranjeros pueden fallar. No hay búsqueda difusa. La normalización elimina tildes y convierte ñ en n.
3. Pulsa Escuchar, concede permisos, vuelve a pulsar y espera a que indique Escuchando. Habla y deja un silencio. Se procesa la primera frase completa. El fin de ventana descarta audio incompleto. La acción ASSIST abre la pantalla, no activa el micrófono por sí sola.
4. Prueba el modo de dos minutos. Di «hola pana qué tiempo hace en París» seguido, sin pausa intermedia. Vosk transcribe todo localmente y el analizador exige el prefijo en una misma frase. Termina con la primera orden reconocida, al tocar la notificación o al agotar el tiempo. No arranca al encender el teléfono. El límite empieza tras cargar el modelo y enrutar audio. El servicio tiene un margen de 44 segundos para preparación y respuesta.
5. Con Shokz emparejados, habilita el perfil de llamadas y marca Exigir micrófono Bluetooth antes de iniciar. Usa un solo auricular conectado. Se elige el primer dispositivo SCO o BLE de comunicación, sin identificar la marca. Se descartan muestras durante el cambio de ruta y se verifica el tipo de entrada por bloque. Si falla se interrumpe. Sin marcar la casilla decide Android. La conexión de voz puede afectar la música y el multipunto. Al liberar el micro se restablece el modo normal. Android elige por dónde sale la síntesis, incluso por el altavoz.
6. Para probar con pantalla apagada instala y selecciona un motor TTS de confianza con voz española offline. Marca la opción de lectura, inicia los dos minutos, espera a Escuchando, bloquea y pide el tiempo. La casilla autoriza a cualquiera que se oiga a consultar la previsión de cualquier localidad durante la sesión. Sin voz local compatible puede quedar en silencio. El motor es externo y recibe el texto meteorológico. Puedes quitarle red en GrapheneOS.

## Límites de confianza

- El móvil desbloqueado con Pana visible acepta órdenes de cualquier voz durante la sesión. No hay identificación de hablante ni protección ante grabaciones. Las llamadas requieren además interacción. Si necesitas garantizar identidad, añade BiometricPrompt por acción sensible antes de ampliar permisos.
- Pantalla apagada o bloqueo de teclado impiden abrir apps, marcador, alarmas y temporizadores. Solo se permite el tiempo con autorización previa. Con pantalla encendida y otra app encima se descartan órdenes. Se evalúa al despachar y se comprueba de nuevo antes de abrir una actividad. No se encolan órdenes pendientes al desbloquear.
- No se solicita acceso a la agenda, ubicación, accesibilidad ni permiso de llamada directa. El favorito se guarda en preferencias privadas, sin cifrado adicional y sin copia de seguridad habilitada. La app no guarda grabaciones ni historial. Una sesión activa mantiene CPU y micrófono, por lo que este diseño no sirve para escucha permanente.
- Di o escribe «tiempo en París» o «¿va a llover en Buenos Aires?». Sin localidad, Pana pide repetir la orden con el lugar y no hace ninguna consulta. No guarda una ubicación predeterminada ni usa GPS. Open-Meteo recibe la IP, el nombre de lugar reconocido tras «en» y, en una segunda consulta, las coordenadas del primer resultado. No recibe el audio. Comprueba el lugar indicado en la respuesta si hay nombres repetidos. Las tres horas siguientes se muestran en hora local del lugar. Revoca Red a Pana para probar sin meteorología. La navegación a otros servicios utiliza apps externas.
- El modo meteorológico con bloqueo puede revelar la zona configurada en voz alta. El estado de la sesión no se conserva al recrear la pantalla. Detén la sesión desde la notificación antes de cambiar opciones.

## Validación física y siguientes pasos

Para medir el rendimiento, usa el mismo teléfono, tipo de compilación, permisos y volumen. Separa la primera extracción del modelo de las aperturas posteriores. Registra el tamaño del APK, el tiempo de arranque con `adb shell am start -W -S -n es.pana.local/es.pana.Main` y la memoria con `adb shell dumpsys meminfo es.pana.local` en reposo y durante la escucha. Repite las mediciones y compara medianas.

Compara con la misma frase, primero sin auriculares y luego con Shokz. Prueba desconectar a mitad, bloquear antes de acabar una frase, sonido multimedia, modo avión y micrófono desactivado. Verifica que desaparezca el indicador de micro al terminar y que vuelva la calidad de música. Comprueba alarmas y temporizadores en la app de destino. Mide aciertos de 20 frases por ruta, falsas activaciones en conversaciones, tiempo hasta respuesta y consumo con igual duración y pantalla apagada. Para valorar uso diario compara reposo, escucha por botón y sesiones repetidas. No extrapoles dos minutos a un día entero.

Prioridad siguiente: botón del auricular con asistente predeterminado si el firmware lo permite, detector de palabra dedicado y solo entonces ASR. Para temporizadores bloqueados, diseñar temporizador propio con notificación, cancelación y límites de abuso. Valorar un servicio VoiceInteractionService si se necesita asistencia detrás de otras apps.

Para Obtainium incrementa versionCode, genera un APK release firmado con la misma clave privada en cada versión (Android Studio → Generate Signed Bundle / APK), conserva la clave fuera del repo y adjunta el APK a una GitHub Release con tag. Configura Obtainium con la URL del repositorio. Usa un repositorio público solo tras revisar datos locales y licencias. El artefacto de Actions es para pruebas.

## Referencias

- https://developer.android.com/kotlin/first
- https://developer.android.com/develop/ui/compose/first
- https://developer.android.com/build/releases/agp-9-0-0-release-notes
- https://github.com/DicioTeam/dicio-android
- https://alphacephei.com/vosk/models y https://github.com/alphacep/vosk-android-demo
- https://developer.android.com/develop/background-work/services/fgs/service-types
- https://developer.android.com/develop/connectivity/bluetooth/ble-audio/overview
- https://developer.android.com/guide/components/intents-common
- https://open-meteo.com/en/docs · https://creativecommons.org/licenses/by/4.0/
PANA_FILE
cat > "$stage/pana.sh" <<'PANA_FILE'
#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
box=pana-android
if [[ ${1:-} != --inside ]]; then
    case ${1:-check} in
        check|test|build|lint|shell|adb|gradle) ;;
        *) echo "Uso: bash pana.sh [check|test|build|lint|shell|adb ...|gradle ...]" >&2; exit 2 ;;
    esac
    export DBX_CONTAINER_MANAGER=podman
    if ! podman container exists "$box"; then
        podman info >/dev/null
        distrobox create --yes --name "$box" --image docker.io/library/debian:bookworm \
            --additional-packages "openjdk-17-jdk-headless ca-certificates curl unzip libstdc++6 zlib1g libusb-1.0-0" \
            --additional-flags "--label es.pana.android=1"
    fi
    if [[ $(podman inspect --type container --format '{{ index .Config.Labels "es.pana.android" }}' "$box") != 1 ]]; then
        echo "Ya existe otro contenedor llamado $box. Revisa podman ps -a." >&2
        exit 1
    fi
    exec distrobox enter --name "$box" --clean-path -- bash "$PWD/pana.sh" --inside "$@"
fi
shift
[[ ${CONTAINER_ID:-} == "$box" && $(uname -m) == x86_64 ]] || exit 1
base=$HOME/.local/share/pana-android
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$base/sdk" GRADLE_USER_HOME="$base/gradle-home" ANDROID_USER_HOME="$base/android"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$JAVA_HOME/bin:$base/gradle-9.1.0/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
mkdir -p "$ANDROID_HOME/cmdline-tools" "$ANDROID_USER_HOME" "$GRADLE_USER_HOME"
tmp=$(mktemp -d "$base/tmp.XXXXXXXX")
trap 'rm -rf "$tmp"' EXIT
download() {
    curl -fsSL --retry 3 --proto '=https' --proto-redir '=https' "$1" -o "$tmp/$2"
}
if [[ ! -x $base/gradle-9.1.0/bin/gradle ]]; then
    download https://services.gradle.org/distributions/gradle-9.1.0-bin.zip gradle.zip
    (cd "$tmp" && echo 'a17ddd85a26b6a7f5ddb71ff8b05fc5104c0202c6e64782429790c933686c806  gradle.zip' | sha256sum -c -)
    unzip -q "$tmp/gradle.zip" -d "$tmp"
    mv -T "$tmp/gradle-9.1.0" "$base/gradle-9.1.0"
fi
if [[ ! -x $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager ]]; then
    download https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip tools.zip
    (cd "$tmp" && echo '5fdcc763663eefb86a5b8879697aa6088b041e70  tools.zip' | sha1sum -c -)
    unzip -q "$tmp/tools.zip" -d "$tmp"
    mv -T "$tmp/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi
if [[ ! -f $ANDROID_HOME/platforms/android-36/android.jar || ! -x $ANDROID_HOME/build-tools/36.0.0/aapt2 || ! -x $ANDROID_HOME/platform-tools/adb ]]; then
    sdkmanager --sdk_root="$ANDROID_HOME" 'platforms;android-36' 'build-tools;36.0.0' platform-tools
    [[ -f $ANDROID_HOME/platforms/android-36/android.jar && -x $ANDROID_HOME/build-tools/36.0.0/aapt2 && -x $ANDROID_HOME/platform-tools/adb ]] || {
        echo 'SDK incompleto. Revisa las licencias y la conexión.' >&2; exit 1
    }
fi
action=${1:-check}
if (( $# )); then shift; fi
case "$action" in
    shell) bash --norc -i; exit ;;
    adb) adb "$@"; exit ;;
esac
bash model.sh
case "$action" in
    check) gradle :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --continue --stacktrace ;;
    test) gradle :app:testDebugUnitTest ;;
    build) gradle :app:assembleDebug ;;
    lint) gradle :app:lintDebug ;;
    gradle) gradle "$@" ;;
    *) exit 2 ;;
esac
PANA_FILE
bash -n "$stage/pana.sh"
if ! cmp -s README.md "$stage/README.md" && [[ $(sha256sum README.md | cut -d' ' -f1) != c4eef84839dacdf9e0ce52c07012588f894340222577a137a37fad122be7d4fe ]]; then
    echo "README.md ha cambiado. No se ha modificado el proyecto." >&2; exit 1
fi
if [[ -L pana.sh ]] || { [[ -e pana.sh ]] && ! cmp -s pana.sh "$stage/pana.sh"; }; then
    echo "Ya hay otro pana.sh. No se ha modificado el proyecto." >&2; exit 1
fi
chmod 755 "$stage/pana.sh"
mv -T "$stage/pana.sh" pana.sh
mv -T "$stage/README.md" README.md
echo "README.md y pana.sh instalados en $PWD. Para repetir la validación usa bash pana.sh check."
bash pana.sh check
