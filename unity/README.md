# 🏰 RETO 3 – Anuario Digital de Hogwarts

## 📖 Descripción del proyecto

**Anuario Digital de Hogwarts** es una aplicación 3D desarrollada en Unity que permite explorar una sala de exposiciones inspirada en el universo de Harry Potter. El usuario puede recorrer el escenario, descubrir personajes, interactuar con retratos mágicos y consultar información del anuario mediante una conexión con una API propia.

El objetivo es ofrecer una experiencia inmersiva que combine exploración, interacción, animaciones y consulta dinámica de información.

---

## ✨ Funcionalidades principales

### 🏛️ 1. Exploración del escenario

- Escenario 3D ambientado en una sala de exposiciones de Hogwarts.
- Entorno decorado con cuadros, retratos, iluminación y elementos ambientales.
- Cámara en primera persona.
- Movimiento del jugador mediante teclado y ratón.
- Sistema de colisiones para evitar atravesar los elementos del escenario.
- Interacción con los objetos del entorno.

### 🖼️ 2. Cuadros y retratos interactivos

Los cuadros permiten consultar información de diferentes personajes del universo de Harry Potter.

- Diferentes retratos distribuidos por la sala.
- Retratos animados mediante vídeos reproducidos dentro de los cuadros.
- Detección de cuadros mediante un sistema de raycast desde la cámara.
- Resaltado visual del cuadro cuando el jugador lo observa.
- Indicador en pantalla que informa de cuándo es posible interactuar.
- Interacción mediante la tecla **E**.
- Apertura de una ficha informativa del personaje seleccionado.
- Consulta de información dinámica mediante la API.
- Aplicación de un efecto visual sepia a las imágenes de los personajes.
- Control de los retratos para evitar que las animaciones continúen durante los menús.

### 📚 3. Fichas de personajes

Al interactuar con un cuadro se muestra una ficha con información del personaje.

La ficha puede incluir:

- Nombre.
- Casa de Hogwarts.
- Rol o categoría.
- Descripción o biografía.
- Imagen o retrato del personaje.

La información se obtiene de la API, evitando tener que introducir manualmente los datos de cada personaje en los elementos visuales de Unity.

El jugador puede cerrar la ficha y continuar explorando la sala.

### 🧙 4. Sistema de NPCs

La aplicación incorpora personajes no jugables con los que el usuario puede interactuar.

- Detección de NPCs cercanos.
- Indicador visual de interacción.
- Apertura de diálogos.
- Sistema de conversaciones con diferentes frases.
- Avance de los diálogos mediante la tecla **N**.
- Cierre automático al finalizar la conversación.
- Control del movimiento del jugador mientras se desarrolla el diálogo.

### ✨ 5. Sistema de hechizos

La aplicación dispone de un HUD para mostrar los hechizos disponibles.

**Accio**
- Hechizo asociado a la atracción de objetos.
- Sistema de reutilización mediante tiempo de enfriamiento (*cooldown*).
- Indicador visual que cambia de color mientras está en enfriamiento.

**Revelio**
- Permite detectar elementos mágicos, incluidos cuadros robados.
- Sistema de reutilización mediante cooldown.
- Indicador visual del estado de disponibilidad.

**Lumos**
- Hechizo que permite activar y desactivar la iluminación de la varita.
- Indicador visual que muestra si está activo o inactivo.
- El icono aumenta su brillo cuando el hechizo está activado.

El HUD se oculta automáticamente cuando el jugador consulta una ficha de un cuadro o mantiene una conversación con un NPC.

### 🎮 6. Menú de inicio y pausa

La aplicación incorpora un sistema de menús para controlar la partida.

**Menú de inicio**
- Pantalla inicial.
- Botón para empezar la partida.
- Botón para salir de la aplicación.

**Menú de pausa**
- Apertura mediante la tecla ESC.
- Botón para continuar.
- Opción para reiniciar la partida.
- Opción para volver al menú de inicio.
- Opción para salir al escritorio.

**Menú de confirmación**
- Confirmación antes de realizar determinadas acciones de salida.
- Posibilidad de cancelar y volver al menú anterior.

