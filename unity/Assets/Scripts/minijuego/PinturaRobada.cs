using System.Collections;
using UnityEngine;

public class PinturaRobada : MonoBehaviour
{
    [Header("Aura de Revelio")]
    [SerializeField] private GameObject aura;

    [Header("Aura de Accio")]
    [SerializeField] private GameObject auraAccio;

    [Header("Cuadro original")]
    [SerializeField] private CuadroInteractuable cuadroOriginal;

    [Header("Absorcion")]
    [SerializeField] private float distanciaAbsorcion = 0f;
    [SerializeField] private float alturaAbsorcion = 0f;

    private Coroutine corrutinaAura;
    private Coroutine corrutinaAtraccion;

    private bool siendoAtraida;
    private bool accioActivo;

    private float tiempoRestanteRevelio;

    private Collider[] collidersPergamino;
    private Rigidbody rb;

    private void Awake()
    {
        collidersPergamino = GetComponentsInChildren<Collider>();
        rb = GetComponent<Rigidbody>();

        if (aura != null)
            aura.SetActive(false);

        if (auraAccio != null)
            auraAccio.SetActive(false);
    }

    // =================================
    // REVELIO
    // =================================

    public void Revelar(float duracion)
    {
        if (aura == null || siendoAtraida)
            return;

        tiempoRestanteRevelio = duracion;

        if (corrutinaAura != null)
            StopCoroutine(corrutinaAura);

        corrutinaAura = StartCoroutine(
            ActivarAuraTemporalmente()
        );
    }

    private IEnumerator ActivarAuraTemporalmente()
    {
        while (tiempoRestanteRevelio > 0f)
        {
            if (!accioActivo)
                aura.SetActive(true);
            else
                aura.SetActive(false);

            tiempoRestanteRevelio -= Time.deltaTime;

            yield return null;
        }

        if (aura != null)
            aura.SetActive(false);

        corrutinaAura = null;
    }

    // =================================
    // AURA DE ACCIO
    // =================================

    public void MostrarAuraAccio(bool activar)
    {
        if (siendoAtraida)
            return;

        accioActivo = activar;

        if (activar)
        {
            if (aura != null)
                aura.SetActive(false);

            if (auraAccio != null)
                auraAccio.SetActive(true);
        }
        else
        {
            if (auraAccio != null)
                auraAccio.SetActive(false);

            if (aura != null &&
                tiempoRestanteRevelio > 0f)
            {
                aura.SetActive(true);
            }
        }
    }

    public bool EstaSiendoAtraida()
    {
        return siendoAtraida;
    }

    // =================================
    // ATRACCION DE ACCIO
    // =================================

    public void AtraerHacia(
        Transform puntoAbsorcion,
        float velocidad)
    {
        if (siendoAtraida || puntoAbsorcion == null)
            return;

        siendoAtraida = true;

        // Desactivar el efecto de flotacion.
        FlotarPintura flotacion =
            GetComponent<FlotarPintura>();

        if (flotacion != null)
        {
            flotacion.DetenerFlotacion();
        }

        accioActivo = false;
        tiempoRestanteRevelio = 0f;

        if (corrutinaAura != null)
        {
            StopCoroutine(corrutinaAura);
            corrutinaAura = null;
        }

        if (aura != null)
            aura.SetActive(false);

        if (auraAccio != null)
            auraAccio.SetActive(false);

        // Desactivar la fisica mientras vuela.
        if (rb != null)
        {
            rb.isKinematic = true;
            rb.useGravity = false;
        }

        // Desactivar todos los colliders del pergamino.
        if (collidersPergamino != null)
        {
            foreach (Collider col in collidersPergamino)
            {
                if (col != null)
                    col.enabled = false;
            }
        }

        corrutinaAtraccion = StartCoroutine(
            MoverHaciaAbsorcion(
                puntoAbsorcion,
                Mathf.Max(velocidad, 0.1f)
            )
        );
    }

    private IEnumerator MoverHaciaAbsorcion(
        Transform puntoAbsorcion,
        float velocidad)
    {
        while (puntoAbsorcion != null)
        {
            Vector3 destino = puntoAbsorcion.position;

            if (alturaAbsorcion != 0f)
                destino += puntoAbsorcion.up * alturaAbsorcion;

            transform.position = Vector3.MoveTowards(
                transform.position,
                destino,
                velocidad * Time.deltaTime
            );

            if (Vector3.Distance(
                transform.position,
                destino) <= 0.05f)
            {
                break;
            }

            yield return null;
        }

        if (puntoAbsorcion == null)
        {
            siendoAtraida = false;
            yield break;
        }

        // Restaurar el cuadro original.
        if (cuadroOriginal != null)
        {
            cuadroOriginal.estaRobado = false;
            cuadroOriginal.ActualizarEstadoCuadro();

            Debug.Log(
                "Cuadro recuperado: " + cuadroOriginal.name
            );

            // Mostrar mensaje de recuperacion.
            if (MensajeRecuperacion.Instance != null)
            {
                MensajeRecuperacion.Instance.MostrarMensaje(
                    "¡PINTURA RECUPERADA!"
                );
            }
        }
        else
        {
            Debug.LogWarning(
                "No se ha asignado el cuadro original de " + name
            );
        }

        // El pergamino desaparece al ser recogido.
        gameObject.SetActive(false);
    }

    // =================================
    // DESACTIVACION
    // =================================

    private void OnDisable()
    {
        if (corrutinaAura != null)
        {
            StopCoroutine(corrutinaAura);
            corrutinaAura = null;
        }

        if (aura != null)
            aura.SetActive(false);

        if (auraAccio != null)
            auraAccio.SetActive(false);
    }
}
