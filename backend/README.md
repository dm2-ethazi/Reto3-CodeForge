# API del Anuario Digital de Hogwarts

Backend del Reto 3. Es el núcleo del sistema: importa personajes de PotterDB bajo
demanda, los normaliza y los conserva en cinco formatos —JSON de origen, CSV, XML
editorial validado en BaseX, sobre binario MessagePack y PostgreSQL
objeto-relacional— para que los tres clientes (JavaFX, Unity y Android) consuman
una única API.

Cada dato tiene un dueño (contrato 4.4): PostgreSQL guarda los hechos y la
procedencia; BaseX, la ficha editorial (biografía, citas, curiosidades y
etiquetas) con un espejo de identidad para XQuery.

## Qué hace la API

Es el único punto de entrada a los datos del anuario. Ningún cliente habla con
PostgreSQL, BaseX ni PotterDB: todos piden a la API y la API decide dónde leer y
dónde escribir. Sus funciones son:

- **Catálogo de personajes:** listar con búsqueda, filtro por casa y rol, orden y
  paginación; consultar la ficha; alta, edición parcial y baja lógica.
- **Relleno desde PotterDB:** trae una ficha (o los candidatos de una búsqueda)
  de la API pública, la normaliza y la guarda sin pisar lo editado a mano.
- **Medios:** recibe autorretratos y vídeos de hasta 60 s, los valida por su
  contenido real y los sirve con `ETag` y `Range`.
- **Geolocalización muggle:** guarda el lugar favorito que envía la app Android
  como un tipo compuesto de PostgreSQL.
- **Ficha editorial en XML:** biografía, citas, curiosidades y etiquetas en
  BaseX, validadas con XSD y consultables con XQuery.
- **Intercambio y caché:** exportación e importación CSV, y un sobre binario
  MessagePack para que los clientes consulten sin conexión.
- **Informes y revisión:** datos agregados para JasperReports y una cola de datos
  dudosos de la importación que decide una persona.

## Cómo funciona por dentro

### Capas

```mermaid
flowchart LR
    C[Clientes<br/>JavaFX · Unity · Android] -->|HTTP JSON + JWT| M[Middleware<br/>traza y log]
    M --> R[routers/<br/>validan y serializan]
    R --> S[servicios/<br/>reglas de negocio]
    S --> P[repos/<br/>acceso a datos]
    P --> PG[(PostgreSQL<br/>hechos)]
    P --> BX[(BaseX<br/>editorial XML)]
    P --> FS[(datos/medios<br/>binarios)]
    S --> API[PotterDB]
```

- **`routers/`** recibe la petición, deja que Pydantic valide el cuerpo y los
  parámetros, comprueba el rol con una dependencia (`editor`, `solo_admin`) y
  llama a un servicio. No contiene SQL ni reglas.
- **`servicios/`** aplica las reglas: normalización, precedencia de lo editado,
  validación de medios, sincronización con el XML, construcción del CSV y del
  sobre binario.
- **`repos/`** habla con cada almacén. Cada repositorio cumple un `Protocol` de
  `repos/base.py` y tiene dos implementaciones: PostgreSQL/BaseX para
  despliegue y memoria para pruebas.
- **`contenedor.py`** construye todo una sola vez al arrancar. Si
  `ANUARIO_DATABASE_URL` está vacío usa los repositorios en memoria; si
  `ANUARIO_BASEX_URL` está vacío usa el XML en memoria. Los servicios y los
  routers no saben cuál tienen detrás.

### Recorrido de una petición

1. `TrazadorMiddleware` asigna un identificador (o reutiliza el `X-Request-Id`
   del cliente) y lo mete en el contexto de log.
2. Si la ruta lo exige, `sesion_actual` lee el `Authorization: Bearer`, valida
   el JWT HS256 y saca el rol que va dentro del token. La API no guarda
   sesiones.
3. El router valida la entrada y llama al servicio, que usa los repositorios.
4. Cualquier error sale por los manejadores de `core/errors.py` con el cuerpo
   `{codigo, mensaje, traza_id, detalles?}` y nunca con una traza técnica.
