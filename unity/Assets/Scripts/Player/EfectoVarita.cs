using System.Collections;
using UnityEngine;

public class EfectoVarita : MonoBehaviour
{
    [Header("Particulas")]
    [SerializeField] private ParticleSystem particulasPermanentes;
    [SerializeField] private ParticleSystem destelloHechizo;

    [Header("Llama y chispas")]
    [SerializeField] private ParticleSystem llamaVarita;
    [SerializeField] private ParticleSystem chispasVarita;

    [Header("Luz Lumos")]
    [SerializeField] private Light luzLumos;
    [SerializeField] private Color colorLumos = new Color(1f, 0.75f, 0.15f);

    [Header("Colores")]
    [SerializeField] private Color colorRevelio = new Color(0f, 0.75f, 1f);
    [SerializeField] private Color colorAccio = new Color(0.65f, 0.2f, 1f);
    [SerializeField] private Color colorNormal = new Color(0.5f, 0.85f, 1f);

    [Header("Intensidad de la llama")]
    [SerializeField] private float multiplicadorTamano = 4f;
    [SerializeField] private float multiplicadorEmision = 3f;
    [SerializeField] private float duracionIntensidad = 2f;
    [SerializeField] private float velocidadSubida = 0.15f;

    private Color ultimoColor;
    private bool lumosActivo;

    public bool LumosActivo => lumosActivo;

    private Coroutine corrutinaIntensidad;

    private float tamanoBaseLlama = 1f;
    private float emisionBaseLlama = 1f;
    private float tamanoBaseChispas = 1f;
    private float emisionBaseChispas = 1f;

    private void Awake()
    {
        ultimoColor = colorNormal;

        if (llamaVarita != null)
        {
            var main = llamaVarita.main;
            var emission = llamaVarita.emission;

            tamanoBaseLlama = main.startSizeMultiplier;
            emisionBaseLlama = emission.rateOverTimeMultiplier;
        }

        if (chispasVarita != null)
        {
            var main = chispasVarita.main;
            var emission = chispasVarita.emission;

            tamanoBaseChispas = main.startSizeMultiplier;
            emisionBaseChispas = emission.rateOverTimeMultiplier;
        }

        if (luzLumos != null)
        {
            luzLumos.enabled = false;
            luzLumos.gameObject.SetActive(false);
        }
    }

    private void Start()
    {
        if (particulasPermanentes != null)
            particulasPermanentes.Play();

        if (llamaVarita != null)
        {
            AplicarColorSistema(llamaVarita, colorNormal);
            llamaVarita.Play();
        }

        if (chispasVarita != null)
        {
            AplicarColorSistema(chispasVarita, colorNormal);
            chispasVarita.Play();
        }

        if (destelloHechizo != null)
            destelloHechizo.Stop();
    }

    private void LateUpdate()
    {
        // Mantener la luz activa mientras Lumos esté encendido.
        if (lumosActivo && luzLumos != null)
        {
            if (!luzLumos.gameObject.activeSelf)
                luzLumos.gameObject.SetActive(true);

            if (!luzLumos.enabled)
                luzLumos.enabled = true;
        }
    }

    public void LanzarRevelio()
    {
        AplicarColor(colorRevelio);
    }

    public void LanzarAccio()
    {
        AplicarColor(colorAccio);
    }

    // =================================
    // LUMOS
    // =================================

    public void AlternarLumos()
    {
        if (lumosActivo)
            DesactivarLumos();
        else
            ActivarLumos();
    }

    public void ActivarLumos()
    {
        if (lumosActivo)
            return;

        lumosActivo = true;

        if (luzLumos != null)
        {
            luzLumos.gameObject.SetActive(true);
            luzLumos.color = colorLumos;
            luzLumos.enabled = true;
        }

        AplicarColorSistema(llamaVarita, colorLumos);
        AplicarColorSistema(chispasVarita, colorLumos);

        AumentarIntensidad();
    }

