using System.Collections;
using TMPro;
using UnityEngine;
using UnityEngine.InputSystem;

public class InteraccionNPCs : MonoBehaviour
{
    [Header("Deteccion")]
    [SerializeField] private Camera camaraJugador;
    [SerializeField] private float distanciaInteraccion = 4f;

    [Header("Interfaz")]
    [SerializeField] private GameObject indicadorInteraccion;
    [SerializeField] private GameObject teclaE;
    [SerializeField] private TMP_Text textoInteraccion;

    [Header("Panel de dialogo")]
    [SerializeField] private GameObject panelDialogo;
    [SerializeField] private TMP_Text textoNombreNPC;
    [SerializeField] private TMP_Text textoDialogo;
    [SerializeField] private TMP_Text textoContinuar;

    [Header("Dialogo")]
    [SerializeField] private float velocidadLetras = 0.03f;

    private NPCInteractuable npcActual;
    private PlayerMovement movimientoJugador;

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
        if (dialogoAbierto)
        {
            if (Keyboard.current != null &&
                Keyboard.current.nKey.wasPressedThisFrame)
            {
                SiguienteDialogo();
            }

            return;
        }

        // La deteccion se realiza en LateUpdate.
        // Aqui solamente comprobamos si se ha pulsado E.
        if (npcActual != null &&
            Keyboard.current != null &&
            Keyboard.current.eKey.wasPressedThisFrame)
        {
            AbrirDialogo();
        }
    }

    // DETECCION DE NPC

    private void LateUpdate()
    {
        if (!dialogoAbierto)
            DetectarNPC();
    }

    
private void DetectarNPC()
{
    npcActual = null;

    if (camaraJugador == null)
        return;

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
            return;
    }

    if (npcActual != null)
    {
        if (textoInteraccion != null)
            textoInteraccion.text = "Hablar";

        if (indicadorInteraccion != null)
            indicadorInteraccion.SetActive(true);

        if (teclaE != null)
            teclaE.SetActive(true);
    }
}


    // ABRIR DIALOGO

    private void AbrirDialogo()
    {
        if (npcActual == null ||
            npcActual.dialogos == null ||
            npcActual.dialogos.Length == 0)
        {
            return;
        }

        dialogoAbierto = true;
        indiceDialogo = 0;

        if (indicadorInteraccion != null)
            indicadorInteraccion.SetActive(false);

        if (teclaE != null)
            teclaE.SetActive(false);

        panelDialogo.SetActive(true);

        // Siempre visible durante la escritura.
        textoContinuar.text = "N - Continuar";

        if (movimientoJugador != null)
            movimientoJugador.enabled = false;

        Cursor.lockState = CursorLockMode.Locked;
        Cursor.visible = false;

        textoNombreNPC.text = npcActual.nombreNPC;

        MostrarDialogo();
    }

    // MOSTRAR DIALOGO

    private void MostrarDialogo()
    {
        if (corrutinaTexto != null)
            StopCoroutine(corrutinaTexto);

        corrutinaTexto = StartCoroutine(
            EscribirTexto(npcActual.dialogos[indiceDialogo])
        );
    }

    private IEnumerator EscribirTexto(string frase)
    {
        escribiendo = true;
        textoDialogo.text = "";

        foreach (char letra in frase)
        {
            textoDialogo.text += letra;

            yield return new WaitForSeconds(velocidadLetras);
        }

        escribiendo = false;
    }

    // SIGUIENTE FRASE

    private void SiguienteDialogo()
    {
        if (escribiendo)
        {
            if (corrutinaTexto != null)
                StopCoroutine(corrutinaTexto);

            textoDialogo.text =
                npcActual.dialogos[indiceDialogo];

            escribiendo = false;

            return;
        }

        indiceDialogo++;

        if (indiceDialogo >= npcActual.dialogos.Length)
        {
            CerrarDialogo();
            return;
        }

        MostrarDialogo();
    }

    // CERRAR DIALOGO

    private void CerrarDialogo()
    {
        if (corrutinaTexto != null)
            StopCoroutine(corrutinaTexto);

        dialogoAbierto = false;

        panelDialogo.SetActive(false);

        if (movimientoJugador != null)
            movimientoJugador.enabled = true;

        Cursor.lockState = CursorLockMode.Locked;
        Cursor.visible = false;

        npcActual = null;

        if (indicadorInteraccion != null)
            indicadorInteraccion.SetActive(false);

        if (teclaE != null)
            teclaE.SetActive(false);
    }
}
