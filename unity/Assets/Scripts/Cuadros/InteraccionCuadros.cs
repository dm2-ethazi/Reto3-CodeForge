
using System.Collections;
using System.Collections.Generic;
using System.Text;
using UnityEngine;
using UnityEngine.InputSystem;
using UnityEngine.UI;
using TMPro;
using Newtonsoft.Json.Linq;

public class InteraccionCuadros : MonoBehaviour
{
    [Header("Referencias del jugador")]
    public Camera camaraJugador;
    public PlayerMovement movimientoJugador;
    public ApiAnuario api;

    [Header("Gestor del indicador")]
    public GestorIndicador gestorIndicador;

    [Header("HUD de hechizos")]
    [SerializeField] private HUDHechizos hudHechizos;

    [Header("Mirilla")]
    public GameObject mirilla;

    [Header("Indicador de interaccion")]
    public GameObject indicadorInteraccion;
    public GameObject teclaE;
    public TMP_Text textoInteraccion;

    [Header("Panel de informacion")]
    public GameObject panelFicha;
    public TMP_Text textoNombre;
    public TMP_Text textoCasa;
    public TMP_Text textoRol;
    public TMP_Text textoDescripcion;
    public Image imagenPersonaje;

    [Header("Filtro fotografico")]
    [Range(0f, 1f)]
    public float intensidadSepia = 0.3f;

    [Header("Desgaste de la fotografia")]
    [Range(0f, 0.15f)]
    public float intensidadDesgaste = 0.045f;

    [Range(0f, 0.1f)]
    public float irregularidadBordes = 0.025f;

    public int semillaDesgaste = 1234;

    [Header("Configuracion")]
    public float distanciaInteraccion = 5f;

    private CuadroInteractuable cuadroActual;
    private bool fichaAbierta;
    private bool consultandoAPI;

    private Texture2D texturaActual;
    private Sprite spriteActual;

    private string rutaRetratoPendiente;

    // =================================
    // INICIO
    // =================================

    private void Start()
    {
        if (gestorIndicador != null)
            gestorIndicador.OcultarTodo();

        if (panelFicha != null)
            panelFicha.SetActive(false);

        Cursor.lockState = CursorLockMode.Locked;
        Cursor.visible = false;
    }

    private void Update()
    {
        if (MenuJuego.Pausado) return;
        if (fichaAbierta || consultandoAPI)
            return;

        DetectarCuadro();
        ComprobarTeclaInteraccion();
    }

    // =================================
    // DETECCION DE CUADROS
    // =================================

    private void DetectarCuadro()
    {
        if (camaraJugador == null)
        {
            CambiarCuadroActual(null);
            return;
        }

        Ray rayo = camaraJugador.ViewportPointToRay(
            new Vector3(0.5f, 0.5f, 0f)
        );

        Debug.DrawRay(
            rayo.origin,
            rayo.direction * distanciaInteraccion,
            Color.red
        );

        RaycastHit[] impactos = Physics.RaycastAll(
            rayo,
            distanciaInteraccion
        );

        System.Array.Sort(
            impactos,
            (a, b) => a.distance.CompareTo(b.distance)
        );

        foreach (RaycastHit impacto in impactos)
        {
            // Ignorar colliders del jugador.
            if (movimientoJugador != null &&
                (impacto.collider.transform == movimientoJugador.transform ||
                 impacto.collider.transform.IsChildOf(
                     movimientoJugador.transform)))
            {
                continue;
            }

            // Si encontramos un NPC, dejamos que
            // InteraccionNPCs gestione el indicador.
            NPCInteractuable npc =
                impacto.collider.GetComponentInParent<NPCInteractuable>();

            if (npc != null)
            {
                QuitarCuadroActual();
                return;
            }

            // Comprobar si estamos mirando un cuadro.
            CuadroInteractuable cuadro =
                impacto.collider.GetComponentInParent<CuadroInteractuable>();

            if (cuadro != null)
            {
                CambiarCuadroActual(cuadro);
                return;
            }
        }

        // No hay NPC ni cuadro delante.
        CambiarCuadroActual(null);
    }

