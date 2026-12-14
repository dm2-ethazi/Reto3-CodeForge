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
    // Si está en cooldown, no hacer absolutamente nada.
    if (Time.time < siguienteUso)
    {
        Debug.Log("Revelio todavía está en cooldown.");
        return;
    }

    // Buscar pinturas.
    PinturaRobada[] pinturas =
        FindObjectsByType<PinturaRobada>(
            FindObjectsSortMode.None
        );

    int detectadas = 0;

    foreach (PinturaRobada pintura in pinturas)
    {
        float distancia = Vector3.Distance(
            transform.position,
            pintura.transform.position
        );

        if (distancia <= distanciaDeteccion)
        {
            pintura.Revelar(duracionAura);
            detectadas++;
        }
    }

    // Iniciar cooldown después de lanzar el hechizo.
    siguienteUso = Time.time + cooldown;

    Debug.Log("Revelio: " + detectadas +
              " pinturas detectadas.");
}

}
