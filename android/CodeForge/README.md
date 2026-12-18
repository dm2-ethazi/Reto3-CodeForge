# Anuario de Hogwarts · Android

Cliente nativo Kotlin con una Activity, Navigation Component, ViewModels,
Retrofit/OkHttp, Paging 3, CameraX y almacenamiento privado. Reutiliza el proyecto
existente y conserva sus idiomas español, euskera e inglés y diseños adaptables.

## Compilar e instalar

Abrir esta carpeta en Android Studio y sincronizar Gradle. Se conservan minSdk 26,
compileSdk/targetSdk 37, Gradle 9.5.0 y AGP 9.3.3. Requiere SDK 37 y JDK compatible
con el wrapper; esta entrega se valida con el JBR 25 de Android Studio.
`local.properties`, `.idea`, compilaciones y credenciales no se versionan.

Desde esta carpeta en PowerShell:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:detekt :app:lintDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

## Servidor y acceso

La dirección predeterminada tiene una única fuente: `SessionStorage.DEFAULT_URL`,
en `app/src/main/java/com/codeforge/codeforge/data/session/SessionStorage.kt`.
El valor inicial es `https://anuario-api.tailcfa8c2.ts.net/api/v1/` y se puede
cambiar desde Configuración. No se insertan cuentas ni contraseñas
predeterminadas: el formulario empieza vacío y autentica la cuenta introducida
contra `POST auth/token` de ese servidor. Los servidores y usuarios simulados
solo existen en los conjuntos `test` y `androidTest`.

1. Abrir **Configuración**, desde el acceso o el menú del anuario.
2. Introducir la URL del servidor accesible desde el dispositivo y guardar.
   Si solo se introduce el origen se añade `/api/v1/`; una ruta explícita se
   conserva con barra final. No se admiten credenciales, parámetros ni fragmentos
   en la URL. Cambiar de servidor cierra la sesión y separa la caché anterior.
3. Volver a Configuración y usar **Comprobar servidor** para verificar el servidor
   guardado. La comprobación consulta `/health` desde su origen.
4. Iniciar sesión con una cuenta real del backend o consultar como visitante.

El dispositivo debe poder alcanzar el servidor configurado; el acceso desde el
ordenador no garantiza acceso desde el móvil. Una dirección de red privada
requiere conectividad con esa red. En Android 17 se solicita el permiso de red
local cuando corresponde; denegarlo presenta una explicación y acceso a Ajustes.
No se solicitan permisos generales de almacenamiento ni ubicación en segundo plano.

El token se guarda con `EncryptedSharedPreferences` y Android Keystore, con
caducidad. Se envía Bearer en las peticiones del servidor activo, salvo login.
Un 401 cierra la sesión; un 403 mantiene la sesión y muestra el error.
VISITANTE/LECTOR consulta; AUROR/ADMIN/EDITOR puede editar; un rol desconocido
carece de edición. El backend valida siempre la autorización definitiva.

## Consulta y edición

- Anuario con miniaturas, paginación infinita de 20 registros, búsqueda por nombre,
  filtros por casa, recarga, reintento y estados vacío/error/carga.
- Ficha completa con nacimiento, especie, género, linaje, Patronus, animago,
  varita, biografía, citas, curiosidades,
  etiquetas, medios y ubicación. Los campos inexistentes no se inventan.
- Autorretrato: cámara frontal con permiso contextual, previsualización y repetición,
  o Photo Picker. JPEG/PNG/WebP, máximo 5 MiB y dimensiones válidas.
- Vídeo: cámara y micrófono, temporizador y parada automática a los 60 segundos,
  previsualización o selector. MP4, máximo 80 MB y 60 segundos, comprobado con
  `MediaMetadataRetriever`. CameraX elige una calidad disponible. La subida usa
  streaming; no se carga el vídeo entero en memoria.
- Reproducción del vídeo en bucle, con controles de pausa, avance, tiempo y
  pantalla completa. La descarga para reproducción utiliza la caché privada y
  admite un máximo de 80 MB, igual que el límite de subida.
- Lugar muggle: GPS preciso/aproximado con precisión visible o coordenadas manuales,
  nombre obligatorio de hasta 100 caracteres y validación de rangos. Las
  actualizaciones se detienen al abandonar la pantalla.

Las escrituras requieren sesión de editor, conexión y servidor saludable. No se
encolan operaciones offline. Tras guardar se recarga la ficha y el catálogo y se
sincroniza la instantánea mediante la API. Cancelar una subida interrumpe el
trabajo local; una petición que ya haya aceptado el servidor puede haberse guardado.
Los borradores temporales son privados y se limpian al descartarlos o cerrar su
ViewModel; no se suben automáticamente.

## Sin conexión

La consulta descarga y verifica `cache/anu/estado` y `cache/anu`. La instantánea
MessagePack se guarda en `filesDir/cache/anuario.anu`, con identidad del servidor,
versión, SHA-256 interno y ETag del fichero completo comprobados. Se escribe mediante
temporal y movimiento atómico; una descarga corrupta conserva la copia verificada.

Ante un fallo de transporte o HTTP 502/503/504 se utiliza esa copia. Búsqueda,
filtros y fichas funcionan localmente, con aviso de fecha y antigüedad superior a
24 horas. Se desactiva la edición y el vídeo remoto; se muestran imágenes de
reserva cuando no están disponibles. La recuperación de red y un reintento cada
15 segundos mientras el listado está visible vuelven a consultar el servidor.
Sin una instantánea válida se muestra el error; no hay datos ficticios de reserva.