    private void CambiarCuadroActual(
        CuadroInteractuable nuevoCuadro)
    {
        if (cuadroActual == nuevoCuadro)
            return;

        if (cuadroActual != null)
            cuadroActual.QuitarResaltado();

        cuadroActual = nuevoCuadro;

        // Ocultar el HUD cuando se mira un cuadro.
        if (hudHechizos != null)
            hudHechizos.EstablecerMirandoCuadro(
                cuadroActual != null
            );

        if (cuadroActual != null)
        {
            cuadroActual.Resaltar();

            if (gestorIndicador != null)
                gestorIndicador.MostrarCuadro();
        }
        else
        {
            if (gestorIndicador != null)
                gestorIndicador.Ocultar("CUADRO");
        }
    }

    private void QuitarCuadroActual()
    {
        if (cuadroActual != null)
        {
            cuadroActual.QuitarResaltado();
            cuadroActual = null;
        }

        // Dejar de ocultar el HUD al abandonar el cuadro.
        if (hudHechizos != null)
            hudHechizos.EstablecerMirandoCuadro(false);

        // No ocultamos el indicador:
        // puede pertenecer al NPC.
        if (gestorIndicador != null)
            gestorIndicador.Ocultar("CUADRO");
    }

    // =================================
    // COMPROBAR TECLA E
    // =================================

    private void ComprobarTeclaInteraccion()
    {
        if (cuadroActual == null)
            return;

        if (Keyboard.current != null &&
            Keyboard.current.eKey.wasPressedThisFrame)
        {
            Interactuar();
        }
    }

    // =================================
    // INTERACCION
    // =================================

    private void Interactuar()
    {
        if (cuadroActual == null)
            return;

        if (cuadroActual.estaRobado)
        {
            if (textoInteraccion != null)
                textoInteraccion.text = "Este cuadro ha sido robado";

            if (teclaE != null)
                teclaE.SetActive(false);

            return;
        }

        if (api == null)
        {
            MostrarError("No se ha asignado ApiAnuario.");
            return;
        }

        string nombre = cuadroActual.personajeId;

        if (string.IsNullOrWhiteSpace(nombre))
        {
            MostrarError(
                "El cuadro no tiene un nombre de personaje."
            );
            return;
        }

        consultandoAPI = true;
        rutaRetratoPendiente = null;

        if (teclaE != null)
            teclaE.SetActive(false);

        if (indicadorInteraccion != null)
            indicadorInteraccion.SetActive(true);

        if (textoInteraccion != null)
            textoInteraccion.text = "Buscando personaje...";

        Debug.Log("[Anuario] Buscando personaje: " + nombre);

        StartCoroutine(
            api.BuscarPersonaje(
                nombre,
                ResultadosBusqueda,
                MostrarError
            )
        );
    }

    // =================================
    // RESULTADOS DE BUSQUEDA
    // =================================

