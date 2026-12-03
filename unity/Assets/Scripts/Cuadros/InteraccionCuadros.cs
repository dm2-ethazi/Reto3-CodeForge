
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

    [Header("Texto de interaccion")]
    public TMP_Text textoInteraccion;

    [Header("Panel de informacion")]
    public GameObject panelFicha;
    public TMP_Text textoNombre;
    public TMP_Text textoCasa;
    public TMP_Text textoRol;
    public TMP_Text textoDescripcion;
    public Image imagenPersonaje;

    [Header("Configuracion")]
    public float distanciaInteraccion = 3f;

    private CuadroInteractuable cuadroActual;
    private bool fichaAbierta;
    private bool consultandoAPI;

    private void Start()
    {
        if (textoInteraccion != null)
            textoInteraccion.gameObject.SetActive(false);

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

        // Obtener todos los objetos que alcanza el rayo.
        RaycastHit[] impactos = Physics.RaycastAll(
            rayo,
            distanciaInteraccion
        );

        // Ordenar los impactos por distancia.
        System.Array.Sort(
            impactos,
            (a, b) => a.distance.CompareTo(b.distance)
        );

        foreach (RaycastHit impacto in impactos)
        {
            // Ignorar los colliders del propio jugador.
            if (movimientoJugador != null &&
                (impacto.collider.transform == movimientoJugador.transform ||
                impacto.collider.transform.IsChildOf(
                    movimientoJugador.transform)))
            {
                continue;
            }

            Debug.Log("RAYCAST: " + impacto.collider.name);

            CuadroInteractuable cuadro =
                impacto.collider.GetComponentInParent<CuadroInteractuable>();

            if (cuadro != null)
            {
                Debug.Log("CUADRO DETECTADO: " + cuadro.name);

                CambiarCuadroActual(cuadro);
                return;
            }

            Debug.Log("Objeto detectado sin CuadroInteractuable");

            // No atravesar paredes u otros objetos.
            CambiarCuadroActual(null);
            return;
        }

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

        if (cuadroActual != null)
        {
            cuadroActual.Resaltar();

            textoInteraccion.text =
                "Pulsa E para interactuar";

            textoInteraccion.gameObject.SetActive(true);
        }
        else
        {
            textoInteraccion.gameObject.SetActive(false);
        }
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

    private void Interactuar()
    {
        if (cuadroActual == null)
            return;

        if (cuadroActual.estaRobado)
        {
            textoInteraccion.text =
                "Este cuadro ha sido robado";

            return;
        }

        if (api == null)
        {
            MostrarError("No se ha asignado ApiAnuario.");
            return;
        }

        consultandoAPI = true;

        textoInteraccion.text = "Consultando anuario...";

        StartCoroutine(
            api.ObtenerPersonaje(
                cuadroActual.personajeId,
                MostrarPersonaje,
                MostrarError
            )
        );
    }

    private void MostrarPersonaje(JObject datos)
    {
        consultandoAPI = false;

        if (datos == null)
        {
            MostrarError("La API no ha devuelto ningún personaje.");
            return;
        }

        // Los nombres exactos de las propiedades se ajustarán
        // al JSON real de vuestro backend.
        textoNombre.text = LeerCampo(
            datos, "nombre", "name"
        );

        textoCasa.text = LeerCampo(
            datos, "casa", "house"
        );

        textoRol.text = LeerCampo(
            datos, "rol", "role"
        );

        textoDescripcion.text = LeerCampo(
            datos, "descripcion", "description"
        );

        // Ocultar imagen si todavía no tenemos una URL compatible.
        if (imagenPersonaje != null)
            imagenPersonaje.gameObject.SetActive(false);

        AbrirFicha();
    }

    private string LeerCampo(
        JObject datos,
        params string[] nombres)
    {
        foreach (string nombre in nombres)
        {
            JToken valor = datos[nombre];

            if (valor != null &&
                valor.Type != JTokenType.Null)
            {
                return valor.ToString();
            }
        }

        return "Información no disponible";
    }

    private void MostrarError(string mensaje)
    {
        consultandoAPI = false;

        if (textoInteraccion != null)
        {
            textoInteraccion.text = mensaje;
            textoInteraccion.gameObject.SetActive(true);
        }

        Debug.LogError("[Anuario Unity] " + mensaje);
    }

    private void AbrirFicha()
    {
        panelFicha.SetActive(true);

        fichaAbierta = true;

        textoInteraccion.gameObject.SetActive(false);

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
}
