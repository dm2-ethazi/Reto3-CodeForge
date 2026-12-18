using System.Collections;
using UnityEngine;

public class OndaRevelio : MonoBehaviour
{
    [Header("Esfera")]
    [SerializeField] private GameObject esfera;
    [SerializeField] private float duracion = 1.5f;
    [SerializeField] private float escalaInicial = 0.2f;
    [SerializeField] private float escalaFinal = 30f;

    [Header("Transparencia")]
    [Range(0f, 1f)]
    [SerializeField] private float alphaInicial = 0.45f;

    private Renderer rendererEsfera;
    private MaterialPropertyBlock propiedades;
    private Coroutine animacion;

    private void Awake()
    {
        if (esfera != null)
        {
            rendererEsfera = esfera.GetComponent<Renderer>();
            propiedades = new MaterialPropertyBlock();
            esfera.SetActive(false);
        }
    }

    public void LanzarOnda()
    {
        if (esfera == null || rendererEsfera == null)
        {
            Debug.LogError("OndaRevelio: falta asignar la esfera.");
            return;
        }

        if (animacion != null)
            StopCoroutine(animacion);

        animacion = StartCoroutine(AnimarOnda());
    }

    private IEnumerator AnimarOnda()
    {
        esfera.SetActive(true);

        float tiempo = 0f;

        while (tiempo < duracion)
        {
            tiempo += Time.deltaTime;

            float progreso = Mathf.Clamp01(tiempo / duracion);

            // Crecimiento suave.
            float crecimiento = Mathf.SmoothStep(
                0f, 1f, progreso
            );

            float escala = Mathf.Lerp(
                escalaInicial,
                escalaFinal,
                crecimiento
            );

            esfera.transform.localScale =
                Vector3.one * escala;

            // Desvanecimiento progresivo.
            float alpha = Mathf.Lerp(
                alphaInicial,
                0f,
                progreso
            );

            rendererEsfera.GetPropertyBlock(propiedades);

            Color color = rendererEsfera.sharedMaterial.GetColor("_BaseColor");
            color.a = alpha;

            propiedades.SetColor("_BaseColor", color);

            rendererEsfera.SetPropertyBlock(propiedades);

            yield return null;
        }

        esfera.SetActive(false);
        animacion = null;
    }
}