    private void ResultadosBusqueda(JObject respuesta)
    {
        if (respuesta == null)
        {
            MostrarError(
                "La búsqueda no ha devuelto resultados."
            );
            return;
        }

        JArray elementos = respuesta["elementos"] as JArray;

        if (elementos == null || elementos.Count == 0)
        {
            MostrarError(
                "No se ha encontrado el personaje."
            );
            return;
        }

        if (cuadroActual == null)
        {
            MostrarError(
                "No se ha podido identificar el cuadro."
            );
            return;
        }

        string nombreBuscado = cuadroActual.personajeId.Trim();

        JObject personajeEncontrado = null;

        foreach (JToken elemento in elementos)
        {
            string nombre = elemento["nombre"]?.ToString();

            if (!string.IsNullOrWhiteSpace(nombre) &&
                string.Equals(
                    nombre.Trim(),
                    nombreBuscado,
                    System.StringComparison.OrdinalIgnoreCase))
            {
                personajeEncontrado = elemento as JObject;
                break;
            }
        }

        if (personajeEncontrado == null)
        {
            MostrarError(
                "No se ha encontrado una coincidencia exacta para: " +
                nombreBuscado
            );
            return;
        }

        rutaRetratoPendiente =
            personajeEncontrado["retrato"]?.ToString();

        Debug.Log(
            "[Anuario] Retrato encontrado en búsqueda: " +
            rutaRetratoPendiente
        );

        string id = personajeEncontrado["id"]?.ToString();

        if (string.IsNullOrWhiteSpace(id))
        {
            MostrarError(
                "La búsqueda no ha devuelto el ID del personaje."
            );
            return;
        }

        if (textoInteraccion != null)
            textoInteraccion.text = "Cargando ficha...";

        Debug.Log("[Anuario] ID encontrado: " + id);

        StartCoroutine(
            api.ObtenerPersonaje(
                id,
                MostrarPersonaje,
                MostrarError
            )
        );
    }

    // =================================
    // MOSTRAR DATOS DEL PERSONAJE
    // =================================

    private void MostrarPersonaje(JObject datos)
    {
        if (datos == null)
        {
            MostrarError("La API no ha devuelto ningún personaje.");
            return;
        }

        if (textoNombre != null)
            textoNombre.text = LeerCampo(datos, "nombre");

        if (textoCasa != null)
            textoCasa.text = "Casa: " + LeerCampo(datos, "casa");

        if (textoRol != null)
            textoRol.text = "Rol: " + LeerCampo(datos, "rol");

        StringBuilder informacion = new StringBuilder();
        string biografia = ObtenerBiografia(datos);

        if (!string.IsNullOrWhiteSpace(biografia))
        {
            informacion.AppendLine(biografia.Trim());
            informacion.AppendLine();
        }

        AgregarCampo(informacion, "Año de nacimiento", datos["anioNacimiento"]);
        AgregarCampo(informacion, "Fecha de nacimiento", datos["fechaNacimiento"]);
        AgregarCampo(informacion, "Lugar de nacimiento", datos["lugarNacimiento"]);
        AgregarCampo(informacion, "País de nacimiento", datos["paisNacimiento"]);
        AgregarCampo(informacion, "Especie", datos["especie"]);
        AgregarCampo(informacion, "Género", datos["genero"]);
        AgregarCampo(informacion, "Linaje", datos["linaje"]);
        AgregarCampo(informacion, "Patronus", datos["patronus"]);
        AgregarCampo(informacion, "Animago", datos["animago"]);
        AgregarCampo(informacion, "Varita", datos["varita"]);

        string alias = ObtenerLista(datos["alias"]);

        // Mostrar únicamente el primer alias.
        int indiceComa = alias.IndexOf(',');
        if (indiceComa >= 0)
            alias = alias.Substring(0, indiceComa).Trim();

        if (!string.IsNullOrWhiteSpace(alias))
            AgregarTexto(informacion, "Alias", alias);

        if (textoDescripcion != null)
        {
            textoDescripcion.text = informacion.Length > 0
                ? informacion.ToString().Trim()
                : "No hay biografía ni información adicional registrada.";
        }

        string rutaImagen = datos["medios"]?["retrato"]?.ToString();

        if (string.IsNullOrWhiteSpace(rutaImagen))
            rutaImagen = datos["retrato"]?.ToString();

        if (string.IsNullOrWhiteSpace(rutaImagen))
            rutaImagen = rutaRetratoPendiente;

        Debug.Log("[Anuario] Ruta final del retrato: " + rutaImagen);

        if (!string.IsNullOrWhiteSpace(rutaImagen))
        {
            if (textoInteraccion != null)
                textoInteraccion.text = "Cargando retrato...";

            StartCoroutine(
                api.ObtenerImagen(
                    rutaImagen,
                    MostrarImagen,
                    ErrorImagen
                )
            );
        }
        else
        {
            Debug.LogWarning("[Anuario] Este personaje no tiene retrato.");

            if (imagenPersonaje != null)
                imagenPersonaje.gameObject.SetActive(false);

            AbrirFicha();
        }
    }

