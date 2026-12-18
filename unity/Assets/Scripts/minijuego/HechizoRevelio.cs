using UnityEngine;
using UnityEngine.InputSystem;

public class HechizoRevelio : MonoBehaviour
{
    [Header("Configuracion de Revelio")]
    [SerializeField] private float distanciaDeteccion = 300f;
    [SerializeField] private float duracionAura = 3f;
    [SerializeField] private float cooldown = 5f;

    [Header("Sonido")]
    [SerializeField] private AudioSource audioSource;
    [SerializeField] private AudioClip sonidoRevelio;

    [Header("Efecto de la varita")]
    [SerializeField] private EfectoVarita efectoVarita;

    [Header("Onda expansiva de Revelio")]
    [SerializeField] private OndaRevelio ondaRevelio;

    private float siguienteUso;

    public float TiempoRestanteCooldown =>
    Mathf.Max(0f, siguienteUso - Time.time);

    private void Update()
    {
        if (MenuJuego.Pausado) return;
        if (Keyboard.current != null &&
            Keyboard.current.rKey.wasPressedThisFrame)
        {
            LanzarRevelio();
        }
    }

    // =================================
    // LANZAR REVELIO
    // =================================

    private void LanzarRevelio()
    {
        // Bloquear Revelio mientras Lumos esté activo.
        if (efectoVarita != null && efectoVarita.LumosActivo)
            return;

        // Comprobar cooldown.
        if (Time.time < siguienteUso)
        {
            Debug.Log("Revelio todavía está en cooldown.");
            return;
        }

        // Buscar pinturas robadas.
        PinturaRobada[] pinturas =
            FindObjectsByType<PinturaRobada>(
                FindObjectsSortMode.None
            );

        int detectadas = 0;

        foreach (PinturaRobada pintura in pinturas)
        {
            if (pintura == null)
                continue;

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

        // Revelio siempre se ejecuta, haya pinturas o no.
        siguienteUso = Time.time + cooldown;

        // Reproducir sonido.
        if (audioSource != null && sonidoRevelio != null)
            audioSource.PlayOneShot(sonidoRevelio);

        // Activar efecto azul de la varita.
        if (efectoVarita != null)
            efectoVarita.LanzarRevelio();

        // Activar onda expansiva.
        if (ondaRevelio != null)
            ondaRevelio.LanzarOnda();
        else
            Debug.LogWarning(
                "No has asignado OndaRevelio en el Inspector."
            );

        Debug.Log(
            "Revelio lanzado. Pinturas detectadas: " + detectadas
        );
    }
}
