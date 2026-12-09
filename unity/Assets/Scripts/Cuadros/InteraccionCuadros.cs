using System.Collections;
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

    // Ruta de la fotografia obtenida durante la busqueda.
    private string rutaRetratoPendiente;

    private void Start()
    {
        MostrarIndicador(false);

        if (panelFicha != null)
            panelFicha.SetActive(false);

        Cursor.lockState = CursorLockMode.Locked;
        Cursor.visible = false;
    }

    private void Update()
    {
        if (fichaAbierta || consultandoAPI)
            return;

        DetectarCuadro();
        ComprobarTeclaInteraccion();
    }

    // DETECCION DE CUADROS

    private void DetectarCuadro()
    {
        if (camaraJugador == null)
            return;

        Ray rayo = new Ray(
            camaraJugador.transform.position,
            camaraJugador.transform.forward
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
            if (movimientoJugador != null &&
                (impacto.collider.transform == movimientoJugador.transform ||
                 impacto.collider.transform.IsChildOf(
                     movimientoJugador.transform)))
            {
                continue;
            }

            CuadroInteractuable cuadro =
                impacto.collider.GetComponentInParent<CuadroInteractuable>();

            if (cuadro != null)
            {
                CambiarCuadroActual(cuadro);
                return;
            }

            CambiarCuadroActual(null);
            return;
        }

        CambiarCuadroActual(null);
    }

    private void CambiarCuadroActual(CuadroInteractuable nuevoCuadro)
    {
        if (cuadroActual == nuevoCuadro)
            return;

        if (cuadroActual != null)
            cuadroActual.QuitarResaltado();

        cuadroActual = nuevoCuadro;

        if (cuadroActual != null)
        {
            cuadroActual.Resaltar();

            textoInteraccion.text = "Examinar retrato";

            MostrarIndicador(true);
            MostrarTecla(true);
        }
        else
        {
            MostrarIndicador(false);
        }
    }

    private void MostrarIndicador(bool mostrar)
    {
        if (indicadorInteraccion != null)
        {
            indicadorInteraccion.SetActive(mostrar);
        }
        else if (textoInteraccion != null)
        {
            textoInteraccion.gameObject.SetActive(mostrar);
        }
    }

    private void MostrarTecla(bool mostrar)
    {
        if (teclaE != null)
            teclaE.SetActive(mostrar);
    }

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

    // INTERACCION

    private void Interactuar()
    {
        if (cuadroActual == null)
            return;

        if (cuadroActual.estaRobado)
        {
            textoInteraccion.text = "Este cuadro ha sido robado";
            MostrarTecla(false);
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
            MostrarError("El cuadro no tiene un nombre de personaje.");
            return;
        }

        consultandoAPI = true;
        rutaRetratoPendiente = null;

        MostrarTecla(false);
        MostrarIndicador(true);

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

    // RESULTADOS DE BUSQUEDA

    private void ResultadosBusqueda(JObject respuesta)
    {
        if (respuesta == null)
        {
            MostrarError("La búsqueda no ha devuelto resultados.");
            return;
        }

        JArray elementos = respuesta["elementos"] as JArray;

        if (elementos == null || elementos.Count == 0)
        {
            MostrarError("No se ha encontrado el personaje.");
            return;
        }

        if (cuadroActual == null)
        {
            MostrarError("No se ha podido identificar el cuadro.");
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

        // Guardamos la ruta del retrato antes de consultar el detalle.
        rutaRetratoPendiente =
            personajeEncontrado["retrato"]?.ToString();

        Debug.Log(
            "[Anuario] Retrato encontrado en búsqueda: " +
            rutaRetratoPendiente
        );

        string id = personajeEncontrado["id"]?.ToString();

        if (string.IsNullOrWhiteSpace(id))
        {
            MostrarError("La búsqueda no ha devuelto el ID del personaje.");
            return;
        }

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

    // MOSTRAR DATOS DEL PERSONAJE

    private void MostrarPersonaje(JObject datos)
    {
        if (datos == null)
        {
            MostrarError("La API no ha devuelto ningún personaje.");
            return;
        }

        textoNombre.text = LeerCampo(datos, "nombre");

        textoCasa.text =
            "Casa: " + LeerCampo(datos, "casa");

        textoRol.text =
            "Rol: " + LeerCampo(datos, "rol");

        string descripcion = LeerCampo(datos, "descripcion");

        if (descripcion == "Información no disponible")
        {
            JToken biografiaToken = datos["editorial"]?["biografia"];

            if (biografiaToken != null &&
                biografiaToken.Type == JTokenType.String)
            {
                descripcion = biografiaToken.ToString();
            }
            else if (biografiaToken is JArray biografiaArray &&
                     biografiaArray.Count > 0)
            {
                descripcion = string.Join(
                    "\n\n",
                    biografiaArray.ToObject<string[]>()
                );
            }
        }

        if (!string.IsNullOrWhiteSpace(descripcion) &&
            descripcion != "Información no disponible")
        {
            descripcion = descripcion.Replace(". ", "\n");
        }

        textoDescripcion.text = descripcion;

        // Primero intentamos obtener el retrato del detalle.
        string rutaImagen = datos["retrato"]?.ToString();

        // Si el detalle no lo contiene, usamos el de la búsqueda.
        if (string.IsNullOrWhiteSpace(rutaImagen))
        {
            rutaImagen = rutaRetratoPendiente;
        }

        Debug.Log("[Anuario] Ruta final del retrato: " + rutaImagen);

        if (!string.IsNullOrWhiteSpace(rutaImagen))
        {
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
            Debug.LogWarning(
                "[Anuario] Este personaje no tiene retrato."
            );

            imagenPersonaje.gameObject.SetActive(false);
            AbrirFicha();
        }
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

    // FILTRO SEPIA Y DESGASTE

    


private void AplicarFiltroSepia(Texture2D textura)
{
    int ancho = textura.width;
    int alto = textura.height;

    Color[] pixeles = textura.GetPixels();

    for (int i = 0; i < pixeles.Length; i++)
    {
        Color original = pixeles[i];

        // Convertir ligeramente a tonos antiguos.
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

        // Mezclar fotografía original y sepia.
        Color resultado = Color.Lerp(
            original,
            sepia,
            intensidadSepia
        );

        // Tono cálido de fotografía envejecida.
        resultado.r = Mathf.Lerp(resultado.r, 0.88f, 0.12f);
        resultado.g = Mathf.Lerp(resultado.g, 0.78f, 0.12f);
        resultado.b = Mathf.Lerp(resultado.b, 0.61f, 0.12f);

        // Mantener la transparencia original.
        resultado.a = original.a;

        pixeles[i] = resultado;
    }

    textura.SetPixels(pixeles);
    textura.Apply();
}



    // CARGAR Y MOSTRAR IMAGEN

    private void MostrarImagen(Texture2D textura)
    {
        if (textura == null)
        {
            ErrorImagen("La imagen recibida está vacía.");
            return;
        }

        Debug.Log(
            "[Anuario] Imagen recibida correctamente: " +
            textura.width + "x" + textura.height
        );

        if (spriteActual != null)
            Destroy(spriteActual);

        if (texturaActual != null && texturaActual != textura)
            Destroy(texturaActual);

        texturaActual = textura;

        // Asignamos primero la imagen original.
        spriteActual = Sprite.Create(
            textura,
            new Rect(0, 0, textura.width, textura.height),
            new Vector2(0.5f, 0.5f)
        );

        imagenPersonaje.sprite = spriteActual;
        imagenPersonaje.preserveAspect = true;
        imagenPersonaje.gameObject.SetActive(true);

        // Después aplicamos el filtro.
        try
        {
            AplicarFiltroSepia(textura);

            Debug.Log(
                "[Anuario] Filtro sepia y desgaste aplicados."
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
            MostrarIndicador(true);
            MostrarTecla(false);
        }

        Debug.LogError("[Anuario Unity] " + mensaje);
    }

    // ABRIR Y CERRAR FICHA

    private void AbrirFicha()
    {
        consultandoAPI = false;

        panelFicha.SetActive(true);
        fichaAbierta = true;

        MostrarIndicador(false);
        MostrarTecla(false);

        if (cuadroActual != null)
            cuadroActual.QuitarResaltado();

        if (movimientoJugador != null)
            movimientoJugador.enabled = false;

        Cursor.lockState = CursorLockMode.None;
        Cursor.visible = true;
    }

    public void CerrarFicha()
    {
        if (!fichaAbierta)
            return;

        panelFicha.SetActive(false);
        fichaAbierta = false;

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

    private void OnDisable()
    {
        if (cuadroActual != null)
            cuadroActual.QuitarResaltado();

        if (fichaAbierta)
        {
            fichaAbierta = false;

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