5. El middleware escribe una línea de log con método, ruta, estado, duración y
   rol, y devuelve `X-Request-Id`.

### Arranque

`main.crear_aplicacion()` configura los logs, construye el contenedor y, en el
ciclo de vida: crea las carpetas de datos, aplica las migraciones de
`sql/migraciones` que falten en `schema_version`, siembra las cuentas de la
demo si no hay ninguna, espera a BaseX y le crea los documentos que falten.

### Recorrido del dato

1. **JSON de PotterDB.** `ClientePotterDB` pide la ficha por slug o por
   búsqueda, con reintentos y espera creciente solo ante 429 o 5xx.
2. **Normalización.** `servicios/normalizador.py` limpia HTML y espacios, pasa a
   NFC, traduce casa y especie, saca el año de nacimiento, convierte la varita
   en tipo compuesto y manda a `revision_pendiente` lo que no puede decidir
   solo.
3. **PostgreSQL.** UPSERT por slug. Si el origen no ha cambiado se reutiliza; si
   ha cambiado se actualizan solo los campos que no están en
   `campos_editados`, salvo que se pida `forzarOrigen`.
4. **BaseX.** Se crea el documento del personaje si falta y después solo se
   fusiona su identidad (slug, nombre, casa, rol) con XQuery Update; la parte
   editorial no se toca nunca desde la importación.
5. **CSV y MessagePack.** Se generan a petición desde PostgreSQL: el CSV para
   revisar e intercambiar, y el sobre `.anu` (con `version`, `generadoEn`,
   `total`, `personajes` y `sha256`) como caché de lectura de los clientes.

### Modelo objeto-relacional

`sql/01_tipos.sql` y `sql/02_esquema.sql` usan características propias de
PostgreSQL en lugar de tablas auxiliares:

| Mecanismo | Uso en el anuario |
| --- | --- |
| `CREATE TYPE tipo_ubicacion` | Lugar muggle favorito (latitud, longitud, nombre) como una sola columna |
| `CREATE TYPE tipo_varita` | Madera, núcleo y longitud de la varita |
| `CREATE DOMAIN casa_hogwarts` | Lista cerrada de casas validada por la propia base |
| `TEXT[]` | Alias y `campos_editados` sin tabla de detalle |
| `INHERITS` | `personal_hogwarts` hereda de `personaje` y añade cargo y departamento |
| Trigger | Mantiene `actualizado_en` en cada cambio |

El repositorio convierte los modelos de Python a estos tipos con casts
explícitos (`%s::tipo_ubicacion`), así que la base valida el dato aunque llegue
desde otro cliente.

### Medios

Los binarios viven en `datos/medios`, nombrados por su SHA-256: subir el mismo
fichero dos veces no ocupa el doble. PostgreSQL guarda solo la huella en
`material`. Al subir se comprueba el tipo real; el vídeo se mide con
`ffprobe` y se rechaza si pasa de 60 s, y se extrae un póster con `ffmpeg`.
`GET /media/{sha256}` responde con `ETag`, 304 y peticiones parciales `Range`
para que los clientes reproduzcan el vídeo sin descargarlo entero.

### Logs

Cada evento es una línea JSON (structlog) con `traza_id`, nivel y fecha UTC. Se
escribe en la salida estándar y en `datos/logs/backend.log`, que rota cada
noche y guarda 30 días. Las cabeceras y campos sensibles (`authorization`,
`clave`, `token`...) se enmascaran, y un test comprueba que ni la contraseña ni
el token llegan al fichero.

## Arranque en otro equipo con Docker

Requisitos: Docker Desktop (Windows/macOS) o Docker Engine con el plugin
`compose` (Linux). No hace falta Python ni PostgreSQL instalados.

```bash
git clone https://github.com/dm2-ethazi/Reto3-CodeForge.git
cd Reto3-CodeForge/backend
cp .env.example .env          # Windows PowerShell: Copy-Item .env.example .env
docker compose up -d --build
curl http://127.0.0.1:8000/health
```