    public void DesactivarLumos()
    {
        if (!lumosActivo)
            return;

        lumosActivo = false;

        if (luzLumos != null)
        {
            luzLumos.enabled = false;
            luzLumos.gameObject.SetActive(false);
        }

        AplicarColorSistema(llamaVarita, ultimoColor);
        AplicarColorSistema(chispasVarita, ultimoColor);

        if (corrutinaIntensidad != null)
        {
            StopCoroutine(corrutinaIntensidad);
            corrutinaIntensidad = null;
        }

        AplicarIntensidad(1f);
    }

    // =================================
    // COLORES DE HECHIZOS
    // =================================

    private void AplicarColor(Color color)
    {
        ultimoColor = color;

        if (!lumosActivo)
        {
            if (particulasPermanentes != null)
            {
                var main = particulasPermanentes.main;
                main.startColor = color;

                particulasPermanentes.Stop();
                particulasPermanentes.Play();
            }

            AplicarColorSistema(llamaVarita, color);
            AplicarColorSistema(chispasVarita, color);
        }

        if (destelloHechizo != null)
        {
            var main = destelloHechizo.main;
            main.startColor = color;

            var emision = destelloHechizo.emission;

            emision.SetBursts(new ParticleSystem.Burst[]
            {
                new ParticleSystem.Burst(0f, 20)
            });

            destelloHechizo.Play();
        }

        AumentarIntensidad();
    }

    private void AplicarColorSistema(
        ParticleSystem sistema,
        Color color)
    {
        if (sistema == null)
            return;

        var main = sistema.main;
        main.startColor = color;
    }

    // =================================
    // INTENSIDAD
    // =================================

    private void AumentarIntensidad()
    {
        if (corrutinaIntensidad != null)
            StopCoroutine(corrutinaIntensidad);

        corrutinaIntensidad = StartCoroutine(AnimarIntensidad());
    }

    private IEnumerator AnimarIntensidad()
    {
        float tiempo = 0f;

        while (tiempo < velocidadSubida)
        {
            tiempo += Time.deltaTime;

            float progreso = Mathf.Clamp01(
                tiempo / velocidadSubida
            );

            float intensidad = Mathf.Lerp(
                1f,
                multiplicadorTamano,
                progreso
            );

            AplicarIntensidad(intensidad);

            yield return null;
        }

        AplicarIntensidad(multiplicadorTamano);

        // Lumos mantiene la llama aumentada indefinidamente.
        if (lumosActivo)
        {
            corrutinaIntensidad = null;
            yield break;
        }

        yield return new WaitForSeconds(duracionIntensidad);

        tiempo = 0f;

        while (tiempo < velocidadSubida)
        {
            tiempo += Time.deltaTime;

            float progreso = Mathf.Clamp01(
                tiempo / velocidadSubida
            );

            float intensidad = Mathf.Lerp(
                multiplicadorTamano,
                1f,
                progreso
            );

            AplicarIntensidad(intensidad);

            yield return null;
        }

        AplicarIntensidad(1f);
        corrutinaIntensidad = null;
    }

    private void AplicarIntensidad(float intensidad)
    {
        if (llamaVarita != null)
        {
            var main = llamaVarita.main;
            var emission = llamaVarita.emission;

            main.startSizeMultiplier =
                tamanoBaseLlama * intensidad;

            emission.rateOverTimeMultiplier =
                emisionBaseLlama *
                Mathf.Lerp(
                    1f,
                    multiplicadorEmision,
                    intensidad / multiplicadorTamano
                );
        }

        if (chispasVarita != null)
        {
            var main = chispasVarita.main;
            var emission = chispasVarita.emission;

            main.startSizeMultiplier =
                tamanoBaseChispas * intensidad;

            emission.rateOverTimeMultiplier =
                emisionBaseChispas *
                Mathf.Lerp(
                    1f,
                    multiplicadorEmision,
                    intensidad / multiplicadorTamano
                );
        }
    }
}
