# Reto 3 · CodeForge · Anuario Digital de Hogwarts

Sistema completo para construir, mantener y consultar un anuario de personajes del
mundo de Harry Potter. Un backend propio importa los datos de la API pública
[PotterDB](https://potterdb.com/), los normaliza y los guarda en varios formatos.
Tres clientes los consultan y los editan:

- una aplicación de escritorio en **JavaFX**,
- una app **Android** nativa,
- una sala de exposiciones en 3D hecha con **Unity**.

Equipo: Alain, Aitor y Koldo.

## Qué hace cada parte

| Parte | Carpeta | Qué hace |
| --- | --- | --- |
| Backend / API | [`backend`](backend) | API REST en Python 3.12 con FastAPI. Es el único punto con lógica y acceso a datos: importa de PotterDB, valida, guarda en PostgreSQL y BaseX, gestiona imágenes y vídeos, genera CSV, la caché `.anu` y los datos de los informes. |
| Escritorio | [`desktop`](desktop) | Cliente JavaFX 21: tabla del anuario con búsqueda y filtros, CRUD de fichas, subida de medios, ubicación, ficha editorial XML, importación desde PotterDB, CSV, informes PDF con JasperReports y consulta sin conexión. Se entrega como fat JAR para Windows y Linux. |
| Android | [`android/CodeForge`](android/CodeForge) | App nativa en Kotlin: catálogo con búsqueda y filtro por casa, ficha completa, autorretrato con cámara o galería, vídeo de hasta 60 s, GPS para el lugar muggle favorito y consulta sin conexión. |
| Unity 3D | [`unity`](unity) | Sala de exposiciones recorrible en primera persona con el Input System. Ocho retratos interactivos (tecla **E**) abren una ficha que se rellena con los datos de la API. |
| CI | [`.github/workflows`](.github/workflows) | GitHub Actions: tests y cobertura mínima del 80 % del backend y del escritorio en cada push y Pull Request. |

## Cómo funciona

El backend es el núcleo. Ningún cliente habla con PostgreSQL, BaseX ni PotterDB:
todos piden a la API, que decide dónde leer y dónde escribir. Así, un dato
capturado en un cliente (por ejemplo, una foto o unas coordenadas GPS subidas
desde el móvil) es consultable al instante desde los otros dos.

### Diagrama general del sistema

```mermaid
flowchart LR
    subgraph Clientes
        JFX["Escritorio JavaFX<br/>CRUD · informes PDF · CSV"]
        AND["App Android<br/>foto · vídeo · GPS"]
        UNI["Unity 3D<br/>sala y fichas"]
    end

    subgraph Backend["Backend FastAPI · /api/v1"]
        API["Routers<br/>(contrato HTTP y roles)"]
        SRV["Servicios<br/>(normalización, validación, permisos)"]
        REP["Repositorios<br/>(SQL, XQuery, ficheros)"]
        API --> SRV --> REP
    end

    POTTER[("PotterDB<br/>API externa JSON")]
    PG[("PostgreSQL 16<br/>objeto-relacional<br/>fuente de verdad")]
    BX[("BaseX<br/>XML nativo<br/>ficha editorial")]
    FS[("Disco<br/>imágenes, vídeos,<br/>CSV, logs")]

    JFX -- "HTTP + JWT" --> API
    AND -- "HTTP + JWT" --> API
    UNI -- "HTTP" --> API

    SRV -- "importación bajo demanda" --> POTTER
    REP --> PG
    REP --> BX
    REP --> FS

    API -. "caché .anu (MessagePack)" .-> JFX
    API -. "caché .anu" .-> AND
```

### Recorrido del dato

1. **JSON (origen):** cuando se pide una ficha que no está en la base, el backend
   la busca en PotterDB y la normaliza: recorta espacios, unifica casas, quita
   alias repetidos, saca el año de nacimiento y convierte los vacíos en `NULL`.
2. **PostgreSQL (fuente de verdad):** la ficha se guarda con mecanismos
   objeto-relacionales: los tipos compuestos `tipo_ubicacion` y `tipo_varita`,
   el dominio `casa_hogwarts`, los alias como `TEXT[]` y la búsqueda textual
   con `tsvector`.
3. **XML en BaseX (ficha editorial):** la biografía, las citas, las curiosidades
   y las etiquetas viven en un documento XML por personaje, validado con
   [`anuario.xsd`](backend/xsd/anuario.xsd) y consultado o modificado con
   XQuery desde el backend.
4. **CSV (intercambio):** el catálogo se exporta y se reimporta en CSV, una fila
   por personaje, para revisarlo en una hoja de cálculo.
5. **Binario `.anu` (caché sin conexión):** sobre MessagePack con SHA-256 que
   los clientes descargan para seguir consultando sin red. Es regenerable y no
   sirve de copia de seguridad.
6. **Medios:** las imágenes y los vídeos (máximo 60 s) se validan por su
   contenido real y se guardan en disco con referencia por hash en la base.

### Roles

| Rol | Puede |
| --- | --- |
| `VISITANTE` | Leer el catálogo, las casas, el XML, los medios y la caché. |
| `AUROR` | Además: alta y edición de fichas, autorretrato, vídeo, ubicación, CSV e informes. |
| `ADMIN` | Además: baja, importación desde PotterDB, edición editorial del XML, XQuery y consulta de logs (`GET /logs`). |

El login es `POST /api/v1/auth/token` y devuelve un JWT con el rol dentro.

## Puesta en marcha

### 1. Backend (Docker)

Requisitos: Docker con Compose v2.

```powershell
Set-Location backend
Copy-Item .env.example .env      # Linux/macOS: cp .env.example .env
docker compose up -d --build
curl http://127.0.0.1:8000/health
```

Arranca la API, PostgreSQL y BaseX. La documentación interactiva (Swagger) queda
en `http://127.0.0.1:8000/docs`. Variables, puertos, arranque sin Docker y
problemas frecuentes: [guía del backend](backend/README.md).

### 2. Escritorio JavaFX

Requisitos: JDK 21. El wrapper de Maven va incluido.

```powershell
Set-Location desktop
.\mvnw.cmd -DskipTests package
java -jar target/anuario-desktop-win.jar     # Linux: anuario-desktop-linux.jar
```

Manual de uso, atajos de teclado y diseño: [guía del escritorio](desktop/README.md).

### 3. App Android

Abrir [`android/CodeForge`](android/CodeForge) en Android Studio o compilar desde
la terminal:

```powershell
Set-Location android/CodeForge
.\gradlew.bat :app:assembleDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

En **Configuración → Servidor de la API** se indica la dirección del backend:
`http://10.0.2.2:8000/api/v1/` desde el emulador, o
`http://<IP-del-ordenador>:8000/api/v1/` desde un móvil en la misma red.
Requisitos, pruebas y registros: [guía de Android](android/CodeForge/README.md).

### 4. Unity 3D

Abrir la carpeta [`unity`](unity) con Unity 6.3 (6000.3.x), cargar la escena
principal y pulsar Play, o generar la build de Windows desde
**File → Build Profiles**. Controles y funcionamiento: [guía de Unity](unity/README.md).

## Pruebas y calidad

| Parte | Comando | Qué comprueba |
| --- | --- | --- |
| Backend | `uv run --extra dev pytest --cov=app --cov-fail-under=80` (en `backend`) | Tests de API, importación, CSV, XML, medios y logs; cobertura mínima 80 %. |
| Escritorio | `./mvnw verify` (en `desktop`) | Tests JUnit 5 y cobertura JaCoCo mínima 80 %. |
| Android | `.\gradlew.bat :app:testDebugUnitTest :app:detekt :app:lintDebug` | Tests unitarios y análisis estático. |

La CI de GitHub Actions ejecuta las comprobaciones del backend y del escritorio en
cada push y Pull Request.

## Logs

- **Backend:** JSON por la consola y en `datos/logs/backend.log`, con rotación
  diaria y 30 días de historial. Las credenciales se enmascaran. Con Docker, el
  fichero está en el volumen `datos` (`docker compose exec backend tail -f
  /app/datos/logs/backend.log`). El ADMIN puede consultarlo con `GET /api/v1/logs`.
- **Android:** `files/logs/codeforge.log` en el almacenamiento privado de la app.

## Organización del repositorio

| Ruta | Contenido |
| --- | --- |
| [`backend`](backend) | API FastAPI, SQL de PostgreSQL, XSD, Docker Compose y tests. |
| [`desktop`](desktop) | Cliente JavaFX con Maven, informes `.jrxml` y tests. |
| [`android/CodeForge`](android/CodeForge) | App Android en Kotlin, recursos y tests. |
| [`unity`](unity) | Proyecto Unity: escena, prefabs, scripts y recursos. |
| [`docs`](docs) | Notas de trabajo del equipo. |
| [`.github/workflows`](.github/workflows) | Pipeline de CI. |

Flujo de ramas: `main` (estable), `Develop` (integración) y `feature/*` por
parte del proyecto, integradas mediante Pull Request.

No se versionan credenciales (`.env`, `local.properties`) ni artefactos de
compilación.
