# Reto 3 · CodeForge

Anuario de Hogwarts: aplicación Android para consultar personajes, ver sus fichas
y editar su autorretrato, vídeo de presentación y ubicación según los permisos de
la cuenta. El servidor de la API se puede cambiar desde la propia aplicación.

Este README describe el contenido de la rama `feature/android`.

![Icono de la aplicación CodeForge](android/CodeForge/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png)

## Funcionalidades

- Inicio de sesión contra la API configurada y consulta como visitante. El token
  se guarda con `EncryptedSharedPreferences` y Android Keystore.
- Catálogo con miniaturas, búsqueda, filtros por casa y paginación infinita.
- Fichas con biografía, varita, imágenes, vídeo y ubicación.
- Autorretrato desde la cámara frontal o la galería; vídeo desde la cámara o el
  selector, con reproducción en bucle, controles y pantalla completa.
- Ubicación mediante GPS o coordenadas introducidas manualmente.
- Consulta de una instantánea verificada del anuario sin conexión, tras haberla
  descargado. La edición requiere conexión y una cuenta autorizada.
- Temas claro, oscuro y del sistema; idiomas español, inglés y euskera.
- Transiciones entre pantallas y estados de carga animados para GPS, medios,
  subidas y comprobación del servidor.
- Icono adaptativo del launcher con el emblema heráldico de CodeForge.

## Requisitos

- Android Studio y Android SDK 37.
- Un JDK 25 completo para Gradle, con `jlink` disponible. El proyecto configura
  esa versión en `gradle-daemon-jvm.properties`.
- Un emulador o dispositivo con Android 8.0 (API 26) o posterior.
- Una API del anuario accesible desde el dispositivo para iniciar sesión,
  descargar datos y guardar cambios.

Se utiliza el wrapper incluido: Gradle 9.5.0 y Android Gradle Plugin 9.3.3.

## Compilar e instalar

1. Abrir la carpeta [`android/CodeForge`](android/CodeForge) en Android Studio.
2. Configurar el SDK y el JDK de Gradle y sincronizar el proyecto.
3. Iniciar un emulador o conectar un dispositivo con depuración USB.
4. Ejecutar la aplicación desde Android Studio o usar PowerShell desde la raíz:

```powershell
Set-Location android/CodeForge
.\gradlew.bat :app:assembleDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

El APK de depuración se genera en
`android/CodeForge/app/build/outputs/apk/debug/app-debug.apk`.
Para usar los comandos `adb`, Android SDK Platform-Tools debe estar en el `PATH`.

## Configurar la API e iniciar sesión

1. Abrir **Configuración → Servidor de la API**.
2. Introducir la dirección accesible desde el dispositivo y guardar.
3. Usar **Comprobar servidor** para comprobar la conexión.
4. Volver al acceso e introducir las credenciales de una cuenta real del backend,
   o elegir **Consultar como visitante**.

Si se introduce únicamente el origen, se añade `/api/v1/`. Una ruta explícita se
conserva con barra final. La comprobación de salud consulta `/health` en el origen
del servidor. Cambiar de servidor cierra la sesión y separa la caché anterior.

Ejemplos para un backend local que escuche en el puerto 8000:

| Dispositivo | URL de ejemplo |
| --- | --- |
| Emulador de Android Studio | `http://10.0.2.2:8000/api/v1/` |
| Móvil en la misma red que el ordenador | `http://<IP-local-del-ordenador>:8000/api/v1/` |

En un móvil físico, el backend debe aceptar conexiones desde la red y el puerto
debe ser accesible. `localhost` apunta al propio dispositivo. En las versiones
que lo requieren, la app solicita permiso para acceder a la red local.

El valor inicial está en
[`SessionStorage.DEFAULT_URL`](android/CodeForge/app/src/main/java/com/codeforge/codeforge/data/session/SessionStorage.kt).
Las peticiones usan el servidor guardado en Configuración. El formulario no
rellena cuentas de prueba; las credenciales se validan en ese backend.

## Verificación

Desde `android/CodeForge`:

```powershell
# Pruebas unitarias y compilación del APK
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug

# Análisis estático
.\gradlew.bat :app:detekt :app:lintDebug

# Compilar e instalar las pruebas en un dispositivo o emulador conectado
.\gradlew.bat :app:assembleDebugAndroidTest
adb install -r .\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk

# Comprobar los estados de carga con un servidor HTTP simulado
adb shell am instrument -w -e class com.codeforge.codeforge.LoadingFeedbackTest com.codeforge.codeforge.test/androidx.test.runner.AndroidJUnitRunner
```

Las pruebas instrumentadas requieren instalar también el APK de la aplicación.
La [guía de Android](android/CodeForge/README.md) explica el resto de escenarios,
sus requisitos y los informes de cobertura.

## Registros de diagnóstico

La aplicación guarda eventos de inicio, fallos de consulta y excepciones no
capturadas en el almacenamiento privado del dispositivo, en
`files/logs/codeforge.log`. Al superar 512 KiB, conserva el registro anterior en
`files/logs/codeforge-previous.log`. No incluye credenciales, contenido de
peticiones ni mensajes de excepciones.

Con el dispositivo conectado, se puede copiar el registro actual a la carpeta
local con:

```powershell
adb exec-out run-as com.codeforge.codeforge cat files/logs/codeforge.log > codeforge.log
```

Los dos archivos también se pueden consultar desde Android Studio Device Explorer,
dentro del directorio privado de la aplicación.

## Organización

| Ruta | Contenido en esta rama |
| --- | --- |
| [`android/CodeForge`](android/CodeForge) | Aplicación Android nativa en Kotlin, recursos y pruebas. |
| [`backend`](backend), [`desktop`](desktop), [`unity`](unity) | Carpetas reservadas; contienen únicamente `.gitkeep` en esta rama. |
| [`.github/workflows`](.github/workflows) | Workflows compartidos del repositorio. |

Android utiliza Navigation Component, ViewModels, corrutinas, Retrofit/OkHttp,
Paging 3, Coil y CameraX. Las clases y funciones Kotlin están documentadas con KDoc.

El workflow actual se activa también en `feature/android` y contiene trabajos de
backend y desktop. Las comprobaciones Android anteriores se ejecutan localmente;
el workflow todavía no incluye un trabajo Android.

No se versionan credenciales, `local.properties` ni los archivos de compilación.
