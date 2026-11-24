# API del Anuario Digital de Hogwarts

Backend del Reto 3. Es el núcleo del sistema: importa personajes de PotterDB, los
normaliza y los conserva en cinco formatos —JSON de origen, CSV, XML validado en
BaseX, instantánea binaria MessagePack y PostgreSQL objeto-relacional— para que
los tres clientes (JavaFX, Unity y Android) consuman una única API.

Contrato de referencia: `reto3/Contrato-Reto3-Anuario-Hogwarts.docx` (apartados 5
a 11) y `reto/Pliego Reto 03 (Conjunto).md`.

## Arranque rápido

Con PostgreSQL y BaseX mediante Docker Compose:

```bash
cd backend
cp .env.example .env          # rellena ANUARIO_JWT_SECRETO
docker compose up -d --build  # API en http://127.0.0.1:8000
curl http://127.0.0.1:8000/health
```

Sin Docker (desarrollo y pruebas), la API arranca con repositorio en memoria y
seis personajes de ejemplo:

```bash
cd backend
python -m venv .venv
source .venv/Scripts/activate     # Linux/macOS: source .venv/bin/activate
pip install -e ".[dev]"
uvicorn app.main:app --host 127.0.0.1 --port 8000 --reload
```

Cuentas de la demo en Compose: `admin@anuario.local` / `Admin12345` y
`auror@anuario.local` / `Auror12345`. La base XML es BaseX 12.4 —el registro
oficial ya no publica la rama 11, y el REST y XQuery usados son los mismos— con
su interfaz en `http://127.0.0.1:1984/rest` (usuario `admin`).

Documentación interactiva: `http://127.0.0.1:8000/docs` y el contrato formal en
`/openapi.json`.

## Variables de entorno

Todas llevan el prefijo `ANUARIO_`. El `.env` no se versiona; `.env.example`
documenta las claves sin valores reales.

| Variable | Uso | Defecto |
| --- | --- | --- |
| `ANUARIO_JWT_SECRETO` | Firma HS256 de los tokens | secreto de desarrollo |
| `ANUARIO_DATABASE_URL` | DSN de PostgreSQL | vacío: memoria |
| `ANUARIO_BASEX_URL` / `_USUARIO` / `_CLAVE` | BaseX REST | vacío: memoria |
| `ANUARIO_DATOS_DIR` | Medios, instantáneas y exportaciones | `datos` |
| `ANUARIO_ADMIN_CORREO` / `_CLAVE` | Cuenta ADMIN sembrada al arrancar | `admin@anuario.test` |
| `ANUARIO_AUROR_CORREO` / `_CLAVE` | Cuenta AUROR sembrada al arrancar | `auror@anuario.test` |
| `ANUARIO_SEMBRAR_DEMO` | Seis personajes de ejemplo sin PostgreSQL | `true` |
| `ANUARIO_POTTERDB_URL` | API externa | `https://api.potterdb.com/v1` |

## Roles

| Rol | Puede |
| --- | --- |
| `VISITANTE` | Leer catálogo, casas, XML y medios |
| `AUROR` | Además: alta, edición, autorretrato, vídeo, ubicación muggle, CSV e informes |
| `ADMIN` | Además: baja lógica, importación, modificación XML y consulta XQuery |

Login: `POST /api/v1/auth/token` con `{"correo": "...", "clave": "..."}`. La
respuesta usa nombres OAuth2 (`access_token`, `token_type`, `expires_in`), así
que los tres clientes pueden apoyarse en librerías estándar. El token dura 30
minutos y lleva el rol dentro: la API no guarda sesiones.

## Endpoints (`/api/v1`)

| Método | Ruta | Rol |
| --- | --- | --- |
| GET | `/health` | público |
| POST | `/auth/token` · GET `/auth/yo` | público · autenticado |
| GET | `/casas` | público |
| GET | `/personajes` (`q`, `casa`, `rol`, `orden`, `page`, `tamano`) | público |
| GET | `/personajes/{id}` · `/personajes/{id}/binario` | público |
| POST · PATCH | `/personajes` · `/personajes/{id}` | AUROR, ADMIN |
| DELETE | `/personajes/{id}` | ADMIN |
| PUT | `/personajes/{id}/ubicacion-muggle` | AUROR, ADMIN |
| POST | `/personajes/{id}/autorretrato` · `/video` | AUROR, ADMIN |
| GET | `/media/{sha256}` · `/media/{sha256}/miniatura` | público |
| GET | `/export/csv` | AUROR, ADMIN |
| POST | `/importacion/potterdb` · `/importacion/csv`; GET `/importacion/{id}` | ADMIN |
| GET | `/xml/personajes` · `/xml/personajes/{slug}` | público |
| PUT | `/xml/personajes/{slug}` · POST `/xml/consulta` | ADMIN |
| GET | `/informes/anuario` | AUROR, ADMIN |

Los errores siempre tienen la forma `{"codigo", "mensaje", "traza_id"}` y cada
respuesta incluye `X-Request-Id`, que es el mismo identificador que aparece en
los logs JSON.

## Estructura

```
app/
  core/        configuración, logs JSON, errores normalizados, JWT y Argon2id
  modelos/     modelo canónico del anuario (alias camelCase del contrato)
  repos/       protocolos, memoria, PostgreSQL, BaseX y almacén de medios
  servicios/   catálogo, medios, importación, normalizador, CSV, XML, binario, informes
  routers/     entrada HTTP: valida, delega y serializa
sql/           tipos compuestos, dominio, esquema con herencia y semilla
xsd/           esquema que valida cada documento XML antes de entrar en BaseX
tests/         suite con TestClient y repositorios en memoria
```

Las dependencias van en un solo sentido: `routers -> servicios -> repos`. Ningún
router construye SQL y ningún repositorio decide reglas de negocio.

## Decisiones que conviene conocer

- **Repositorio en memoria además del SQL.** El job `backend` del CI ejecuta
  `pytest` sin servicios; ambos repositorios comparten interfaz, así que el
  cambio es una variable de entorno. PostgreSQL sigue siendo la fuente de verdad
  en despliegue y es donde se demuestran los mecanismos objeto-relacionales.
- **El slug no se regenera** al editar: es la clave natural que comparten SQL,
  XML, CSV y binario.
- **La importación no pisa el trabajo del anuario**: el UPSERT por slug conserva
  autorretrato, vídeo y ubicación muggle.
- **Medios por huella SHA-256** en `datos/medios/{aa}/`, con `ETag` inmutable y
  `Range` para el vídeo; la base solo guarda metadatos y referencias.
- **MessagePack** en lugar de `pickle` (no ejecuta código) o serialización Java
  (no ata el formato a una plataforma).

## Pruebas y calidad

```bash
pytest --cov=app --cov-report=term-missing --cov-fail-under=80
ruff check .
mypy app
```

Las pruebas de vídeo se saltan si el equipo no tiene `ffprobe`; el resto de la
suite no necesita PostgreSQL ni BaseX.

## Datos generados

`datos/medios` (binarios y `indice.json`), `datos/instantaneas` (MessagePack del
catálogo tras cada importación) y `datos/exportaciones`. No se versionan.