## Apariencia y accesibilidad

La paleta sigue `desktop/src/main/resources/com/codeforge/anuario/estilos/anuario.css`
de la rama `feature/desktop`: cabeceras azul noche, fondo pergamino, botones bronce,
selecciones verdes y foco dorado. Las casas se distinguen con puntos y franjas;
las tarjetas mantienen superficies neutras y texto legible en ambos temas.

Configuración permite tema claro, oscuro o del sistema e idioma es/en/eu. El icono
adaptativo del launcher usa el escudo del emblema CodeForge sobre un fondo azul
noche; Android recibe también variantes redondas y monocromas. Se
conserva la identidad del anuario, colores por casa y tipografías alternativas
serif/sans/monospace. Incluye texto escalable, objetivos de 48 dp, etiquetas,
encabezados para lectores de pantalla y estados accesibles sin depender del color.
Las pantallas incluyen transiciones y un componente compartido de carga animada
para GPS, cámara, medios, subidas, reproducción y comprobación del servidor.
Las subidas muestran progreso real; las esperas sin porcentaje usan un indicador
indeterminado. El componente adapta sus colores al tema claro u oscuro.
Una auditoría manual completa con TalkBack y dispositivo físico sigue siendo
necesaria para certificar la accesibilidad del conjunto.

## Registros locales

La app escribe eventos de inicio, errores de consulta y excepciones no capturadas
en `files/logs/codeforge.log`, dentro del almacenamiento privado de la app. Cada
archivo ocupa como máximo 512 KiB; al rotar, el anterior se conserva como
`codeforge-previous.log`. Los registros omiten credenciales, contenido de
peticiones y mensajes de excepciones.

Para copiar el registro actual desde un dispositivo conectado:

```powershell
adb exec-out run-as com.codeforge.codeforge cat files/logs/codeforge.log > codeforge.log
```

Android Studio Device Explorer también permite consultar ambos archivos en el
directorio privado de la aplicación.

## Arquitectura y pruebas

El código de producción está en `app/src/main/java/com/codeforge/codeforge/`.
Las carpetas coinciden con los paquetes Kotlin:

```text
com/codeforge/codeforge/
├── AnuarioApplication.kt
├── MainActivity.kt
├── data/
│   ├── cache/        # Instantáneas .anu, codec e integridad
│   ├── common/       # Control de peticiones y resultados
│   ├── media/        # Validación, archivos locales y streaming
│   ├── model/        # Fichas y modelos compartidos
│   ├── remote/       # API REST, DTO de red y errores
│   ├── repository/   # Acceso a personajes, medios y paginación
│   └── session/      # Identidad, roles y sesión cifrada
└── ui/
    ├── auth/         # Inicio de sesión y su ViewModel
    ├── catalog/      # Listado, búsqueda, filtros y adaptadores
    ├── common/       # Componentes, estilos y navegación compartidos
    ├── detail/       # Ficha, presentación y su ViewModel
    ├── location/     # GPS y formulario de ubicación
    ├── media/        # Foto, vídeo y borrador multimedia
    └── settings/     # Preferencias y configuración del servidor
```

Cada ViewModel tiene su propio archivo junto a su pantalla; los componentes
compartidos están en `ui/common/`. Las pruebas JVM permanecen en `app/src/test/`
y las instrumentadas en `app/src/androidTest/`. Los recursos Android conservan
sus carpetas estándar en `app/src/main/res/` para que Android resuelva variantes
de idioma, orientación y tamaño.
`RequestController` conserva datos durante recargas y descarta resultados cancelados.
`AnuarioApplication` comparte clientes, caché y eventos de actualización del catálogo.
La UI observa estados mediante corrutinas ligadas al ciclo de vida.
Las clases y funciones Kotlin, incluido el componente de carga y sus pruebas,
están documentadas con KDoc.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:detekt :app:lintDebug :app:assembleDebug
.\gradlew.bat :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e class com.codeforge.codeforge.FeatureFlowTest com.codeforge.codeforge.test/androidx.test.runner.AndroidJUnitRunner
```

`FeatureFlowTest` usa cámara virtual y HTTP simulado para permisos, autorretrato,
vídeo, ubicación, sesión y recuperación offline. `YearbookFlowTest` prueba sesión
cifrada, paginación y reintento. Su caso de login real requiere credenciales por
argumentos de instrumentación y se omite sin ellas; no se versionan secretos.
`AppearanceSmokeTest` consulta el servidor configurado como visitante en ambos temas.
`LoadingFeedbackTest` usa respuestas HTTP controladas para comprobar que la carga
termina al recibir la respuesta de salud o fallar la descarga de vídeo, en tema
claro y oscuro respectivamente. Puede ejecutarse tras instalar ambos APK:

```powershell
adb shell am instrument -w -e class com.codeforge.codeforge.LoadingFeedbackTest com.codeforge.codeforge.test/androidx.test.runner.AndroidJUnitRunner
```

Detekt 1.23.8 se ejecuta por CLI desde Gradle con reglas por defecto y sin baseline;
`check` depende de `detekt`. Lint conserva sus comprobaciones. Informes en
`app/build/reports/`. JaCoCo 0.8.14 mide JVM y dispositivo. Para un informe combinado,
recoger archivos `*-coverage.ec` de esta misma compilación en
`app/build/verification/` y ejecutar `:app:combinedCoverage`. Incluye todas las clases
producidas, también bindings generados; no mezcla resultados de otras compilaciones.
