using UnityEngine;

public class CuadroInteractuable : MonoBehaviour
{
    [Header("Personaje de la API")]
    public string personajeId;

    [Header("Estado del cuadro")]
    public bool estaRobado;

    [Header("Partes del cuadro")]
    public Renderer[] partesDelCuadro;

    [Header("Retrato del personaje")]
    [SerializeField] private GameObject retrato;

    [Header("Aura magica")]
    public Renderer[] renderersAura;

    private bool estaResaltado;

    private void Awake()
    {
        // El aura comienza apagada.
        ActivarAura(false);
    }

    private void Start()
    {
        // Si no se han asignado las partes manualmente,
        // buscamos los renderers del cuadro.
        if (partesDelCuadro == null ||
            partesDelCuadro.Length == 0)
        {
            partesDelCuadro =
                GetComponentsInChildren<Renderer>(true);
        }

        ActivarAura(false);
        ActualizarEstadoCuadro();
    }

    private void OnValidate()
    {
        ActualizarEstadoCuadro();
    }

    public void ActualizarEstadoCuadro()
    {
        if (retrato != null)
        {
            retrato.SetActive(!estaRobado);
        }
    }

    public void Resaltar()
    {
        if (estaResaltado)
            return;

        estaResaltado = true;
        ActivarAura(true);
    }

    public void QuitarResaltado()
    {
        if (!estaResaltado)
            return;

        estaResaltado = false;
        ActivarAura(false);
    }

    private void ActivarAura(bool activar)
    {
        if (renderersAura == null)
            return;

        foreach (Renderer aura in renderersAura)
        {
            if (aura != null)
                aura.enabled = activar;
        }
    }

    private void OnDisable()
    {
        estaResaltado = false;
        ActivarAura(false);
    }
}
