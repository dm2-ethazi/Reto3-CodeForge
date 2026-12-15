using System.Collections;
using TMPro;
using UnityEngine;

public class MensajeRecuperacion : MonoBehaviour
{
    public static MensajeRecuperacion Instance;

    [SerializeField] private TMP_Text textoMensaje;
    [SerializeField] private float duracion = 3f;

    private Coroutine corrutinaMensaje;

    private void Awake()
    {
        Instance = this;

        if (textoMensaje != null)
            textoMensaje.gameObject.SetActive(false);
    }

    public void MostrarMensaje(string mensaje)
    {
        if (textoMensaje == null)
            return;

        if (corrutinaMensaje != null)
            StopCoroutine(corrutinaMensaje);

        textoMensaje.text = mensaje;
        corrutinaMensaje = StartCoroutine(
            MostrarTemporalmente()
        );
    }

    private IEnumerator MostrarTemporalmente()
    {
        textoMensaje.gameObject.SetActive(true);

        yield return new WaitForSeconds(duracion);

        textoMensaje.gameObject.SetActive(false);
        corrutinaMensaje = null;
    }
}