La primera vez tarda unos minutos: construye la imagen, crea el volumen de
PostgreSQL con el esquema y arranca BaseX. La API espera a que ambos respondan,
aplica las migraciones pendientes y enlaza el catálogo con BaseX.

- Documentación interactiva: `http://127.0.0.1:8000/docs` y `/redoc`.
- Contrato OpenAPI: `http://127.0.0.1:8000/openapi.json`.
- BaseX REST: `http://127.0.0.1:1984/rest` (usuario `admin`).

Cuentas de la demo: `admin@anuario.local` / `Admin12345` y
`auror@anuario.local` / `Auror12345`. Cámbialas en `.env` antes de una demo
fuera de casa, junto con `ANUARIO_JWT_SECRETO`.

### Puertos ocupados

Todo se cambia en `.env` sin tocar el Compose:

| Variable | Defecto | Servicio |
| --- | --- | --- |
| `ANUARIO_PUERTO` | 8000 | API |
| `ANUARIO_PG_PUERTO` | 5432 | PostgreSQL |
| `ANUARIO_BASEX_PUERTO` | 1984 | BaseX |

```bash
ANUARIO_PUERTO=8080 docker compose up -d
```

### Acceso desde un móvil de la red local

La API escucha en `0.0.0.0` dentro del contenedor, así que basta abrir el puerto
en el cortafuegos del equipo y usar `http://IP-DEL-EQUIPO:8000` desde el móvil.
En Windows, la primera vez que se publica el puerto aparece un aviso del
cortafuegos: hay que permitir la red privada.

### Resetear los datos

```bash
docker compose down          # conserva los volúmenes
docker compose down -v       # borra base, XML y medios; vuelve a sembrar
```

Al levantar de nuevo, el `initdb` ejecuta `sql/*.sql`. Las columnas añadidas
después se aplican solas desde `sql/migraciones` aunque el volumen ya exista.

### Problemas frecuentes

- **Docker no arranca**: abre Docker Desktop y espera a que el motor esté en
  verde antes de `docker compose up`.
- **BaseX no responde al arrancar**: la API reintenta 40 s
  (`ANUARIO_BASEX_ESPERA_S`). Si el volumen está corrupto, `down -v`.
- **El puerto sigue ocupado**: cambia la variable correspondiente en `.env`.
- **Mac con ARM**: si la imagen de BaseX no tiene build para ARM, añade
  `platform: linux/amd64` al servicio `basex` (funciona por emulación).

## Arranque sin Docker

```bash
cd backend
python -m venv .venv
source .venv/Scripts/activate     # Linux/macOS: source .venv/bin/activate
pip install -e ".[dev]"
uvicorn app.main:app --host 127.0.0.1 --port 8000 --reload
```

Sin `ANUARIO_DATABASE_URL` ni `ANUARIO_BASEX_URL` arranca con repositorio en
memoria y seis personajes de ejemplo: suficiente para probar la API. Para usar
los servicios reales, apunta las variables a `127.0.0.1` y levanta solo
`postgres` y `basex` con Compose.

## Variables de entorno

Todas llevan el prefijo `ANUARIO_`. El `.env` no se versiona; `.env.example`
documenta las claves sin valores reales.

