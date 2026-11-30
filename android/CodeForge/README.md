# Anuario de Hogwarts · Android

Cliente nativo en Kotlin: una actividad, Navigation Component, ViewModels y
RecyclerView con Paging 3. Incluye login, consulta pública como visitante,
búsqueda, filtro por casa y configuración persistente del servidor.

## Compilar e instalar

Abrir esta carpeta en Android Studio y sincronizar Gradle. El proyecto conserva
el SDK 37 y las versiones del wrapper y del plugin Android de la plantilla.
Requiere Android SDK 37, las Build Tools correspondientes y JDK 21 o superior
(el daemon de Gradle tiene configurada una toolchain 25). Android mínimo: 8.0,
API 26. `local.properties` contiene la ruta del SDK de cada equipo y no se versiona.

Desde esta carpeta, en PowerShell:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

El APK se genera en `app/build/outputs/apk/debug/app-debug.apk`.

## Conectar con la API local

1. Arrancar el backend. Su OpenAPI debe responder en
   `http://localhost:8000/openapi.json` desde el ordenador.
2. En la pantalla de acceso, abrir **Configuración**. También está disponible
   en el menú del anuario.
3. En el emulador de Android Studio, usar
   `http://10.0.2.2:8000/api/v1/` (valor inicial).
   En Android 17 o superior, aceptar el permiso de red local al acceder.
4. En un móvil físico, usar `http://IP_DEL_ORDENADOR:8000/api/v1/`, con ambos
   dispositivos en la misma red y el puerto accesible. `localhost` en el móvil
   apunta al propio móvil. Como alternativa por USB: ejecutar
   `adb reverse tcp:8000 tcp:8000` y configurar `http://127.0.0.1:8000/api/v1/`.
5. Guardar e iniciar sesión con una cuenta del backend, o consultar como
   visitante. Para un servidor remoto, introducir su URL HTTPS.

Se puede introducir solo el origen, por ejemplo `http://10.0.2.2:8000`:
la app añade `/api/v1/`. Si se introduce una ruta, se conserva y se añade la
barra final. Se rechazan URL con credenciales, parámetros o fragmentos.
Cambiar de servidor borra la sesión y reconstruye la navegación y el cliente
HTTP. La compilación permite HTTP para los servidores locales configurables.

## Contrato consumido

| Operación | Petición |
| --- | --- |
| Login | `POST auth/token` con JSON `correo` y `clave` |
| Listado | `GET characters?page=1&tamano=20&orden=nombre` |
| Búsqueda y filtro | Parámetros opcionales `q` y `casa` |
| Miniatura | `GET media/{sha256}/miniatura` |

Rutas relativas a la URL de la API. El contrato se ha comprobado contra el
OpenAPI del backend local. El listado lee `elementos`, `pagina` y `paginas`;
mantiene un tamaño fijo de 20 también al refrescar, y solicita las siguientes
páginas al acercarse al final. Los fallos de carga permiten reintentar la misma
página. La búsqueda cancela peticiones anteriores y espera 300 ms entre cambios.
Sin retrato o con una miniatura fallida se muestra una silueta local.

La sesión almacena JWT, caducidad, correo y rol en
`EncryptedSharedPreferences`, con claves AES256 SIV y valores AES256 GCM.
Nunca se guarda la contraseña. Las preferencias cifradas están excluidas de
las copias y transferencias de dispositivo. Se comprueba la caducidad al abrir
la app y al volver al listado; un HTTP 401 limpia la sesión y devuelve al login.

## Pruebas

Las pruebas unitarias usan MockWebServer para comprobar rutas y JSON del
login, cabecera Bearer, normalización de URL, filtros, paginación, fin de lista,
reintento y construcción de miniaturas:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
```

Con un emulador o dispositivo conectado:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

Las pruebas instrumentadas comprueban el cifrado y el cambio de servidor, y
recorren 45 personajes en tres páginas, incluyendo un error recuperable y
peticiones de miniaturas. Utilizan un servidor de prueba dentro del dispositivo;
no modifican el backend.

La prueba de integración con el backend real se activa pasando credenciales
de una cuenta de ese backend (sin esos argumentos se omite):

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest `
  "-Pandroid.testInstrumentationRunnerArguments.apiEmail=$env:API_EMAIL" `
  "-Pandroid.testInstrumentationRunnerArguments.apiPassword=$env:API_PASSWORD"
```

La URL de esta prueba se puede sobrescribir con el argumento de instrumentación
`apiUrl` (por ejemplo, `http://127.0.0.1:8000/api/v1/` con `adb reverse`).
De forma predeterminada, la API debe estar disponible en `10.0.2.2:8000` y contener
los personajes de demostración Albus Dumbledore y Luna Lovegood. Comprueba
login, listado, recreación de actividad, búsqueda, filtro sin resultados,
validación de URL y cierre de sesión al cambiar de servidor.
