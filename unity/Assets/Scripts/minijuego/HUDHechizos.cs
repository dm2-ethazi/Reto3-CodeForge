using UnityEngine;
using UnityEngine.UI;

public class HUDHechizos : MonoBehaviour
{
    [Header("Imagenes del HUD")]
    [SerializeField] private Image imagenAccio;
    [SerializeField] private Image imagenRevelio;
    [SerializeField] private Image imagenLumos;

    [Header("Scripts de los hechizos")]
    [SerializeField] private HechizoAccio hechizoAccio;
    [SerializeField] private HechizoRevelio hechizoRevelio;
    [SerializeField] private EfectoVarita efectoVarita;

    [Header("Colores")]
    [SerializeField] private Color colorNormal = Color.white;
    [SerializeField] private Color colorCooldown =
        new Color(0.12f, 0.12f, 0.12f, 1f);

    [SerializeField] private Color colorLumosApagado =
        new Color(0.30f, 0.30f, 0.30f, 1f);

    [SerializeField] private Color colorLumosActivo =
        Color.white;

    private bool mirandoCuadro;
    private bool dialogoAbierto;

    private void Start()
    {
        ActualizarVisibilidad();
    }

    private void Update()
    {
        ActualizarAccio();
        ActualizarRevelio();
        ActualizarLumos();
    }

    public void EstablecerMirandoCuadro(bool mirando)
    {
        mirandoCuadro = mirando;
        ActualizarVisibilidad();
    }

    public void EstablecerDialogoAbierto(bool abierto)
    {
        dialogoAbierto = abierto;
        ActualizarVisibilidad();
    }

    private void ActualizarVisibilidad()
    {
        bool mostrarHUD = !mirandoCuadro && !dialogoAbierto;

        if (gameObject.activeSelf != mostrarHUD)
            gameObject.SetActive(mostrarHUD);
    }

    private void ActualizarAccio()
    {
        if (imagenAccio == null || hechizoAccio == null)
            return;

        imagenAccio.color =
            hechizoAccio.TiempoRestanteCooldown > 0f
            ? colorCooldown
            : colorNormal;
    }

    private void ActualizarRevelio()
    {
        if (imagenRevelio == null || hechizoRevelio == null)
            return;

        imagenRevelio.color =
            hechizoRevelio.TiempoRestanteCooldown > 0f
            ? colorCooldown
            : colorNormal;
    }

    private void ActualizarLumos()
    {
        if (imagenLumos == null || efectoVarita == null)
            return;

        imagenLumos.color =
            efectoVarita.LumosActivo
            ? colorLumosActivo
            : colorLumosApagado;
    }
}