| Variable | Uso | Defecto |
| --- | --- | --- |
| `ANUARIO_JWT_SECRETO` | Firma HS256 de los tokens | secreto de desarrollo |
| `ANUARIO_DATABASE_URL` | DSN de PostgreSQL | vacío: memoria |
| `ANUARIO_BASEX_URL` / `_USUARIO` / `_CLAVE` | BaseX REST | vacío: memoria |
| `ANUARIO_BASEX_ESPERA_S` | Margen de espera al enlazar BaseX | 40 |
| `ANUARIO_DATOS_DIR` | Medios, instantáneas, caché, exportaciones y `logs/backend.log` (rota cada noche, 30 días) | `datos` |
| `ANUARIO_ADMIN_CORREO` / `_CLAVE` | Cuenta ADMIN sembrada al arrancar | `admin@anuario.test` |
| `ANUARIO_AUROR_CORREO` / `_CLAVE` | Cuenta AUROR sembrada al arrancar | `auror@anuario.test` |
| `ANUARIO_SEMBRAR_DEMO` | Seis personajes de ejemplo sin PostgreSQL | `true` |
| `ANUARIO_POTTERDB_URL` | API externa | `https://api.potterdb.com/v1` |
| `ANUARIO_POTTERDB_IMAGENES` / `_IMAGEN_TIMEOUT_S` | Descarga el retrato de la ficha importada | `true` / `20` |

## Roles

| Rol | Puede |
| --- | --- |
| `VISITANTE` | Leer catálogo, casas, XML, medios y caché |
| `AUROR` | Además: alta, edición, autorretrato, vídeo, ubicación muggle, CSV e informes |
| `ADMIN` | Además: baja lógica, importación, edición editorial del XML y consulta XQuery |

Login: `POST /api/v1/auth/token` con `{"correo": "...", "clave": "..."}`. La
respuesta usa nombres OAuth2 (`access_token`, `token_type`, `expires_in`). El
token dura 30 minutos y lleva el rol dentro: la API no guarda sesiones.

## Endpoints (`/api/v1`)

Rutas canónicas del contrato; las castellanas de la versión anterior siguen
funcionando como alias (`/personajes`, `/xml/personajes`, `/importacion`) pero no
aparecen en el OpenAPI.

| Método | Ruta | Rol |
| --- | --- | --- |
| GET | `/health` | público |
| POST | `/auth/token` · GET `/auth/yo` | público · autenticado |
| GET | `/casas` | público |
| GET | `/characters` (`q`, `casa`, `rol`, `orden`, `page`, `tamano`) | público |
| GET | `/characters/{id}` | público |
| POST · PATCH | `/characters` · `/characters/{id}` | AUROR, ADMIN |
| DELETE | `/characters/{id}` | ADMIN |
| PUT | `/characters/{id}/ubicacion` | AUROR, ADMIN |
| POST | `/characters/{id}/imagen` · `/video` | AUROR, ADMIN |
| GET | `/media/{sha256}` · `/media/{sha256}/miniatura` | público |
| GET | `/cache/anu` · `/cache/anu/estado` | público |
| GET | `/export/csv` | AUROR, ADMIN |
| POST | `/import/potterdb` · `/import/csv` | ADMIN |
| GET | `/reviews` (`personaje`, `estado`) | ADMIN |
| PATCH | `/reviews/{id}` | ADMIN |
| GET | `/xml/characters` · `/xml/characters/{slug}` | público |
| PUT | `/xml/characters/{slug}` · POST `/xml/reindexar`, `/xml/validar`, `/xml/consulta` | ADMIN |
| GET | `/informes/anuario` | AUROR, ADMIN |
| GET | `/logs?limite=1..200` (últimas líneas de `backend.log`, ya enmascaradas) | ADMIN |

### Importación bajo demanda

`POST /import/potterdb` acepta `{"slug": "harry-potter"}` o
`{"busqueda": "Potter", "casa": "Gryffindor", "maximo": 5}`. Devuelve
`{importados, actualizados, conservados, reutilizados, descartados, origen,
pendientes, personajeId}` o, si la búsqueda da varias coincidencias,
`candidatos` sin guardar nada. `personajeId` es la ficha resultante y
`pendientes` la lista de datos que necesitan una decisión humana.

La reimportación respeta lo editado: la tabla `personaje` guarda en
`campos_editados` qué campos tocó el anuario y el UPSERT los conserva. Con
`forzarOrigen: true` se aceptan los valores de PotterDB y se limpia la marca.

