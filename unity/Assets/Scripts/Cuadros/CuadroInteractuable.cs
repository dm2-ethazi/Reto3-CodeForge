using UnityEngine;

public class CuadroInteractuable : MonoBehaviour
{
    [Header("Estado del cuadro")]
    public bool estaRobado = false;

    [Header("Informacion del personaje")]
    public string nombrePersonaje;
    public string casa;
    public string rol;

    [TextArea(3, 8)]
    public string descripcion;

    [Header("Imagen del personaje")]
    public Sprite imagenPersonaje;

    [Header("Resaltado")]
    public Renderer[] partesDelCuadro;
    public Color colorResaltado = new Color(1f, 0.65f, 0.15f);
    [Range(0f, 5f)]
    public float intensidadBrillo = 1.5f;

    private MaterialPropertyBlock bloqueOriginal;
    private MaterialPropertyBlock bloqueResaltado;

    private bool estaResaltado;

    private static readonly int BaseColor =
        Shader.PropertyToID("_BaseColor");

    private static readonly int EmissionColor =
        Shader.PropertyToID("_EmissionColor");

    private void Awake()
    {
        bloqueOriginal = new MaterialPropertyBlock();
        bloqueResaltado = new MaterialPropertyBlock();

        if (partesDelCuadro == null || partesDelCuadro.Length == 0)
        {
            partesDelCuadro = GetComponentsInChildren<Renderer>();
        }
    }

    public void Resaltar()
    {
        if (estaResaltado)
            return;

        foreach (Renderer rend in partesDelCuadro)
        {
            if (rend == null)
                continue;

            rend.GetPropertyBlock(bloqueOriginal);

            Material material = rend.sharedMaterial;

            if (material == null)
                continue;

            bloqueResaltado.SetColor(
                BaseColor,
                colorResaltado
            );

            if (material.HasProperty(EmissionColor))
            {
                bloqueResaltado.SetColor(
                    EmissionColor,
                    colorResaltado * intensidadBrillo
                );
            }

            rend.SetPropertyBlock(bloqueResaltado);
        }

        estaResaltado = true;
    }

    public void QuitarResaltado()
    {
        if (!estaResaltado)
            return;

        foreach (Renderer rend in partesDelCuadro)
        {
            if (rend == null)
                continue;

            rend.SetPropertyBlock(null);
        }

        estaResaltado = false;
    }

    private void OnDisable()
    {
        QuitarResaltado();
    }
}
