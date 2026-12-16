using System.Collections;
using TMPro;
using UnityEngine;
using UnityEngine.InputSystem;

public class InteraccionNPCs : MonoBehaviour
{
    [Header("Deteccion")]
    [SerializeField] private Camera camaraJugador;
    [SerializeField] private float distanciaInteraccion = 4f;

    [Header("Gestor del indicador")]
    [SerializeField] private GestorIndicador gestorIndicador;

    [Header("HUD de hechizos")]
    [SerializeField] private HUDHechizos hudHechizos;

    [Header("Panel de dialogo")]
    [SerializeField] private GameObject panelDialogo;
    [SerializeField] private TMP_Text textoNombreNPC;
    [SerializeField] private TMP_Text textoDialogo;
    [SerializeField] private TMP_Text textoContinuar;

    [Header("Dialogo")]
    [SerializeField] private float velocidadLetras = 0.03f;

    private NPCInteractuable npcActual;
    private PlayerMovement movimientoJugador;

    private string[] dialogosActuales;

    private int indiceDialogo;
    private bool dialogoAbierto;
    private bool escribiendo;

    private Coroutine corrutinaTexto;

    private void Start()
    {
        movimientoJugador = GetComponent<PlayerMovement>();

        if (panelDialogo != null)
            panelDialogo.SetActive(false);
    }

    private void Update()
    {
        if (MenuJuego.Pausado) return;
        if (dialogoAbierto)
        {
            if (Keyboard.current != null &&
                Keyboard.current.nKey.wasPressedThisFrame)
            {
                SiguienteDialogo();
            }

            return;
        }

        if (npcActual != null &&
            Keyboard.current != null &&
            Keyboard.current.eKey.wasPressedThisFrame)
        {
            AbrirDialogo();
        }
    }

    // =================================
    // DETECCION DE NPC
    // =================================

    private void LateUpdate()
    {
        if (!dialogoAbierto)
            DetectarNPC();
    }

    private void DetectarNPC()
    {
        npcActual = null;

        if (camaraJugador == null)
        {
            gestorIndicador?.Ocultar("NPC");
            return;
        }

        Ray rayo = camaraJugador.ViewportPointToRay(
            new Vector3(0.5f, 0.5f, 0f)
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

            NPCInteractuable npc =
                impacto.collider.GetComponentInParent<NPCInteractuable>();

            if (npc != null)
            {
                npcActual = npc;
                break;
            }

            CuadroInteractuable cuadro =
                impacto.collider.GetComponentInParent<CuadroInteractuable>();

            if (cuadro != null)
            {
                gestorIndicador?.Ocultar("NPC");
                return;
            }
        }

        if (npcActual != null)
        {
            gestorIndicador?.MostrarNPC();
        }
        else
        {
            gestorIndicador?.Ocultar("NPC");
        }
    }

    // =================================
    // ABRIR DIALOGO
    // =================================

    private void AbrirDialogo()
    {
        if (npcActual == null)
            return;

        dialogosActuales = npcActual.ObtenerDialogos();

        if (dialogosActuales == null ||
            dialogosActuales.Length == 0)
        {
            Debug.LogWarning(
                "El NPC " + npcActual.nombreNPC +
                " no tiene diálogos configurados."
            );

            return;
        }

        dialogoAbierto = true;
        indiceDialogo = 0;

        if (hudHechizos != null)
            hudHechizos.EstablecerDialogoAbierto(true);

        gestorIndicador?.Ocultar("NPC");

        if (panelDialogo != null)
            panelDialogo.SetActive(true);

        if (textoContinuar != null)
            textoContinuar.text = "N - Continuar";

        if (movimientoJugador != null)
            movimientoJugador.enabled = false;

        Cursor.lockState = CursorLockMode.Locked;
        Cursor.visible = false;

        if (textoNombreNPC != null)
            textoNombreNPC.text = npcActual.nombreNPC;

        MostrarDialogo();
    }

    // =================================
    // MOSTRAR DIALOGO
    // =================================

    private void MostrarDialogo()
    {
        if (corrutinaTexto != null)
            StopCoroutine(corrutinaTexto);

        corrutinaTexto = StartCoroutine(
            EscribirTexto(dialogosActuales[indiceDialogo])
        );
    }

    private IEnumerator EscribirTexto(string frase)
    {
        escribiendo = true;

        if (textoDialogo != null)
            textoDialogo.text = "";

        foreach (char letra in frase)
        {
            if (textoDialogo != null)
                textoDialogo.text += letra;

            yield return new WaitForSeconds(velocidadLetras);
        }

        escribiendo = false;
        corrutinaTexto = null;
    }

    // =================================
    // SIGUIENTE FRASE
    // =================================

    private void SiguienteDialogo()
    {
        if (npcActual == null ||
            dialogosActuales == null)
            return;

        if (escribiendo)
        {
            if (corrutinaTexto != null)
                StopCoroutine(corrutinaTexto);

            if (textoDialogo != null)
                textoDialogo.text =
                    dialogosActuales[indiceDialogo];

            escribiendo = false;
            corrutinaTexto = null;

            return;
        }

        indiceDialogo++;

        if (indiceDialogo >= dialogosActuales.Length)
        {
            CerrarDialogo();
            return;
        }

        MostrarDialogo();
    }

    // =================================
    // CERRAR DIALOGO
    // =================================

    private void CerrarDialogo()
    {
        if (corrutinaTexto != null)
            StopCoroutine(corrutinaTexto);

        corrutinaTexto = null;
        escribiendo = false;
        dialogoAbierto = false;

        if (hudHechizos != null)
            hudHechizos.EstablecerDialogoAbierto(false);

        dialogosActuales = null;

        if (panelDialogo != null)
            panelDialogo.SetActive(false);

        if (movimientoJugador != null)
            movimientoJugador.enabled = true;

        Cursor.lockState = CursorLockMode.Locked;
        Cursor.visible = false;

        npcActual = null;

        gestorIndicador?.Ocultar("NPC");
    }

    private void OnDisable()
    {
        if (hudHechizos != null)
            hudHechizos.EstablecerDialogoAbierto(false);
    }
}
