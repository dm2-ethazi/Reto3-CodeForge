# API del Anuario Digital de Hogwarts

Backend del Reto 3. Es el núcleo del sistema: importa personajes de PotterDB bajo
demanda, los normaliza y los conserva en cinco formatos —JSON de origen, CSV, XML
editorial validado en BaseX, sobre binario MessagePack y PostgreSQL
objeto-relacional— para que los tres clientes (JavaFX, Unity y Android) consuman
una única API.

Cada dato tiene un dueño (contrato 4.4): PostgreSQL guarda los hechos y la
procedencia; BaseX, la ficha editorial (biografía, citas, curiosidades y
etiquetas) con un espejo de identidad para XQuery.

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
