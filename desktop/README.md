# Anuario Digital de Hogwarts · cliente de escritorio

Cliente JavaFX del Reto 3 de CodeForge. Es una de las tres caras del Anuario
Digital de Hogwarts, junto a la app Android y el recorrido 3D de Unity: consulta
y edita el catálogo de personajes contra la API del reto, genera el informe PDF
con JasperReports, guarda una copia sin conexión en la caché `.anu` y edita el
bloque editorial que vive en la base XML (BaseX).

El cliente no guarda datos propios ni habla con ninguna base de datos: todo pasa
por la API, que es la que decide los permisos y valida lo que se escribe.

## Dónde está el ejecutable

El ejecutable es un **fat JAR**: un único archivo con la aplicación, JavaFX y
sus librerías nativas, JasperReports y las tipografías. No hace falta instalar
JavaFX aparte.

| Sistema | Archivo |
| --- | --- |
| Windows | `desktop/target/anuario-desktop-win.jar` |
| Linux | `desktop/target/anuario-desktop-linux.jar` |

La carpeta `target/` no se sube al repositorio: el JAR se genera con una sola
orden desde `desktop/` (ver [Compilar y empaquetar](#compilar-y-empaquetar)):

```bash
./mvnw -DskipTests package      # o, igual de válido: ./mvnw jar:jar
java -jar target/anuario-desktop-win.jar
```

`jar:jar` también funciona tras `clean` y desde el panel de Maven de IntelliJ o
NetBeans, que lo lanzan como `org.apache.maven.plugins:maven-jar-plugin:jar`: la
extensión `anuario-ciclo-jar` (en `herramientas/ciclo-jar`) lo convierte en
`package`. El JAR correcto pesa unos 30 MB; si sale de pocos KB, la extensión no
se ha cargado (borra `~/.m2/repository/com/codeforge/anuario-ciclo-jar` y repite).

En Windows el wrapper es `mvnw.cmd`. Al arrancar por `classpath`, JavaFX avisa
de que las clases vienen de un módulo sin nombre; es esperado y no afecta al uso.

## Requisitos

- **JDK 21 o superior** (Temurin 21 LTS de referencia). Maven no hace falta: el
  wrapper `mvnw` ya está incluido y descarga la versión 3.9.9.
- **Conexión con la API del anuario.** Por defecto se usa la desplegada en
  `https://anuario-api.tailcfa8c2.ts.net/api/v1` (documentación en `/docs`). Para
  usar otra instancia, ver [Cambiar el servidor](#cambiar-el-servidor).
- **En Linux:** GTK 3 y fontconfig (`libgtk-3-0` en Debian/Ubuntu).
- Una cuenta del anuario, dada de alta en el backend. La pide la pantalla de
  acceso.

## Manual de uso

### 1. Acceso

Al abrir la aplicación aparece la pantalla de acceso con el escudo de CodeForge.

1. Escribe el **correo** y la **contraseña**. El ojo del campo muestra u oculta
   la clave.
2. Pulsa **Entrar** o `Intro`.
3. El punto del pie indica el estado de la API: oro parpadeante mientras se
   comprueba, verde si responde y granate si no hay conexión, siempre con una
   frase al lado.

Si las credenciales no son válidas, el aviso «Usuario o contraseña incorrectos»
aparece en rojo bajo el formulario. **Ajustes del servidor** cambia la dirección
de la API, y `F1` abre la ayuda de teclado.

La sesión vive solo en memoria: la contraseña y el token no se guardan en el
equipo, caducan a los 30 minutos que anuncia el servidor y se descartan al cerrar
la ventana.

### 2. Lo que puede hacer cada rol

El rol lo asigna el servidor y la interfaz desactiva lo que no está permitido,
explicándolo en un aviso al pasar el ratón. La última palabra es siempre de la
API.

| Rol | Puede |
| --- | --- |
| Visitante | Consultar el catálogo, las fichas, el informe y la caché. |
| Auror | Además, crear y editar fichas, ubicaciones, autorretratos y vídeos. |
| Administración | Además, borrar fichas, importar de PotterDB, revisar datos dudosos y editar el bloque editorial. |

### 3. El anuario

La ventana principal tiene tres columnas:

- **Filtros** (izquierda): casa y rol. Los filtros se combinan entre sí.
- **Listado** (centro): fichas con foto, nombre, casa, rol y lugar muggle.
  Arriba está el buscador (`Ctrl+B`), que busca por nombre, alias o descripción,
  y el orden; abajo, la paginación y la hora de la última carga. `F5` recarga.
- **Ficha** (derecha): la ficha seleccionada con su retrato, datos, varita,
  ubicación muggle, medios y bloque editorial.

### 4. Crear y editar fichas

- **Nueva ficha** (`Ctrl+N`) abre el formulario de alta. El slug se deriva del
  nombre y los alias se añaden como etiquetas con `Intro`.
- **Editar ficha** (o `Intro` sobre una fila) abre el mismo formulario relleno.
  Solo se envía lo que ha cambiado (`PATCH`).
- Los errores de validación del servidor marcan en rojo el campo culpable, con
  el mensaje de la API.
- **Ubicación** guarda la latitud, la longitud y el nombre del lugar muggle
  favorito.
- **Autorretrato** y **Vídeo** abren el diálogo de medios: imagen JPG, PNG o WebP
  de hasta 5 MiB y vídeo MP4 o WebM de hasta 60 MiB y 60 segundos. La foto subida
  a mano sustituye al retrato importado.
- **Eliminar** pide confirmación antes de borrar.

### 5. Importar de PotterDB y revisar datos dudosos

**Importar** busca en PotterDB por nombre o slug, como mucho 20 fichas por
búsqueda. Si hay varias coincidencias se elige el candidato. El resumen indica
cuántas fichas se han importado, actualizado, conservado o reutilizado.

Lo que PotterDB no entrega en la forma del contrato no bloquea la importación:
la ficha entra y el valor queda pendiente. El diálogo de **Revisión** pide
normalizarlo (`Normalizar`) o dejarlo fuera del campo (`No normalizar`) con un
`PATCH /reviews/{id}`.

### 6. Informes

**Informes** muestra los recuentos de `/informes/anuario` con barras por casa y
ofrece dos exportaciones:

- **PDF**, compuesto en el propio cliente con JasperReports. La primera parte
  lleva el membrete de CodeForge, la tabla por casa y rol y las cifras del
  material del catálogo. Le sigue la **galería de retratos**
  (`retratos.jrxml`): foto, nombre, casa y rol de hasta 40 fichas del listado,
  con los filtros activos, en una rejilla de cuatro columnas. El autorretrato
  gana al retrato importado y una ficha sin foto deja su hueco con «Sin foto».
- **CSV** del listado con los filtros activos.

### 7. Caché sin conexión y editorial

- **Caché `.anu`:** descarga el catálogo en un sobre MessagePack y lo guarda en
  `~/.anuario/anuario.anu`. Se comprueba la huella SHA-256 contra el `ETag` y
  contra la que declara el propio sobre. El diálogo indica la fecha de los datos
  y si la copia está al día.
- **Editorial XML:** edita los párrafos y las etiquetas del documento de BaseX.
  Se envía con `If-Match`: si otra persona lo cambió, el guardado se bloquea en
  vez de pisar su trabajo.

### 8. Idioma

La interfaz está en castellano, euskera e inglés. Arranca en el idioma del
sistema si es uno de los tres y se cambia con los botones **ES · EU · EN** de la
barra superior del anuario; la elección se recuerda en las preferencias del
usuario.

## Cómo está hecha

### Capas

```
AnuarioApp ─▶ Navegacion ─▶ controlador/ (FXML)  ─▶ servicio/ ─▶ ApiCliente ─▶ API REST
                 │                 │                    │
                 └─ Dialogos       └─ utiles/            └─ modelo/ (records del contrato)
```

- **`AnuarioApp` y `Lanzador`:** punto de entrada. `Lanzador` arranca
  `AnuarioApp` para que el fat JAR funcione por `classpath`. `AnuarioApp` carga
  las tipografías, el idioma y el cliente HTTP, y pone el escudo de CodeForge
  como icono en todas las ventanas.
- **`navegacion/`:** `Navegacion` cambia de pantalla (acceso ↔ anuario) sobre
  una sola escena. `Dialogos` abre los diálogos modales con la misma cabecera y
  la hoja de estilo, y da también ese estilo a los avisos (`Alert`).
- **`controlador/`:** un controlador por vista FXML. Solo pinta y reacciona; no
  contiene reglas de negocio.
- **`servicio/`:** las operaciones del anuario (sesión, fichas, medios, informe,
  caché y editorial). `ApiCliente` es el único que habla HTTP (`java.net.http`,
  JSON con Jackson y token `Bearer`).
- **`modelo/`:** records inmutables con las formas del contrato y sus
  invariantes. Los errores de la API llegan como `ErrorApi`, con código, mensaje
  y traza.
- **`utiles/`:** formato, avisos legibles, iconos SVG, fuentes, escala
  tipográfica y textos traducidos (`I18n`).

### Decisiones

- **Hilos:** cada llamada a la API y cada PDF se ejecutan en un `Task` de JavaFX
  en un hilo aparte, con indicador de progreso. La interfaz nunca se bloquea y
  un fallo se muestra como aviso, sin cerrar la aplicación.
- **El servidor manda:** las validaciones del cliente son una comodidad; los
  permisos y las reglas los aplica la API. Sus mensajes se muestran tal cual.
- **Sin credenciales en disco:** la sesión vive en memoria. Los logs usan
  `System.Logger` y nunca escriben el token ni la contraseña.
- **Vistas en FXML:** las 13 vistas están en
  `src/main/resources/com/codeforge/anuario/vista/` y solo importan clases
  estándar de JavaFX, así que se abren y se editan en **Scene Builder**.
- **Informe en el cliente:** el PDF lo compone JasperReports con los datos de
  la API; el servidor no genera ni guarda PDF.
- **Proyecto no modular:** JavaFX viaja como dependencia normal y el JAR se
  ejecuta por `classpath`, para que el mismo código sirva en `javafx:run` y en el
  fat JAR.

## Interfaz y diseño

La ventana sigue la maqueta del contrato: 1280×800, barra superior de 66 px,
columna de filtros de 228 px, listado flexible y ficha de 372 px, filas de 50 px
y pie de 34 px. La barra de título es la nativa del sistema.

El acceso es una sola ventana de 900×560: portada nocturna de 360 px y
formulario sobre pergamino. Los ajustes y la ayuda son diálogos. Los diálogos de
trabajo comparten la cabecera nocturna, el cuerpo claro y el pie con la nota y
las acciones, de modo que todas las ventanas se ven como una sola aplicación.

- **Paleta del contrato (9.1):** Azul Noche `#16233A`, Verde Invernadero
  `#2E5247`, Bronce de Runas `#B8874A`, Oro Snitch `#D9B25F`, Pergamino Ahumado
  `#F2E8D5`, Granate `#7A2E33` y Ceniza `#3B4046`.
- **Tipografías incluidas en el JAR:** Source Serif 4 (títulos), Inter
  (interfaz) y JetBrains Mono (datos técnicos), todas con licencia OFL.
- **Marca:** escudo de CodeForge en `marca/logo-32.png` y `marca/logo-256.png`
  (icono de ventana y cabeceras); los sellos `sello-*.png` se usan en el informe.

## Teclado y accesibilidad

El apartado 9.4 del contrato se aplica en toda la interfaz:

| Requisito | Cómo se cumple |
| --- | --- |
| Rol y nombre accesible | `accessibleRole`, `accessibleText` y `accessibleHelp` en cada control; etiquetas asociadas con `labelFor`. |
| Navegación por teclado | Tabulación lógica, botones por defecto y de cancelación, `Esc` cierra los diálogos. |
| Atajos | `Ctrl+B` lleva el foco a la búsqueda, `Ctrl+N` abre el alta, `F5` recarga el listado y `F1` abre la ayuda. `Intro` edita la ficha seleccionada. |
| Foco visible | Anillo de 2 px en Oro Snitch (`#D9B25F`) en botones, campos, tablas, listas y chips. |
| Región en vivo | El pie del anuario y los avisos de los diálogos anuncian los cambios de estado. |
| Contraste | La paleta del 9.1 está comprobada entre 4,5:1 y 12,6:1; nunca se usa el color como único mensaje. |
| Textos alternativos | Retratos, autorretratos y pósteres llevan descripción; el vídeo incluye una línea textual y se avisa de que no tiene subtítulos. |
| Tamaño de fuente | La raíz de cada vista toma el tamaño del sistema (`Font.getDefault()`) y la hoja de estilo mide en `em`. Se puede forzar más con `-Danuario.texto=1.25` (máximo 1,6). |

## Ejecutar en desarrollo

```bash
cd desktop
./mvnw javafx:run
```

### Cambiar el servidor

La dirección de la API se cambia con una propiedad de sistema, con una variable
de entorno o desde **Ajustes del servidor** en la pantalla de acceso:

```bash
./mvnw javafx:run -Danuario.api=https://anuario-api.tailcfa8c2.ts.net/api/v1
ANUARIO_API=http://127.0.0.1:8000/api/v1 ./mvnw javafx:run
java -Danuario.api=http://127.0.0.1:8000/api/v1 -jar target/anuario-desktop-win.jar
```

## Compilar y empaquetar

JavaFX lleva sus nativos dentro de artefactos con clasificador (`win`, `linux`),
así que cada JAR se compila en su sistema. El código es el mismo; el nombre del
archivo dice para qué plataforma es:

```bash
# En Windows: anuario-desktop-win.jar
./mvnw -DskipTests package

# En Linux: anuario-desktop-linux.jar (el perfil linux se activa solo)
./mvnw -DskipTests package

# También se puede forzar desde cualquier sistema
./mvnw -DskipTests -Djavafx.platform=linux package
```

`./mvnw jar:jar` también vale, aunque no exista `target/`. El goal `jar:jar`
suelto no compila y dejaría un JAR vacío, así que la extensión
`anuario-ciclo-jar` lo cambia por el ciclo `package` y sale el mismo JAR
completo. Su código está en `herramientas/ciclo-jar` y la versión compilada, en
`.mvn/repositorio`. Si se toca su código, se regenera con
`herramientas/ciclo-jar/construir.sh <carpeta lib de Maven>` y se sube su
versión, porque cada equipo guarda la anterior en `~/.m2`.

### Qué deja el empaquetado en `target/`

| Archivo | Tamaño aprox. | Qué es | ¿Se usa? |
| --- | --- | --- | --- |
| `anuario-desktop-win.jar` (o `-linux.jar`) | ~31 MB | **Fat JAR**: el código de la aplicación más todas sus dependencias (JavaFX con sus nativos, Jackson, JasperReports...), unido por `maven-shade-plugin`. | **Sí.** Es el ejecutable que se entrega y se abre con `java -jar`. |
| `original-anuario-desktop-win.jar` | ~1,8 MB | JAR «fino» que genera `maven-jar-plugin` antes de Shade: solo las clases, FXML, CSS, fuentes e informes `.jrxml` del proyecto, sin librerías. | No. Sin las dependencias falla al arrancar (`ClassNotFoundException`). Shade lo conserva con el prefijo `original-`; se puede borrar. |
| `jacoco.exec` | ~150 KB | Datos de cobertura de los tests que recoge JaCoCo. | Solo para el informe y el umbral del 80 %; no es parte de la aplicación. |

Si el JAR principal pesa unos pocos KB, la extensión no se ha cargado y no hay
nada compilado dentro: borra `~/.m2/repository/com/codeforge/anuario-ciclo-jar`
y vuelve a empaquetar.

## Pruebas y cobertura

```bash
./mvnw verify
```

El umbral es bloqueante: **80 % de líneas** sobre la lógica (modelo, servicios y
utilidades). La capa JavaFX (`AnuarioApp`, controladores y navegación) queda
fuera de la medida porque sus pruebas necesitan un servidor gráfico; se valida
con las capturas y con la revisión manual de teclado y lector de pantalla. El
job `desktop` de GitHub Actions ejecuta `verify` en cada push y pull request.

Comprobaciones opcionales:

```bash
# Capturas reales de las pantallas, los diálogos y el informe en target/capturas
./mvnw test -Dtest=CapturaAnuarioTest -Danuario.captura=true
./mvnw test -Dtest=CapturaInformeTest -Danuario.captura=true

# Ciclo completo contra la API viva en ANUARIO_API (por defecto, la desplegada)
./mvnw test -Dtest=ComprobacionHito4Test -Danuario.real=true
```

## Estructura

```
desktop/
  pom.xml                 dependencias, JaCoCo, Shade y perfiles win/linux
  mvnw, mvnw.cmd          wrapper de Maven
  .mvn/repositorio/       extensión anuario-ciclo-jar ya compilada
  herramientas/ciclo-jar/ código de la extensión y script para regenerarla
  src/main/java/com/codeforge/anuario/
    AnuarioApp, Lanzador  arranque de la aplicación
    config/               ajustes del cliente y preferencias del usuario
    controlador/          pantallas y diálogos JavaFX
    modelo/               registros del contrato y sus invariantes
    navegacion/           cambio de pantalla y apertura de modales
    servicio/             API, sesión, fichas, medios, informe, caché y editorial
    utiles/               formato, avisos, iconos, fuentes, escala e idioma
  src/main/resources/com/codeforge/anuario/
    vista/                FXML de cada pantalla y diálogo (Scene Builder)
    estilos/              hoja de estilo del contrato
    informes/             plantillas JRXML: informe y galería de retratos
    i18n/                 textos en castellano, euskera e inglés
    marca/                escudo de CodeForge y sellos del informe
    fuentes/              Inter, Source Serif 4 y JetBrains Mono (OFL)
  src/test/java/          pruebas JUnit 5 y capturas
```

## Limitaciones conocidas

- El JAR de Linux se ha comprobado por contenido (21 `.so` y ningún `.dll`),
  pero no se ha ejecutado en un Debian/Ubuntu con entorno gráfico desde este
  equipo Windows.
- La navegación con lector de pantalla y el recorrido completo con teclado se
  revisan a mano; las capturas cubren la composición, no la voz del lector.
- El conflicto `409 CONFLICTO_EDICION` está cubierto con el servidor de prueba;
  reproducirlo contra la API viva exige dos sesiones de administración a la vez.
- La galería del informe incluye como mucho las 40 primeras fichas del listado
  filtrado. Una foto que Java no sabe leer (WebP) sale como «Sin foto».
- El vídeo se sube y se describe en la ficha, pero no se reproduce dentro de la
  aplicación.
