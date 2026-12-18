using UnityEngine;

public class NPCInteractuable : MonoBehaviour
{
    [Header("Datos del NPC")]
    public string nombreNPC;

    [Header("Cuadro asociado")]
    public CuadroInteractuable cuadroAsociado;

    [Header("Dialogo si el cuadro esta robado")]
    [TextArea(2, 5)]
    public string[] dialogosCuadroRobado;

    [Header("Dialogo si el cuadro esta recuperado")]
    [TextArea(2, 5)]
    public string[] dialogosCuadroRecuperado;

    [Header("Dialogo por defecto (opcional)")]
    [TextArea(2, 5)]
    public string[] dialogos;

    public string[] ObtenerDialogos()
    {
        // Si no hay cuadro asociado, usar el diálogo por defecto.
        if (cuadroAsociado == null)
            return dialogos;

        // Seleccionar diálogo según el estado del cuadro.
        if (cuadroAsociado.estaRobado)
        {
            if (dialogosCuadroRobado != null &&
                dialogosCuadroRobado.Length > 0)
            {
                return dialogosCuadroRobado;
            }
        }
        else
        {
            if (dialogosCuadroRecuperado != null &&
                dialogosCuadroRecuperado.Length > 0)
            {
                return dialogosCuadroRecuperado;
            }
        }

        return dialogos;
    }
}
