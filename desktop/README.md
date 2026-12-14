# Anuario Digital de Hogwarts · cliente de escritorio

Cliente JavaFX del Reto 3 de CodeForge. Consulta y edita el catálogo del
Anuario contra la API del reto, genera el informe PDF con JasperReports, guarda
la caché `.anu` y edita el bloque editorial que vive en BaseX.

## Requisitos

- JDK 21 (el wrapper de Maven ya está incluido).
- Conexión con la API del anuario. Por defecto se usa la desplegada en
  `https://anuario-api.tailcfa8c2.ts.net/api/v1` (documentación en `/docs`);
  para trabajar contra una instancia local, cambia la dirección como se indica
  más abajo.
- Para el JAR de Linux, GTK 3 y fontconfig (`libgtk-3-0` en Debian/Ubuntu).

## Cómo se ejecuta

```bash
cd desktop
./mvnw javafx:run
```

La dirección de la API se cambia con una propiedad de sistema o con una
variable de entorno:

```bash
./mvnw javafx:run -Danuario.api=https://anuario-api.tailcfa8c2.ts.net/api/v1
ANUARIO_API=http://127.0.0.1:8000/api/v1 ./mvnw javafx:run
```

En Windows el wrapper es `mvnw.cmd`. La sesión vive solo en memoria y caduca a
los 30 minutos que anuncia el servidor; al cerrar la ventana se descarta.

## Interfaz

La ventana sigue la maqueta de `desktop/maqueta/maqueta.html` (referencia local,
fuera del control de versiones): 1280×800, barra superior de 66 px, tres
columnas de 228 px de filtros, listado flexible y ficha de 372 px, filas de
50 px y pie de 34 px. La barra de título es la nativa del sistema, no la
decorativa de la lámina.

El acceso es una sola ventana de 900×560: portada nocturna de 360 px y
formulario sobre pergamino. Los ajustes y la ayuda son diálogos; el alta y la edición comparten
formulario a 720 px, con el slug derivado del nombre y los alias como etiquetas
que se añaden con Intro. Los seis diálogos de trabajo usan la misma cabecera
nocturna, el cuerpo claro y el pie con la nota y las acciones.

## Qué se puede hacer

- **Acceso:** correo y contraseña, con ojo para revelar la clave, ajustes del
  servidor y ayuda de teclado.
- **Catálogo:** búsqueda por nombre, alias o descripción; filtro por casa y rol;
  orden y paginación; ficha con medios, ubicación y editorial.
- **Escrituras:** alta, edición por diferencias, ubicación muggle, autorretrato,
  vídeo, borrado e importación acotada desde PotterDB.
- **Revisión de datos dudosos:** lo que PotterDB no entrega en la forma del
  contrato no bloquea la importación. La ficha entra y el valor queda pendiente;
  el diálogo de revisión pide normalizarlo (`Normalizar`) o dejarlo fuera del
  campo (`No normalizar`) con un `PATCH /reviews/{id}`.
- **Informe:** recuentos y barras por casa de `/informes/anuario` en un diálogo,
  con PDF compuesto por la plantilla JasperReports y CSV del listado filtrado.
- **Caché `.anu`:** sobre MessagePack guardado byte a byte, con la huella
  SHA-256 comprobada contra el `ETag` y contra la que declara el propio sobre.
- **Editorial XML:** párrafos y etiquetas del documento de BaseX, con
  `If-Match`; si otra persona lo cambió, el guardado se bloquea en vez de pisar
  su trabajo.

Los permisos los decide siempre el servidor: la interfaz desactiva lo que el rol
no permite, pero la última palabra es de la API.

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

## Pruebas y cobertura

```bash
./mvnw verify
```

El umbral es bloqueante: **80 % de líneas** sobre la lógica (modelo, servicios y
utilidades). La capa JavaFX (`AnuarioApp`, controladores y navegación) queda
fuera de la medida porque sus pruebas necesitan un servidor gráfico; se valida
con las capturas y con la revisión manual de teclado y lector de pantalla.

Comprobaciones opcionales:

```bash
# Capturas reales de las pantallas y diálogos en target/capturas
./mvnw test -Dtest=CapturaAnuarioTest -Danuario.captura=true

# Ciclo completo contra la API viva en ANUARIO_API (por defecto, la desplegada)
./mvnw test -Dtest=ComprobacionHito4Test -Danuario.real=true
```

## Exportación para Windows y Linux

JavaFX lleva sus nativos dentro de artefactos con clasificador (`win`, `linux`),
así que cada JAR se compila en su sistema. El nombre del archivo dice para qué
plataforma es:

```bash
# En Windows: anuario-desktop-win.jar
./mvnw -DskipTests package

# En Linux: anuario-desktop-linux.jar (el perfil linux se activa solo)
./mvnw -DskipTests package

# También se puede forzar desde cualquier sistema
./mvnw -DskipTests -Djavafx.platform=linux package
```

El resultado es un único JAR con todas las dependencias y las tipografías
dentro:

```bash
java -jar target/anuario-desktop-win.jar
java -jar target/anuario-desktop-linux.jar
```

Al arrancar por `classpath`, JavaFX avisa de que las clases vienen de un módulo
sin nombre; es esperado y no afecta al uso. En Linux hacen falta GTK 3 y
fontconfig.

## Estructura

```
src/main/java/com/codeforge/anuario/
  controlador/   pantallas y diálogos JavaFX
  modelo/        registros del contrato y sus invariantes
  navegacion/    cambio de pantalla y apertura de modales
  servicio/      API, sesión, fichas, medios, informe, caché y editorial
  utiles/        formato, avisos, fuentes y escala tipográfica
src/main/resources/com/codeforge/anuario/
  vista/         FXML de cada pantalla y diálogo
  estilos/       hoja de estilo del contrato
  informes/      plantilla JRXML
  fuentes/       Inter, Source Serif 4 y JetBrains Mono con sus licencias OFL
```

## Limitaciones conocidas

- El JAR de Linux se ha comprobado por contenido (21 `.so` y ningún `.dll`),
  pero no se ha ejecutado en un Debian/Ubuntu con entorno gráfico desde este
  equipo Windows.
- La navegación con lector de pantalla y el recorrido completo con teclado se
  revisan a mano; las capturas cubren la composición, no la voz del lector.
- El conflicto `409 CONFLICTO_EDICION` está cubierto con el servidor de prueba;
  reproducirlo contra la API viva exige dos sesiones de administración a la vez.
