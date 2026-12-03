using UnityEngine;
using UnityEngine.InputSystem;
using UnityEngine.UI;
using TMPro;

public class InteraccionCuadros : MonoBehaviour
{
    [Header("Referencias del jugador")]
    public Camera camaraJugador;
    public PlayerMovement movimientoJugador;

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
    private bool fichaAbierta = false;

    private void Start()
    {
        // Ocultar elementos al iniciar.
        if (textoInteraccion != null)
            textoInteraccion.gameObject.SetActive(false);

        if (panelFicha != null)
            panelFicha.SetActive(false);

        // Bloquear el cursor para jugar en primera persona.
        Cursor.lockState = CursorLockMode.Locked;
        Cursor.visible = false;
    }

    private void Update()
    {
        // No detectar cuadros mientras la ficha está abierta.
        if (fichaAbierta)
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

        if (Physics.Raycast(
            rayo,
            out RaycastHit impacto,
            distanciaInteraccion
        ))
        {
            CuadroInteractuable cuadro =
                impacto.collider.GetComponentInParent<CuadroInteractuable>();

            if (cuadro != null)
            {
                CambiarCuadroActual(cuadro);
                return;
            }
        }

        CambiarCuadroActual(null);
    }

    private void CambiarCuadroActual(CuadroInteractuable nuevoCuadro)
    {
        if (cuadroActual == nuevoCuadro)
            return;

        // Quitar iluminación del cuadro anterior.
        if (cuadroActual != null)
        {
            cuadroActual.QuitarResaltado();
        }

        cuadroActual = nuevoCuadro;

        if (cuadroActual != null)
        {
            cuadroActual.Resaltar();

            textoInteraccion.text = "Pulsa E para interactuar";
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

        // Comprobar si el cuadro está robado.
        if (cuadroActual.estaRobado)
        {
            textoInteraccion.text = "Este cuadro ha sido robado";
            return;
        }

        MostrarFicha();
    }

    private void MostrarFicha()
    {
        if (panelFicha == null)
            return;

        // Mostrar información.
        panelFicha.SetActive(true);

        textoNombre.text = cuadroActual.nombrePersonaje;
        textoCasa.text = cuadroActual.casa;
        textoRol.text = cuadroActual.rol;
        textoDescripcion.text = cuadroActual.descripcion;

        // Mostrar imagen si existe.
        if (imagenPersonaje != null)
        {
            imagenPersonaje.sprite = cuadroActual.imagenPersonaje;
            imagenPersonaje.gameObject.SetActive(
                cuadroActual.imagenPersonaje != null
            );
        }

        fichaAbierta = true;

        textoInteraccion.gameObject.SetActive(false);

        // Desactivar movimiento y control de cámara.
        if (movimientoJugador != null)
            movimientoJugador.enabled = false;

        // Desbloquear cursor.
        Cursor.lockState = CursorLockMode.None;
        Cursor.visible = true;
    }

    public void CerrarFicha()
    {
        if (!fichaAbierta)
            return;

        panelFicha.SetActive(false);
        fichaAbierta = false;

        // Recuperar movimiento.
        if (movimientoJugador != null)
            movimientoJugador.enabled = true;

        // Volver a bloquear cursor.
        Cursor.lockState = CursorLockMode.Locked;
        Cursor.visible = false;

        // Actualizar detección del cuadro.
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