Al abrir los menús se detiene la simulación del juego y las animaciones de los retratos. Al continuar, se reanuda la partida.

---

## 🔌 7. Conexión con la API

La aplicación Unity se comunica con la API del Anuario Digital de Hogwarts para obtener información de los personajes.

**Dirección base de la API:**

`https://anuario-api.tailcfa8c2.ts.net/api/v1`

Entre las operaciones utilizadas se encuentran:

- Búsqueda de personajes.
- Consulta de información individual.
- Obtención de imágenes asociadas a los personajes.
- Recepción de datos en formato JSON.

La comunicación permite mantener los datos centralizados y mostrar información actualizada sin duplicarla en la escena.

---

## ⚙️ 8. Optimización y rendimiento

La aplicación incorpora un sistema de optimización para mejorar el rendimiento durante la ejecución.

- Límite de 60 FPS.
- Gestión dinámica de sombras.
- Priorización de las luces más cercanas al jugador.
- Ajustes de resolución interna mediante URP cuando se detecta una GPU integrada.
- Gestión de la reproducción de vídeos de los retratos.
- Pausa y reanudación de las animaciones al abrir y cerrar los menús.

El objetivo es mantener una experiencia fluida sin perder las funcionalidades visuales del escenario.

---

## 🛠️ 9. Tecnologías utilizadas

| Tecnología | Utilización |
|---|---|
| Unity 6.3 LTS | Desarrollo del entorno 3D |
| C# | Programación de la aplicación |
| Universal Render Pipeline (URP) | Renderizado e iluminación |
| Unity Input System | Gestión de controles |
| UnityWebRequest | Comunicación HTTP con la API |
| Newtonsoft.Json | Procesamiento de respuestas JSON |
| TextMeshPro | Textos e interfaces |
| Video Player | Reproducción de retratos animados |
| Render Texture | Visualización de vídeos dentro de los cuadros |
| Git y GitHub | Control de versiones y trabajo colaborativo |

---

## 📂 10. Organización del proyecto

La estructura de Unity se organiza en diferentes carpetas para separar los recursos y facilitar el mantenimiento.

```text
Assets/
├── Animations/
├── Materials/
├── Models/
├── Prefabs/
├── Scenes/
├── Scripts/
├── Resources/
└── Videos/
```

*La estructura es orientativa: los nombres y subcarpetas pueden variar según la organización definitiva del proyecto.*

---

## 🎮 11. Controles

| Tecla / Acción | Funcionalidad |
|---|---|
| W | Avanzar |
| A | Moverse a la izquierda |
| S | Retroceder |
| D | Moverse a la derecha |
| Ratón | Controlar la cámara |
| E | Interactuar con cuadros y elementos |
| N | Avanzar en los diálogos |
| ESC | Abrir o cerrar el menú de pausa |
| Botones del HUD | Consultar el estado de los hechizos |

Los controles de los hechizos dependen de las asignaciones configuradas en el sistema de entrada del proyecto.

---

## 🚀 12. Ejecución

Para abrir el proyecto:

1. Instalar Unity Hub.
2. Instalar la versión Unity 6.3 LTS.
3. Clonar el repositorio de GitHub.
4. Abrir el proyecto desde Unity Hub.
5. Esperar a que Unity importe los recursos.
6. Abrir la escena principal.
7. Comprobar que los componentes y referencias de la escena están correctamente asignados.
8. Ejecutar el proyecto mediante el botón **Play**.

Para utilizar las consultas de personajes es necesario que la API esté disponible y accesible desde el equipo.

---

## 🎯 13. Objetivo final

El proyecto busca transformar la consulta tradicional de un anuario en una experiencia interactiva en tres dimensiones.

A través de la exploración, los retratos mágicos, los personajes no jugables, los hechizos y la conexión con una API propia, el usuario puede descubrir información del universo de Hogwarts de una manera más visual e inmersiva.

**Proyecto desarrollado como parte del RETO 3 – Anuario Digital de Hogwarts.**