using UnityEngine;
using UnityEngine.InputSystem;

public class HechizoRevelio : MonoBehaviour
{
    [Header("Configuracion de Revelio")]
    [SerializeField] private float distanciaDeteccion = 15f;
    [SerializeField] private float duracionAura = 3f;
    [SerializeField] private float cooldown = 5f;

    private float siguienteUso;

    private void Update()
    {
        if (Keyboard.current != null &&
            Keyboard.current.rKey.wasPressedThisFrame)
        {
            LanzarRevelio();
        }
    }

    private void LanzarRevelio()
    {
        // Comprobar si Revelio está en cooldown.
        if (Time.time < siguienteUso)
        {
            float restante = siguienteUso - Time.time;
            Debug.Log("Revelio disponible en " +
                      restante.ToString("F1") + " segundos.");
            return;
        }

        // Iniciar cooldown.
        siguienteUso = Time.time + cooldown;

        PinturaRobada[] pinturas =
            FindObjectsByType<PinturaRobada>(
                FindObjectsSortMode.None
            );

        int pinturasDetectadas = 0;

        foreach (PinturaRobada pintura in pinturas)
        {
            float distancia = Vector3.Distance(
                transform.position,
                pintura.transform.position
            );

            if (distancia <= distanciaDeteccion)
            {
                pintura.Revelar(duracionAura);
                pinturasDetectadas++;
            }
        }

        Debug.Log("Revelio: " + pinturasDetectadas +
                  " pinturas detectadas.");
    }
}