Si la ficha trae `attributes.image`, la imagen se descarga y se guarda como un
retrato más: JPEG de 1080 px con miniatura en el volumen de datos. Un retrato que
ya exista no se pisa, y `ANUARIO_POTTERDB_IMAGENES=false` desactiva la descarga.
El volcado masivo no está expuesto; para preparar una máquina nueva:

```bash
python -m app.volcado        # todo el catálogo
python -m app.volcado 5      # cinco páginas
```

### Datos dudosos (revisión humana)

Un valor de PotterDB que no se puede normalizar sin dudas no bloquea la
importación: la ficha se guarda con el valor seguro (`Sin casa`, `NULL` o el
texto recortado) y el original queda en la tabla `revision_pendiente`. Cada
pendiente guarda el campo, el valor de origen, una propuesta, el motivo y la
lista de valores admitidos.

| Motivo | Cuándo se usa |
| --- | --- |
| `DESCONOCIDO` | la casa o el rol no están en el dominio |
| `AMBIGUO` | dos años distintos o dos categorías de rol en la misma ficha |
| `FUERA_DE_RANGO` | año fuera de 1000–2026, longitud de varita ≤ 0 o > 40 cm |
| `SOBRE_LIMITE` | nombre de más de 80, alias de más de 60, madera de más de 40, núcleo de más de 60, descripción de más de 4000 |
| `FORMATO` | longitud de varita sin número o `id` de origen que no es UUID |
| `APROXIMADO` | el año viene con «circa», «c.», «antes de»… |

`GET /reviews?estado=PENDIENTE&personaje=harry-potter` lista lo que falta.
`PATCH /reviews/{id}` recibe `{"accion": "ACEPTAR", "valor": "Slytherin"}` o
`{"accion": "DESCARTAR"}`. Con `ACEPTAR` y sin `valor` se aplica la propuesta;
el valor escrito se valida con las mismas reglas que el resto de la API y se
resincroniza el XML. `DESCARTAR` no toca la ficha. Reimportar la misma ficha no
duplica el pendiente ni vuelve a preguntar lo ya resuelto.

### XML editorial

El documento tiene identidad (espejo de solo lectura) y editorial. `PUT
/xml/characters/{slug}` recibe `{biografia, citas, curiosidades, etiquetas}`,
valida contra el XSD, escribe con XQuery Update y devuelve `ETag`. Si se envía
`If-Match` con una huella antigua responde 409 `CONFLICTO_EDICION`.
`POST /xml/reindexar` crea los documentos que falten y fusiona solo la
identidad: nunca reconstruye la biografía.

Los errores siempre tienen la forma `{"codigo", "mensaje", "traza_id"}` y cada
respuesta incluye `X-Request-Id`, que es el mismo identificador de los logs JSON.

## Estructura

```
app/
  core/        configuración, logs JSON, errores, JWT, Argon2id y migraciones
  modelos/     modelo canónico del anuario (alias camelCase del contrato)
  repos/       protocolos, memoria, PostgreSQL, BaseX y almacén de medios
  servicios/   catálogo, medios, importación, normalizador, revisión, CSV, XML, caché, informes
  routers/     entrada HTTP: valida, delega y serializa
sql/           tipos compuestos, dominio, esquema con herencia y semilla
sql/migraciones/  columnas nuevas aplicadas al arrancar sobre volúmenes existentes
xsd/           esquema que valida la ficha editorial antes de entrar en BaseX
tests/         suite con TestClient y repositorios en memoria
```

Las dependencias van en un solo sentido: `routers -> servicios -> repos`. Ningún
router construye SQL y ningún repositorio decide reglas de negocio.

## Pruebas y calidad

```bash
pytest --cov=app --cov-report=term-missing --cov-fail-under=80
ruff check .
mypy app
```

Las pruebas de vídeo se saltan si el equipo no tiene `ffprobe`; el resto de la
suite no necesita PostgreSQL ni BaseX.

## Datos generados

`datos/medios` (binarios e `indice.json`), `datos/instantaneas` (MessagePack tras
cada importación) y `datos/exportaciones` (sobre `anuario.anu`). No se versionan.
