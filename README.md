# Pana para Android

Asistente de voz en español para Android 12 o superior (ARM64 y x86_64). TinyASR reconoce el habla en el dispositivo sin conexión. La previsión del tiempo se obtiene de Open-Meteo. Pana funciona sin Google Play Services. Comprueba los avisos en el teléfono antes de confiar en ellos.

## Manual de usuario

Puedes escribir órdenes y escuchar desde la aplicación sin cambiar el asistente de Android. Si quieres invocar Pana desde el sistema o iniciar la escucha al conectar los auriculares con el móvil bloqueado, configúralo como asistente predeterminado. Las llamadas con confirmación por voz en segundo plano son experimentales.

### 1. Instalar Pana

1. En [Obtainium](https://github.com/ImranR98/Obtainium), pulsa **Añadir aplicación** y pega la URL del repositorio de Pana (la página principal de GitHub). Obtainium detectará el APK firmado de **Releases**. Pulsa **Instalar** y, si Android lo pide, permite a Obtainium instalar aplicaciones de otras fuentes. Usa esa misma entrada para las actualizaciones.
2. Si prefieres instalar a mano, descarga `Pana-X.Y.Z.apk` desde **Releases** y ábrelo en el teléfono. El archivo `.apk.sha256` permite comprobar la descarga con `sha256sum -c`. No necesitas depuración USB.

**Si ya tienes una compilación de depuración de Pana**, la primera versión firmada usa el mismo identificador (`es.pana.local`) con otra firma. Android no permite actualizarla encima: revisa los avisos pendientes antes de desinstalarla, ya que perderás los datos locales. Puedes instalar [Pana (pruebas)](#instalación-aislada-de-pruebas) junto a la versión de Releases.

**Si actualizas desde una versión con el reloj interno de Pana**, vuelve a crear sus alarmas y temporizadores pendientes en la aplicación Reloj **antes de actualizar**. Los avisos internos dejarán de funcionar tras la actualización. Los que ya estén en Reloj se conservan.

### 2. Activar el asistente de Android

1. Abre **Pana** o **Pana (pruebas)**, según la copia que hayas instalado. En **Ajustes → Privacidad y permisos** puedes conceder **Micrófono** y activar las notificaciones de Pana. Si el canal **Sesión de voz** ya existe, comprueba que también esté activado.
2. En **Ajustes → Activación → Elegir asistente de Android**, recuerda qué asistente tenías, elige la misma copia de Pana y confirma. Si el selector no aparece, busca «asistente digital» en los ajustes de Android y revisa las aplicaciones predeterminadas de ese perfil.
3. Vuelve a **Activación** y comprueba que aparece **Pana es tu asistente**. Elegirlo no inicia una escucha continua. Pana desactiva el envío del contexto de pantalla y las capturas a su sesión.
4. Configura uno o ambos controles en **Activación**:
   - **Botón de encendido:** en Pixel, busca **Sistema → Gestos → Mantener pulsado el botón de encendido** en Android y elige **Asistente digital**, si está disponible. En otros móviles busca «botón lateral» o «botón de encendido». La pulsación corta sigue controlando la pantalla.
   - **Gesto de auriculares:** asigna la función de asistente de voz en la app o los ajustes del fabricante. En los Shokz OpenFit 2+, actívala en la app Shokz y mantén pulsada la zona táctil. Si Android pregunta qué aplicación usar para la orden de voz, elige Pana. Cada accesorio decide qué gestos ofrece.
5. Con el móvil desbloqueado y Pana sin escuchar, abre el control que quieres comprobar y pulsa **Probar activación**. Acciona solo ese control. Si llega una solicitud en 15 segundos, Pana lo indica sin abrir el micrófono. Cierra la prueba, vuelve a invocar a Pana, espera la señal y di una orden **sin saludo**. Tienes hasta 12 segundos. Puedes detener la sesión desde la app o la notificación.

La compatibilidad con el móvil bloqueado, con la pantalla apagada y con el micrófono de los auriculares depende del sistema y del accesorio. La prueba comprueba la entrega de una solicitud al asistente; para comprobar el audio, haz otra invocación fuera de la prueba. El gesto de auriculares es independiente de la escucha automática al conectarlos.

### 3. Usar Reloj con el móvil en el bolsillo

En **Ajustes → Alarmas y temporizadores**, activa **Crear en segundo plano** para que Pana envíe directamente los temporizadores y las alarmas con una hora clara. Para hacerlo sin desbloquear, activa también **Permitir también con la pantalla bloqueada**. Las dos opciones vienen desactivadas. El envío directo requiere que Android haya conectado a esta instalación de Pana como asistente y que Reloj acepte órdenes por voz. Al actualizar, se conservan las autorizaciones si ya habías elegido el envío por voz a Reloj.

- **Si hay dos horas posibles**, como al decir «avísame a las siete», Pana te pregunta por voz aunque uses el modo de tonos. Di «la primera» o «la segunda» para elegir, o «no» (también «cancela») para descartar la alarma. Si no se aclara la hora por voz, puedes elegirla desde la notificación.
- **Si el envío directo está desactivado o no está disponible**, Pana indica el motivo. Si Android no ha conectado con Pana, detén la escucha y vuelve a elegir esa misma instalación en **Elegir asistente de Android**. Si ya figura seleccionada, elige **Ninguno** y después vuelve a elegir Pana. Para revisar la orden a mano, desbloquea y toca la notificación en 60 segundos. Si la hora ya es clara, tocar el aviso envía la solicitud. Para descartarla, pulsa **Detener** o deja que caduque.
- Cualquier voz que llegue al micrófono durante la escucha podría crear avisos. Desactivar el envío en segundo plano también desactiva la autorización con bloqueo.

### 4. Probar con los Shokz u otros auriculares

1. Empareja los auriculares, habilita **Llamadas** en sus ajustes Bluetooth y desconéctalos. En **Ajustes → Activación**, activa **Activar «Hola Pana» al conectar auriculares de llamadas** y concede **Dispositivos cercanos**. Esta opción inicia una espera sin límite y puede activarse con otros manos libres, incluido el del coche.
2. Para probar el envío con bloqueo, comprueba las dos casillas del paso 3. Bloquea el teléfono, apaga la pantalla y conecta los auriculares. Espera unos segundos. Di «Hola Pana», espera la doble señal y di «Temporizador de un minuto». **Esta prueba crea un aviso real.**
3. Si no usas respuestas habladas, **tres tonos** indican que Reloj confirmó la solicitud y **dos tonos** que solo se conoce el envío. Si tienes dudas, revisa Reloj antes de repetir la orden para evitar duplicados.
4. Desconecta los auriculares. La sesión automática debe terminar y el temporizador debe seguir en Reloj. Comprueba que suena y detenlo. También puedes parar la escucha con **Detener** en la notificación.

Este recorrido de conexión funcionó en GrapheneOS (API 37) con Shokz OpenFit 2+ y Reloj del sistema. En la prueba inicial se asignó el rol mediante ADB. También se verificó la selección manual desde los ajustes de Android en una prueba posterior. La validación física del gesto táctil de los Shokz y del botón de encendido sigue pendiente. Si la escucha no empieza al conectar, consulta [Inicio con auriculares Bluetooth](#inicio-con-auriculares-bluetooth).

### 5. Desactivar la integración

Detén la sesión y desactiva el inicio con auriculares, las llamadas por voz y **Crear en segundo plano**. En **Elegir asistente de Android** vuelve al asistente anterior o elige **Ninguno**. Si hace falta, cambia la aplicación predeterminada desde los ajustes del sistema. Los avisos se gestionan en Reloj. Detener la escucha no los cancela.

## Escucha en segundo plano

1. En **Ajustes → Activación → «Hola Pana»** elige 2, 15 o 60 minutos o **Sin límite**. Activa **Volver a esperar** para encadenar órdenes. Las opciones se guardan para la próxima sesión. Para oír la previsión en segundo plano autoriza su lectura en **Privacidad y permisos**. En **Voz y respuestas**, usa **Comprobar voz local** y **Probar voz**. Si el motor no ofrece español, abre los ajustes de voz de Android y selecciona otro que incluya español sin conexión. Si faltan los datos de voz, descárgalos desde el motor. Comprueba el volumen multimedia.
2. Vuelve al inicio y pulsa **Esperar «Hola Pana»**. Concede micrófono y notificaciones. Espera la señal breve y el estado **Esperando «Hola Pana»** antes de cambiar de app o bloquear. Si no ves la notificación, comprueba el canal **Sesión de voz** en Android.
3. Di «Hola Pana» y haz una pausa. Espera la doble señal y di «qué tiempo hace en París» dejando un silencio al final. La ventana es de hasta 12 segundos desde que se reconoce el saludo; en modo híbrido incluye la conexión del micrófono Bluetooth. También puedes probar todo seguido. El volumen, la vibración y la ruta de audio pueden afectar a las señales.
4. Toca la notificación para volver a Pana o ejecutar la acción indicada si hay una orden pendiente o **Detener** para cerrar la sesión. Con repetición se vuelve a esperar el saludo después de cada respuesta. El límite es compartido entre turnos. Sin repetición termina tras una orden. No se reinicia al arrancar el móvil. Para una orden directa usa **Escuchar una orden** sin saludo.

Con la pantalla desbloqueada, Pana muestra avisos breves tras las órdenes de voz. La notificación de sesión sigue disponible para detener la escucha o abrir la aplicación indicada.

Si Pana reconoce el saludo pero no entiende la orden, emite un tono de error. También lo oirás si se agotan los 12 segundos para hablar. El ruido sin saludo no recibe respuesta. Activa **Leer respuestas, errores y confirmaciones por voz** para oír si Reloj ha confirmado la solicitud, si Pana solo ha podido enviarla o si tienes que revisar la orden. Si falla la voz local, los avisos ordinarios usan tonos y las llamadas por voz se cancelan. La autorización del tiempo en segundo plano sigue siendo independiente.

Mientras Pana espera «Hola Pana», también puedes pulsar **Escuchar una orden** en la app o usar el gesto del asistente, el botón de encendido configurado para ello o el gesto de unos auriculares compatibles. Espera la doble señal y di la orden directamente. Esto también funciona durante la espera automática al conectar auriculares. Se mantienen los ajustes, la repetición y el plazo de la sesión en curso. Los gestos dependen de que Android o el accesorio entreguen la invocación.

Por defecto se contrastan dictado y detector de saludo. Si activas **Usar un solo reconocedor durante la espera** en **Avanzado**, solo funciona el dictado local y necesita reconocer «Hola Pana» completo. Esto reduce el trabajo por bloque de audio pero puede cambiar los aciertos. Se reutiliza el modelo entre turnos y se libera el micrófono durante consultas, reproducción y confirmaciones. No identifica al hablante y puede confundir expresiones parecidas. La espera mantiene la CPU y el micrófono activos.

### Inicio con auriculares Bluetooth

Activa **Activar «Hola Pana» al conectar auriculares de llamadas** y concede los permisos de micrófono, dispositivos cercanos y notificaciones. Conecta los auriculares después. La opción responde a la conexión del perfil de llamadas Bluetooth clásico (HFP). Encender el Bluetooth, conectar solo audio multimedia o usar exclusivamente LE Audio no activa esta función.

- Con Pana visible y el móvil desbloqueado, se inicia la espera. Como asistente activo, Pana también intenta iniciar la escucha en segundo plano o con bloqueo. Si no está activo como asistente o el inicio se rechaza, toca la notificación **Auriculares conectados**. Android puede pedir desbloquear. Mantén habilitado también el canal **Sesión de voz**.
- Esta sesión repite la espera sin límite. Usa la opción **Micrófono al conectar auriculares**, que inicialmente está en **Auriculares Bluetooth**. El inicio manual conserva sus propios ajustes de micrófono, duración y repetición. Al desconectar los auriculares o desactivar la opción se detiene la sesión automática. Si la detienes manualmente, espera a la siguiente conexión para volver a iniciarla.
- Prueba con un solo dispositivo de llamadas. También puede activarse al conectar un manos libres del coche. Cualquier voz que llegue al micrófono puede dar órdenes. Android elige la salida de audio.

### Escuchar música mientras Pana espera

- Elige **Teléfono** para usar el micrófono del móvil o **Híbrido (experimental)** para usarlo durante la espera y cambiar al micrófono Bluetooth tras un «Hola Pana» separado o una activación por gesto o botón durante la espera. Con cualquiera de los dos, Pana no activa el perfil de llamadas durante la espera. Si llevas el móvil guardado, puede costar más detectar el saludo.
- En modo híbrido, espera la doble señal antes de dictar la orden. Si dices la orden en la misma frase que el saludo, Pana la reconoce con el micrófono del móvil y solo necesita Bluetooth si debe escuchar una confirmación por voz.
- Al iniciar una **orden directa** desde la app, el dispositivo o el gesto de los auriculares con Pana en reposo, **Híbrido** usa el micrófono Bluetooth si hay auriculares de llamadas y el del móvil si no los hay. Si Pana selecciona Bluetooth y la ruta falla o se pierde, la escucha se interrumpe. **Híbrido** y **Auriculares Bluetooth** necesitan el permiso de **Dispositivos cercanos**. La espera automática al conectar los auriculares tiene su propio ajuste de micrófono.
- Activa **Pausar la reproducción al activar Pana** para solicitar una pausa temporal al reconocer «Hola Pana» o al iniciar la escucha directa desde la app, el dispositivo o los auriculares. Pana mantiene la pausa hasta terminar de responder, incluso si hay un error, se agota el tiempo o hay que confirmar una llamada. La pausa y la reanudación dependen del reproductor. Si Pana envía la solicitud de llamada, Android gestiona el audio a partir de ese momento.

Para comprobarlo, compara la misma pista con Pana detenido y en espera, primero con **Teléfono** y luego con **Híbrido**. Invoca también al asistente con el botón de los auriculares y comprueba que la pista se pausa antes de dictar y se recupera al terminar. Prueba con el móvil guardado y bloqueado, con una orden válida, otra que falle y una llamada cancelada en la confirmación. Si pruebas una llamada real, comprueba que la música no se oye al marcar y que el reproductor la recupera al colgar. Comprueba también que una pista que ya estaba en pausa no empieza al acabar la orden.

Para comprobar la entrada en **Híbrido**, inicia una orden directa desde cada control con los auriculares de llamadas conectados. Comprueba que el estado indica **Bluetooth · Di tu orden** y que Pana reconoce la voz con el móvil alejado. Repite sin auriculares: el estado debe indicar el micrófono del móvil. Si desconectas los auriculares durante la captura, la orden debe interrumpirse. Oír un tono en los auriculares solo confirma la salida de audio.

## Qué ocurre con otra aplicación abierta o la pantalla bloqueada

- **Tiempo** requiere su propia autorización. La consulta puede salir por el altavoz. Una voz marcada como local por el motor puede necesitar una descarga previa.
- **Abrir aplicaciones, revisar chats o preparar el marcador** requiere desbloquear y tocar la notificación de sesión en 60 segundos. Para WhatsApp y Telegram se confirma el chat en Pana. Cuando se abre el marcador, revisa el número y pulsa **Llamar**. Desbloquear por sí solo no ejecuta nada. Las llamadas telefónicas con confirmación por voz tienen su propia opción.
- **Alarmas y temporizadores** se gestionan en la aplicación Reloj del dispositivo. Con Pana visible y el móvil desbloqueado, Pana envía la orden directamente. Cuando haga falta revisarla en segundo plano, desbloquea el móvil y toca la notificación en un plazo de 60 segundos. Pana pide a Reloj que programe sin mostrar otra pantalla, pero depende de la app instalada. El aviso de envío no garantiza que Reloj haya aceptado la orden. Para el envío manos libres, sigue el paso 3 del manual.

### Llamadas telefónicas con confirmación por voz

1. En **Ajustes → Llamadas y contactos**, activa **Permitir llamadas con confirmación por voz en segundo plano** y concede el permiso para llamar. Si también quieres llamar con el móvil bloqueado o la pantalla apagada, activa **Permitir llamadas también con el móvil bloqueado**. Ambas opciones están desactivadas inicialmente y se aplican al iniciar una nueva sesión.
2. Configura un alias con teléfono o concede acceso a **Agenda**. Con la escucha iniciada y Pana en segundo plano, di «Hola Pana, llama a Ana»; si invocaste el asistente para una sola orden, omite «Hola Pana».
3. Espera a que termine la pregunta «¿Llamo a Ana?». Responde «sí» o «no», sin repetir el saludo. También puedes seguir diciendo «confirmo» o «cancela». Tienes hasta ocho segundos, limitados por el tiempo restante de la sesión. TinyASR puede tardar unos tres segundos de silencio en dar por terminada una respuesta tan corta. La pregunta usa una voz local aunque la lectura de respuestas esté desactivada. El silencio o una frase no reconocida cancelan la llamada.

Si hay varios destinos o falta un permiso para llamar, se usa la revisión manual. Con Pana visible y el móvil desbloqueado sigue abriéndose el marcador. WhatsApp y Telegram conservan su propio flujo de confirmación. Android gestiona la llamada, puede mostrar un selector de SIM y no garantiza que la llamada se conecte.

Por defecto, enviar la llamada termina la sesión. Para recuperar la escucha, activa **Reanudar «Hola Pana» después de las llamadas** y concede el permiso de estado del teléfono. Se aplica a las sesiones con **Volver a esperar** y a las iniciadas al conectar auriculares, cuando confirmas la llamada con el móvil bloqueado o la pantalla apagada. Pana libera el micrófono durante la llamada y vuelve a esperar el saludo si detecta que la marcación o la conversación ha terminado y queda tiempo en la sesión. También funciona al colgar mientras está marcando si Android comunica ese estado. Si cancelas el selector de SIM o el intento termina sin actividad telefónica detectable, Pana finaliza la sesión. Decir «no» antes del envío mantiene la espera habitual en las sesiones con repetición.

## Pruebas por orden

Di «avísame a las seis de la tarde», «despiértame a medianoche» o «pon una alarma para las dieciocho treinta» para crear una alarma. Con horas ambiguas Pana ofrece las dos posibilidades en pantalla o, si está autorizado el envío en segundo plano, por voz. El formato escrito 06:00 es inequívoco.

Para un temporizador, di «avísame en cinco minutos» o «pon un temporizador de cinco minutos». Ambas formas admiten «media hora» y «un cuarto de hora».

Prueba primero por texto, luego con el botón y por último con «Hola Pana». Mantén Pana visible y el teléfono desbloqueado salvo para la prueba de segundo plano.

| Orden | Resultado que comprobar |
| --- | --- |
| Qué tiempo hace en París | Lugar y previsión. Sin localidad debe pedirla. |
| Avísame en diez minutos | Comprueba que Reloj inicia diez minutos o pide confirmación. |
| Avísame a las siete y media | Elige 07:30 o 19:30 antes de abrir Reloj. Verifica la alarma y cancélala tras la prueba. |
| Abre música / abre vídeos | Se abre MetroList / NewPipe si está instalada. |
| Llama a Ana | Concede acceso a contactos. Si hay varios números elige uno. Comprueba el número en el marcador y sal sin llamar. |
| Llama a Ana por WhatsApp | Confirma el número internacional y comprueba el chat en la app oficial. |
| Llama a mamá por Telegram | Configura antes el alias y usuario sin @ en Ajustes. Se abre el chat tras confirmar. |

Prueba también «hola», «hola para» y una orden sin saludo durante la espera. No deberían activar el asistente. Con otra app abierta, prueba la previsión con lectura autorizada. Prueba después «avísame en un minuto» y «avísame a las siete de la mañana», primero con otra app abierta y luego con el móvil bloqueado y las dos autorizaciones activadas: comprueba que Reloj recibe un único aviso por orden sin tocar la notificación. Repite con «avísame a las siete»: con las respuestas habladas desactivadas, prueba elegir por voz, decir «no» o guardar silencio. Comprueba que solo se crea un aviso si eliges una hora y que al decir «no» tampoco se ofrece revisión manual. Con **Crear en segundo plano** desactivado, comprueba que la orden caduca al ignorar la notificación.

La agenda se consulta por palabras completas del nombre visible, sin distinguir tildes. El alias local es opcional y tiene prioridad para el canal configurado. Los nombres extranjeros pueden fallar. Si Android envía la acción ASSIST a la pantalla principal en vez de invocar el servicio de asistente, se abre Pana y debes iniciar la escucha manualmente.

Para exigir los Shokz en una sesión manual, habilita el perfil de llamadas y marca **Exigir micrófono Bluetooth** antes de iniciar. La sesión automática ya exige Bluetooth. Usa un solo auricular conectado. Se elige el primer dispositivo SCO o BLE de comunicación. Si se pierde la ruta se interrumpe la escucha. Sin marcar la casilla decide Android. La conexión de voz puede afectar a la música y al multipunto.

## Límites de confianza

- Pana no identifica al hablante ni distingue una grabación. Con las llamadas por voz activadas, cualquier voz que llegue al micrófono podría dar la orden y confirmarla. Pana puede pronunciar el nombre del contacto por el altavoz, también con el móvil bloqueado. La notificación de escucha no muestra el nombre ni el número.
- El permiso de lectura de contactos se pide desde Ajustes o al llamar sin alias por teléfono o WhatsApp con Pana visible. Pana pide permiso de llamada directa solo al habilitar la función correspondiente. Si activas la reanudación, pide permiso para saber si hay una llamada en curso. No se pide acceso al registro de llamadas, a ubicación ni a accesibilidad. Pana no guarda una copia de la agenda, grabaciones ni historial de llamadas. El favorito se guarda en preferencias privadas, sin cifrado adicional y sin copia de seguridad habilitada. La espera ilimitada puede consumir bastante batería y Android puede interrumpir el servicio.
- Di o escribe «tiempo en París» o «¿va a llover en Buenos Aires?». Sin localidad, Pana pide repetir la orden con el lugar y no hace ninguna consulta. No guarda una ubicación predeterminada ni usa GPS. Open-Meteo recibe la IP, el nombre de lugar reconocido tras «en» y, en una segunda consulta, las coordenadas del primer resultado. No recibe el audio. Comprueba el lugar indicado en la respuesta si hay nombres repetidos. Las tres horas siguientes se muestran en hora local del lugar. Revoca Red a Pana para probar sin meteorología. La navegación a otros servicios utiliza apps externas.
- El modo meteorológico con bloqueo puede revelar la zona configurada en voz alta. La sesión y la última respuesta se conservan en memoria mientras vive el proceso. Los cambios de escucha se aplican a la siguiente sesión. Pana vuelve a comprobar el consentimiento antes del envío por voz a Reloj. El motor de síntesis externo recibe el texto que se lee.

## Compilar y probar con Distrobox

En Linux x86_64 necesitas Bash, Podman sin privilegios, Distrobox y conexión a Internet para las descargas iniciales. En Fedora puedes instalar las herramientas que falten con `sudo dnf install podman distrobox`. Ejecuta el resto como usuario normal desde la raíz de Pana.

```bash
cd ~/Repos/Pana
bash pana.sh check
```

1. El script crea el contenedor dedicado `pana-android` con Debian 12 y OpenJDK 17. Si ya existe, comprueba su etiqueta antes de reutilizarlo. No instala herramientas Android en Fedora.
2. Dentro del contenedor descarga Gradle 9.1.0 y Android Command-line Tools. Comprueba el SHA-256 de Gradle y el SHA-1 del ZIP de herramientas para detectar errores de descarga.
3. Revisa las licencias que muestre `sdkmanager`. Si las aceptas, instalará la plataforma Android 36, Build Tools 36.0.0 y Platform Tools con ADB. Si interrumpes la instalación, repite el comando.
4. Gradle prepara Rust 1.95.0 y NDK 28.2.13676358 para compilar TinyASR para ARM64 y x86_64. Verifica los SHA-256 fijados de las fuentes y los modelos. El APK incluye el modelo `en-es-it-pt` y Silero VAD; Pana los extrae al primer uso. Si reutilizas un contenedor sin `patch`, instálalo dentro de `pana-android` con `sudo apt-get install patch`. Consulta los [avisos de TinyASR](app/src/tinyasr/assets/licenses/TinyASR.txt).
5. Gradle ejecuta `:app:testDebugUnitTest`, `:app:assembleDebug` y `:app:lintDebug`. Con `--continue` intenta terminar las tareas independientes aunque alguna falle. Comprueba el resultado final de Gradle, ya que el APK puede existir aunque falle una prueba.

| Comando | Resultado |
| --- | --- |
| `bash pana.sh test` | Pruebas de órdenes, sesiones, permisos, contactos, reloj y previsión con cambios de hora |
| `bash pana.sh build` | `app/build/outputs/apk/debug/app-debug.apk` |
| `bash pana.sh lint` | `app/build/reports/lint-results-debug.html` |
| `bash pana.sh gradle :app:testDebugUnitTest --rerun-tasks` | Fuerza la repetición de las pruebas. Abre `app/build/reports/tests/testDebugUnitTest/index.html` |
| `bash pana.sh shell` | Terminal del contenedor con el SDK y Gradle configurados |

El código y los resultados se comparten con el anfitrión. Las herramientas, las preferencias de Android y la caché de Gradle persisten en `~/.local/share/pana-android/`. Si Gradle busca otro SDK, comprueba si `local.properties` contiene una ruta `sdk.dir` ajena al contenedor. Para parar el entorno usa `distrobox stop pana-android`. Para recrearlo, detenlo, ejecuta `distrobox rm pana-android` y repite `bash pana.sh check`. Esto conserva el directorio compartido y la clave de depuración.

GitHub Actions compila TinyASR y comprueba los modelos y bibliotecas de ambas arquitecturas. Al crear un tag de versión, el workflow de release compila y verifica el APK de TinyASR antes de firmarlo y publicarlo.

### Compilar con Vosk

Para comparar el reconocimiento con Vosk, selecciona el motor al compilar:

```bash
bash pana.sh check -PpanaSpeechEngine=vosk
bash pana.sh build -PpanaSpeechEngine=vosk -PpanaTestInstall
```

`model.sh` descarga el modelo español de Vosk 0.42 si falta y comprueba el SHA-256 del ZIP, que queda en la raíz del proyecto. El APK se guarda en `app/build/vosk/outputs/apk/debug/app-debug.apk`. Cada APK incluye únicamente las bibliotecas y los modelos del motor seleccionado.

### Comparar los motores en Android

Compila el APK aislado y su APK de instrumentación. Ambas compilaciones de prueba comparten el identificador `es.pana.local.validation`: instala y mide una pareja cada vez y anota qué motor está activo.

```bash
bash pana.sh gradle -PpanaTestInstall :app:assembleDebug :app:assembleDebugAndroidTest
bash pana.sh gradle -PpanaTestInstall -PpanaSpeechEngine=vosk :app:assembleDebug :app:assembleDebugAndroidTest
```

Los APK de instrumentación están bajo `outputs/apk/androidTest/debug/` dentro de `app/build/` para TinyASR o `app/build/vosk/` para Vosk. Tras instalar la pareja aislada, usa un corpus privado en `work/replay/`. Incluye los mismos PCM para ambos motores: mono a 16 kHz, PCM16 little-endian, con silencio al final. Por ejemplo, `ffmpeg -i grabacion.wav -ac 1 -ar 16000 -f s16le work/replay/alarma.pcm`. El manifiesto `work/replay/corpus.json` puede tener esta forma:

```json
{
  "contacts": {"Ana García": "ana"},
  "cases": [
    {"pcm": "alarma.pcm", "mode": "direct", "expected": "ALARM:510:-", "speechEndMs": 2400},
    {"pcm": "llamada.pcm", "mode": "wake", "expected": "CALL:telefono:ana"},
    {"pcm": "hola-ana.pcm", "mode": "negative", "expected": "none"},
    {"pcm": "fondo.pcm", "mode": "ambient", "expected": "none"},
    {"pcm": "si.pcm", "mode": "confirm", "expected": "accept"},
    {"pcm": "no.pcm", "mode": "confirm", "expected": "reject"}
  ]
}
```

El ejemplo de alarma espera las 08:30 sin alternativa (graba «avísame a las ocho y media de la mañana»). Para una hora ambigua, el último campo es el minuto de la segunda opción, por ejemplo `ALARM:510:1230`. También puedes usar `wake` como resultado esperado de un saludo solo, `TIMER:900` para «avísame en quince minutos» o `accept` para «sí» y «sí, llama». Usa destinos ficticios. Incluye «hola para», «hola Ana», pausas, negaciones, respuestas ambiguas y habla de fondo, y conserva `speechEndMs` solo cuando lo hayas anotado en el audio.

```bash
bash pana.sh adb shell 'run-as es.pana.local.validation mkdir -p files/pana-replay'
for file in work/replay/corpus.json work/replay/*.pcm; do
  bash pana.sh adb shell -T "run-as es.pana.local.validation sh -c 'cat > files/pana-replay/${file##*/}'" < "$file"
done
bash pana.sh adb shell am instrument -w es.pana.local.validation.test/es.pana.RecognitionReplayRunner
bash pana.sh adb shell am instrument -w -e realtime true es.pana.local.validation.test/es.pana.RecognitionReplayRunner
```

Para comparar Vosk con un solo reconocedor durante la espera, añade `-e lowPower true` antes del nombre del paquete de instrumentación. Solo afecta a esa ejecución y no cambia las preferencias. TinyASR ya usa un único reconocedor.

El resultado indica aciertos por caso, activaciones, confirmaciones indebidas, tiempo de carga y RAM (PSS). En tiempo real calcula latencia desde el final del habla anotado hasta la entrega; la reproducción acelerada sirve para evaluar aciertos. La instrumentación simula la interpretación y búsqueda de contacto y no ejecuta acciones, abre el micrófono ni imprime transcripciones. Mide batería por separado con escucha repetida, pantalla apagada y sesiones de la misma duración y condiciones. El audio en `work/` queda fuera de Git.

### Instalación aislada de pruebas

**Pana (pruebas)** (`es.pana.local.validation`) tiene sus propios datos y puede convivir con la versión oficial (`es.pana.local`). Para compilarla, ejecutar las pruebas y guardar una copia verificada del APK, usa Python 3.11 o posterior desde la raíz del proyecto:

```bash
python3 .agents/skills/pana-deploy-debug/scripts/deploy-debug.py build
```

Usa el APK indicado al final del comando. Para instalarlo manualmente, cópialo al teléfono y ábrelo. Para instalarlo o actualizarlo por ADB, activa la depuración USB y autoriza el ordenador. Sustituye `SERIAL` por el identificador que muestra `adb devices` y `APK` por la ruta que imprimió `build`:

```bash
bash pana.sh adb devices -l
python3 .agents/skills/pana-deploy-debug/scripts/deploy-debug.py preview SERIAL APK
```

Revisa el dispositivo, el perfil activo y la operación. Si la copia de pruebas está instalada en más de un perfil, la actualización de su código afecta a esos perfiles. Para continuar, usa el valor `plan` que devolvió `preview`:

```bash
python3 .agents/skills/pana-deploy-debug/scripts/deploy-debug.py install SERIAL APK --expect PLAN
```

Si aparece `unauthorized`, revisa el aviso del teléfono. Desactiva la depuración al terminar. Los dos asistentes comparten el selector del sistema y pueden enviar avisos al mismo Reloj.

## Desarrollo e integración continua

La aplicación usa Kotlin, Jetpack Compose y Material 3. Android Gradle Plugin 9.0.1 integra Kotlin 2.2.10. Mantén alineada la versión del plugin de Compose en `gradle/libs.versions.toml`. El módulo `app/build.gradle.kts` define las arquitecturas, el SDK y la preparación del modelo.

Para orientarte en el código y los flujos de desarrollo, consulta [AGENTS.md](AGENTS.md).

En GitHub Actions, **Pana Android** ejecuta pruebas unitarias, Android Lint y genera el artefacto `pana-debug` en cambios y pull requests a `main`, o al lanzarlo manualmente. La firma de depuración puede variar entre ejecuciones. El flujo [Pana Release](.github/workflows/release.yml) genera los APK firmados que se publican en GitHub Releases.

## Validación física

Para medir el rendimiento, usa **Pana (pruebas)** con el mismo teléfono, tipo de compilación, permisos y volumen. Separa la primera extracción del modelo de las aperturas posteriores. Registra el tamaño del APK, el tiempo de arranque con `adb -s SERIAL shell am start -W -S -n es.pana.local.validation/es.pana.Main` y la memoria con `adb -s SERIAL shell dumpsys meminfo es.pana.local.validation` en reposo y durante la escucha. Repite las mediciones y compara medianas.

Compara con la misma frase, primero sin auriculares y luego con Shokz. Prueba desconectar a mitad, bloquear antes de acabar una frase, sonido multimedia, modo avión y micrófono desactivado. Verifica que desaparezca el indicador de micro al terminar y que vuelva la calidad de música. Comprueba alarmas y temporizadores en la app de destino. Mide aciertos de 20 frases por ruta, falsas activaciones en conversaciones, tiempo hasta respuesta y consumo con igual duración y pantalla apagada. Para valorar uso diario compara reposo, escucha por botón y sesiones repetidas. No extrapoles dos minutos a un día entero.

## Referencias

- https://developer.android.com/develop/background-work/services/alarms
- https://developer.android.com/guide/components/activities/secure-bal

- https://developer.android.com/kotlin/first
- https://developer.android.com/develop/ui/compose/first
- https://developer.android.com/build/releases/agp-9-0-0-release-notes
- https://github.com/DicioTeam/dicio-android
- https://alphacephei.com/vosk/models y https://github.com/alphacep/vosk-android-demo
- https://developer.android.com/develop/background-work/services/fgs/service-types
- https://developer.android.com/develop/connectivity/bluetooth/ble-audio/overview
- https://developer.android.com/guide/components/intents-common
- https://open-meteo.com/en/docs · https://creativecommons.org/licenses/by/4.0/