    private string ObtenerBiografia(JObject datos)
    {
        JToken biografia = datos["editorial"]?["biografia"];

        if (biografia == null || biografia.Type == JTokenType.Null)
            biografia = datos["biografia"] ?? datos["descripcion"];

        if (biografia == null || biografia.Type == JTokenType.Null)
            return string.Empty;

        if (biografia.Type == JTokenType.Array)
            return ObtenerLista(biografia);

        if (biografia.Type == JTokenType.String)
            return biografia.ToString().Trim();

        return string.Empty;
    }

    private string ObtenerLista(JToken token)
    {
        if (!(token is JArray elementos) || elementos.Count == 0)
            return string.Empty;

        List<string> valores = new List<string>();

        foreach (JToken elemento in elementos)
        {
            if (elemento != null &&
                elemento.Type != JTokenType.Null &&
                !string.IsNullOrWhiteSpace(elemento.ToString()))
            {
                valores.Add(elemento.ToString().Trim());
            }
        }

        return string.Join(", ", valores);
    }

    private void AgregarCampo(
        StringBuilder destino,
        string etiqueta,
        JToken valor)
    {
        if (valor == null || valor.Type == JTokenType.Null)
            return;

        string texto;

        if (valor.Type == JTokenType.Array)
            texto = ObtenerLista(valor);
        else if (valor.Type == JTokenType.Object)
            texto = valor.ToString(Newtonsoft.Json.Formatting.None);
        else
            texto = valor.ToString().Trim();

        if (!string.IsNullOrWhiteSpace(texto))
            AgregarTexto(destino, etiqueta, texto);
    }

    private void AgregarTexto(
        StringBuilder destino,
        string etiqueta,
        string valor)
    {
        if (destino.Length > 0 && destino[destino.Length - 1] != '\n')
            destino.AppendLine();

        destino.Append(etiqueta);
        destino.Append(": ");
        destino.AppendLine(valor);
    }

    private string LeerCampo(JObject datos, string nombre)
    {
        JToken valor = datos[nombre];

        if (valor != null &&
            valor.Type != JTokenType.Null &&
            !string.IsNullOrWhiteSpace(valor.ToString()))
        {
            return valor.ToString();
        }

        return "Información no disponible";
    }

    // =================================
    // FILTRO SEPIA
    // =================================

    private void AplicarFiltroSepia(Texture2D textura)
    {
        Color[] pixeles = textura.GetPixels();

        for (int i = 0; i < pixeles.Length; i++)
        {
            Color original = pixeles[i];

            float gris =
                original.r * 0.299f +
                original.g * 0.587f +
                original.b * 0.114f;

            Color sepia = new Color(
                gris * 1.12f,
                gris * 1.04f,
                gris * 0.86f,
                original.a
            );

            Color resultado = Color.Lerp(
                original,
                sepia,
                intensidadSepia
            );

            resultado.r = Mathf.Lerp(
                resultado.r, 0.88f, 0.12f
            );

            resultado.g = Mathf.Lerp(
                resultado.g, 0.78f, 0.12f
            );

            resultado.b = Mathf.Lerp(
                resultado.b, 0.61f, 0.12f
            );

            resultado.a = original.a;

            pixeles[i] = resultado;
        }

        textura.SetPixels(pixeles);
        textura.Apply();
    }

    // =================================
    // CARGAR Y MOSTRAR IMAGEN
    // =================================

