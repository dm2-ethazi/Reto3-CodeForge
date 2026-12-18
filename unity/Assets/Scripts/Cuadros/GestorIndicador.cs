using UnityEngine;
using TMPro;

public class GestorIndicador : MonoBehaviour
{
    [SerializeField] private GameObject indicador;
    [SerializeField] private GameObject teclaE;
    [SerializeField] private TMP_Text texto;

    private string tipoActual = "";

    public void MostrarNPC()
    {
        Mostrar("Hablar", "NPC");
    }

    public void MostrarCuadro()
    {
        Mostrar("Examinar retrato", "CUADRO");
    }

    private void Mostrar(string mensaje, string tipo)
    {
        tipoActual = tipo;

        if (texto != null)
            texto.text = mensaje;

        if (indicador != null)
            indicador.SetActive(true);

        if (teclaE != null)
            teclaE.SetActive(true);
    }

    public void Ocultar(string tipo)
    {
        // Solo permite ocultar el indicador
        // si pertenece al sistema que lo solicita.
        if (tipoActual != tipo)
            return;

        tipoActual = "";

        if (indicador != null)
            indicador.SetActive(false);

        if (teclaE != null)
            teclaE.SetActive(false);
    }

    public void OcultarTodo()
    {
        tipoActual = "";

        if (indicador != null)
            indicador.SetActive(false);

        if (teclaE != null)
            teclaE.SetActive(false);
    }
}
