using UnityEngine;
using UnityEngine.InputSystem;

public class HechizoAccio : MonoBehaviour
{
    [Header("Deteccion de pergaminos")]
    [SerializeField] private Camera camaraJugador;
    [SerializeField] private float distanciaMaxima = 50f;

    [Header("Punto de absorcion")]
    [SerializeField] private Transform puntoAbsorcion;

    [Header("Atraccion Accio")]
    [SerializeField] private float velocidadAtraccion = 15f;

    [Header("Cooldown")]
    [SerializeField] private float cooldown = 3f;

    [Header("Sonido")]
    [SerializeField] private AudioSource audioSource;
    [SerializeField] private AudioClip sonidoAccio;

    [Header("Efecto de la varita")]
    [SerializeField] private EfectoVarita efectoVarita;

    private PinturaRobada pinturaMirada;
    private float siguienteUso;

    public float TiempoRestanteCooldown =>
    Mathf.Max(0f, siguienteUso - Time.time);

    private void Update()
    {
        if (MenuJuego.Pausado) return;
        // No detectar pergaminos mientras Lumos esté activo.
        if (efectoVarita != null && efectoVarita.LumosActivo)
        {
            QuitarAuraActual();
            return;
        }

        DetectarPintura();

        if (Keyboard.current != null &&
            Keyboard.current.fKey.wasPressedThisFrame)
        {
            LanzarAccio();
        }
    }

    // =================================
    // DETECCION DE PERGAMINOS
    // =================================

    private void DetectarPintura()
    {
        if (camaraJugador == null)
            return;

        PinturaRobada nuevaPintura = null;

        Ray rayo = new Ray(
            camaraJugador.transform.position,
            camaraJugador.transform.forward
        );

        RaycastHit[] impactos = Physics.RaycastAll(
            rayo,
            distanciaMaxima,
            Physics.DefaultRaycastLayers,
            QueryTriggerInteraction.Collide
        );

        System.Array.Sort(
            impactos,
            (a, b) => a.distance.CompareTo(b.distance)
        );

        foreach (RaycastHit impacto in impactos)
        {
            PinturaRobada pintura =
                impacto.collider.GetComponentInParent<PinturaRobada>();

            if (pintura == null)
                continue;

            if (pintura.EstaSiendoAtraida())
                continue;

            nuevaPintura = pintura;
            break;
        }

        if (pinturaMirada == nuevaPintura)
            return;

        if (pinturaMirada != null)
            pinturaMirada.MostrarAuraAccio(false);

        pinturaMirada = nuevaPintura;

        if (pinturaMirada != null)
            pinturaMirada.MostrarAuraAccio(true);
    }

    // =================================
    // LANZAR ACCIO
    // =================================

    private void LanzarAccio()
    {
        // Bloquear Accio mientras Lumos esté activo.
        if (efectoVarita != null && efectoVarita.LumosActivo)
            return;

        if (Time.time < siguienteUso)
        {
            Debug.Log("Accio todavía está en cooldown.");
            return;
        }

        if (pinturaMirada == null)
            return;

        if (puntoAbsorcion == null)
        {
            Debug.LogError(
                "No has asignado el PuntoAbsorcion en HechizoAccio."
            );
            return;
        }

        PinturaRobada pintura = pinturaMirada;
        pinturaMirada = null;

        pintura.MostrarAuraAccio(false);

        pintura.AtraerHacia(
            puntoAbsorcion,
            velocidadAtraccion
        );

        siguienteUso = Time.time + cooldown;

        if (audioSource != null && sonidoAccio != null)
            audioSource.PlayOneShot(sonidoAccio);

        if (efectoVarita != null)
            efectoVarita.LanzarAccio();

        Debug.Log("Accio lanzado: " + pintura.name);
    }

    // =================================
    // LIMPIEZA
    // =================================

    private void QuitarAuraActual()
    {
        if (pinturaMirada != null)
            pinturaMirada.MostrarAuraAccio(false);

        pinturaMirada = null;
    }

    private void OnDisable()
    {
        QuitarAuraActual();
    }
}