    private void MostrarImagen(Texture2D textura)
    {
        if (textura == null)
        {
            ErrorImagen(
                "La imagen recibida está vacía."
            );
            return;
        }

        Debug.Log(
            "[Anuario] Imagen recibida correctamente: " +
            textura.width + "x" + textura.height
        );

        if (spriteActual != null)
            Destroy(spriteActual);

        if (texturaActual != null &&
            texturaActual != textura)
        {
            Destroy(texturaActual);
        }

        texturaActual = textura;

        spriteActual = Sprite.Create(
            textura,
            new Rect(
                0,
                0,
                textura.width,
                textura.height
            ),
            new Vector2(0.5f, 0.5f)
        );

        imagenPersonaje.sprite = spriteActual;
        imagenPersonaje.preserveAspect = true;
        imagenPersonaje.gameObject.SetActive(true);

        try
        {
            AplicarFiltroSepia(textura);

            Debug.Log(
                "[Anuario] Filtro sepia aplicado."
            );
        }
        catch (System.Exception excepcion)
        {
            Debug.LogError(
                "[Anuario] No se pudo aplicar el filtro: " +
                excepcion.Message
            );
        }

        AbrirFicha();
    }

    private void ErrorImagen(string mensaje)
    {
        Debug.LogError(
            "[Anuario] Error al cargar el retrato: " + mensaje
        );

        if (imagenPersonaje != null)
            imagenPersonaje.gameObject.SetActive(false);

        AbrirFicha();
    }

    private void MostrarError(string mensaje)
    {
        consultandoAPI = false;

        if (textoInteraccion != null)
        {
            textoInteraccion.text = mensaje;

            if (indicadorInteraccion != null)
                indicadorInteraccion.SetActive(true);

            if (teclaE != null)
                teclaE.SetActive(false);
        }

        Debug.LogError(
            "[Anuario Unity] " + mensaje
        );
    }

    // =================================
    // ABRIR Y CERRAR FICHA
    // =================================

    private void AbrirFicha()
    {
        consultandoAPI = false;

        if (mirilla != null)
            mirilla.SetActive(false);

        if (panelFicha != null)
            panelFicha.SetActive(true);

        fichaAbierta = true;

        if (gestorIndicador != null)
            gestorIndicador.Ocultar("CUADRO");

        if (movimientoJugador != null)
            movimientoJugador.enabled = false;

        Cursor.lockState = CursorLockMode.None;
        Cursor.visible = true;
    }

    public void CerrarFicha()
    {
        if (!fichaAbierta)
            return;

        if (panelFicha != null)
            panelFicha.SetActive(false);

        fichaAbierta = false;

        if (mirilla != null)
            mirilla.SetActive(true);

        if (movimientoJugador != null)
            movimientoJugador.enabled = true;

        Cursor.lockState = CursorLockMode.Locked;
        Cursor.visible = false;

        if (cuadroActual != null)
        {
            cuadroActual.QuitarResaltado();
            cuadroActual = null;
        }

        DetectarCuadro();
    }

    // =================================
    // DESACTIVACION
    // =================================

    private void OnDisable()
    {
        // Evitar que el HUD se quede oculto
        // si se desactiva este componente.
        if (hudHechizos != null)
            hudHechizos.EstablecerMirandoCuadro(false);

        if (cuadroActual != null)
            cuadroActual.QuitarResaltado();

        if (gestorIndicador != null)
            gestorIndicador.Ocultar("CUADRO");

        if (fichaAbierta)
        {
            fichaAbierta = false;

            if (mirilla != null)
                mirilla.SetActive(true);

            if (movimientoJugador != null)
                movimientoJugador.enabled = true;

            Cursor.lockState = CursorLockMode.Locked;
            Cursor.visible = false;
        }
    }

    private void OnDestroy()
    {
        if (spriteActual != null)
            Destroy(spriteActual);

        if (texturaActual != null)
            Destroy(texturaActual);
    }
}
