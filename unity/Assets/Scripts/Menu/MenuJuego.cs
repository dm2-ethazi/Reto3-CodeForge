using TMPro;
using UnityEngine;
using UnityEngine.Events;
using UnityEngine.EventSystems;
using UnityEngine.InputSystem;
using UnityEngine.InputSystem.UI;
using UnityEngine.SceneManagement;
using UnityEngine.UI;

public class MenuJuego : MonoBehaviour
{
    private enum Pantalla
    {
        Partida,
        Inicio,
        Pausa,
        Confirmacion
    }

    public static bool Pausado { get; private set; }

    private static MenuJuego responsablePausa;
    // Lo activa Reiniciar para que la escena recargada empiece jugando, sin pasar por el inicio.
    private static bool saltarInicio;
    private Pantalla pantallaActual;
    private Pantalla origenConfirmacion;
    private CursorLockMode bloqueoCursorAnterior;
    private bool cursorVisibleAntes;
    private GameObject fondo;
    private GameObject fondoImagen;
    private Sprite spriteBoton;
    private TMP_FontAsset fuente;
    private GameObject panelInicio;
    private GameObject panelPausa;
    private GameObject panelConfirmacion;

    [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.BeforeSceneLoad)]
    private static void Registrar()
    {
        SceneManager.sceneLoaded -= CrearMenu;
        SceneManager.sceneLoaded += CrearMenu;
    }

    private static void CrearMenu(Scene escena, LoadSceneMode modo)
    {
        var objeto = new GameObject("MenuJuego", typeof(RectTransform), typeof(Canvas),
            typeof(CanvasScaler), typeof(GraphicRaycaster));
        SceneManager.MoveGameObjectToScene(objeto, escena);
        objeto.AddComponent<MenuJuego>();
    }

    private void Awake()
    {
        if (FindAnyObjectByType<EventSystem>() == null)
        {
            var eventos = new GameObject("Sistema de eventos");
            eventos.transform.SetParent(transform, false);
            eventos.AddComponent<EventSystem>();
            eventos.AddComponent<InputSystemUIInputModule>();
        }

        var canvas = GetComponent<Canvas>();
        canvas.renderMode = RenderMode.ScreenSpaceOverlay;
        canvas.sortingOrder = 100;

        var escalador = GetComponent<CanvasScaler>();
        escalador.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
        escalador.referenceResolution = new Vector2(1920f, 1080f);
        escalador.matchWidthOrHeight = 0.5f;

        fondo = new GameObject("Fondo", typeof(RectTransform), typeof(Image));
        var rectFondo = (RectTransform)fondo.transform;
        rectFondo.SetParent(transform, false);
        rectFondo.anchorMin = Vector2.zero;
        rectFondo.anchorMax = Vector2.one;
        rectFondo.offsetMin = Vector2.zero;
        rectFondo.offsetMax = Vector2.zero;
        fondo.GetComponent<Image>().color = new Color(0f, 0f, 0f, 0.75f);

        // Ilustración a pantalla completa para el inicio; la pausa deja ver el juego congelado.
        var sprites = Resources.LoadAll<Sprite>("Menu/FondoMenu");
        fondoImagen = new GameObject("FondoImagen", typeof(RectTransform), typeof(Image), typeof(AspectRatioFitter));
        fondoImagen.transform.SetParent(rectFondo, false);
        var imagenFondo = fondoImagen.GetComponent<Image>();
        imagenFondo.raycastTarget = false;
        if (sprites.Length > 0)
        {
            imagenFondo.sprite = sprites[0];
            var ajuste = fondoImagen.GetComponent<AspectRatioFitter>();
            ajuste.aspectMode = AspectRatioFitter.AspectMode.EnvelopeParent;
            ajuste.aspectRatio = sprites[0].rect.width / sprites[0].rect.height;
        }
        else
        {
            imagenFondo.color = Color.black;
        }

        var texturaBoton = Resources.Load<Texture2D>("Menu/BotonMenu");
        if (texturaBoton != null)
            spriteBoton = Sprite.Create(texturaBoton, new Rect(0f, 0f, texturaBoton.width, texturaBoton.height), new Vector2(0.5f, 0.5f));
        fuente = Resources.Load<TMP_FontAsset>("Menu/Cinzel-Bold SDF");
        if (fuente == null)
            fuente = TMP_Settings.defaultFontAsset;

        panelInicio = CrearPanel(rectFondo, "Inicio");
        var titulo = CrearTexto(panelInicio.transform, "CodeForge", 96f);
        titulo.color = new Color(1f, 0.84f, 0.45f);
        CrearBoton(panelInicio.transform, "Empezar", Empezar);
        CrearBoton(panelInicio.transform, "Salir", PedirConfirmacion);

        panelPausa = CrearPanel(rectFondo, "Pausa");
        CrearBoton(panelPausa.transform, "Continuar", Continuar);
        CrearBoton(panelPausa.transform, "Reiniciar partida", ReiniciarPartida);
        CrearBoton(panelPausa.transform, "Salir al inicio", SalirAlInicio);
        CrearBoton(panelPausa.transform, "Salir al escritorio", PedirConfirmacion);

        panelConfirmacion = CrearPanel(rectFondo, "Confirmación");
        CrearTexto(panelConfirmacion.transform, "¿Seguro que quieres salir del juego?", 38f);
        CrearBoton(panelConfirmacion.transform, "Sí", SalirDelJuego);
        CrearBoton(panelConfirmacion.transform, "No", CancelarConfirmacion);

        if (saltarInicio)
        {
            saltarInicio = false;
            Empezar();
        }
        else
        {
            Mostrar(Pantalla.Inicio);
        }
    }

    private void Update()
    {
        if (pantallaActual != Pantalla.Partida)
        {
            // Los controles de la escena pueden bloquear el cursor en Start.
            Cursor.lockState = CursorLockMode.None;
            Cursor.visible = true;
        }

        var teclado = Keyboard.current;
        if (teclado == null || !teclado.escapeKey.wasPressedThisFrame)
            return;

        switch (pantallaActual)
        {
            case Pantalla.Partida:
                bloqueoCursorAnterior = Cursor.lockState;
                cursorVisibleAntes = Cursor.visible;
                Mostrar(Pantalla.Pausa);
                break;
            case Pantalla.Pausa:
                Continuar();
                break;
            case Pantalla.Confirmacion:
                CancelarConfirmacion();
                break;
        }
    }

    private void Mostrar(Pantalla pantalla)
    {
        pantallaActual = pantalla;
        panelInicio.SetActive(pantalla == Pantalla.Inicio);
        panelPausa.SetActive(pantalla == Pantalla.Pausa);
        panelConfirmacion.SetActive(pantalla == Pantalla.Confirmacion);
        fondo.SetActive(pantalla != Pantalla.Partida);
        fondoImagen.SetActive(pantalla == Pantalla.Inicio ||
            (pantalla == Pantalla.Confirmacion && origenConfirmacion == Pantalla.Inicio));

        if (pantalla == Pantalla.Partida)
        {
            RestaurarSimulacion();
            return;
        }

        responsablePausa = this;
        Pausado = true;
        Time.timeScale = 0f;
        AudioListener.pause = true;
        Cursor.lockState = CursorLockMode.None;
        Cursor.visible = true;
    }

    private void Empezar()
    {
        Mostrar(Pantalla.Partida);
        Cursor.lockState = CursorLockMode.Locked;
        Cursor.visible = false;
    }

    private void Continuar()
    {
        Mostrar(Pantalla.Partida);
        Cursor.lockState = bloqueoCursorAnterior;
        Cursor.visible = cursorVisibleAntes;
    }

    private void PedirConfirmacion()
    {
        origenConfirmacion = pantallaActual;
        Mostrar(Pantalla.Confirmacion);
    }

    private void CancelarConfirmacion()
    {
        Mostrar(origenConfirmacion);
    }

    private void ReiniciarPartida()
    {
        saltarInicio = true;
        SalirAlInicio();
    }

    private void SalirAlInicio()
    {
        Time.timeScale = 1f;
        AudioListener.pause = false;
        SceneManager.LoadScene(SceneManager.GetActiveScene().buildIndex);
    }

    private void SalirDelJuego()
    {
        Application.Quit();
#if UNITY_EDITOR
        UnityEditor.EditorApplication.isPlaying = false;
#endif
    }

    private void OnDestroy()
    {
        if (responsablePausa == this)
            RestaurarSimulacion();
    }

    private static void RestaurarSimulacion()
    {
        responsablePausa = null;
        Pausado = false;
        Time.timeScale = 1f;
        AudioListener.pause = false;
    }

    private GameObject CrearPanel(Transform padre, string nombre)
    {
        var panel = new GameObject(nombre, typeof(RectTransform), typeof(VerticalLayoutGroup));
        var rect = (RectTransform)panel.transform;
        rect.SetParent(padre, false);
        rect.sizeDelta = new Vector2(900f, 640f);

        var distribucion = panel.GetComponent<VerticalLayoutGroup>();
        distribucion.childAlignment = TextAnchor.MiddleCenter;
        distribucion.spacing = 18f;
        distribucion.childControlWidth = true;
        distribucion.childControlHeight = true;
        distribucion.childForceExpandWidth = false;
        distribucion.childForceExpandHeight = false;
        return panel;
    }

    private Button CrearBoton(Transform padre, string texto, UnityAction accion)
    {
        var objeto = new GameObject(texto, typeof(RectTransform), typeof(Image),
            typeof(Button), typeof(LayoutElement));
        objeto.transform.SetParent(padre, false);

        var imagen = objeto.GetComponent<Image>();
        if (spriteBoton != null)
            imagen.sprite = spriteBoton;
        else
            imagen.color = new Color(0.18f, 0.22f, 0.30f);
        var boton = objeto.GetComponent<Button>();
        boton.targetGraphic = imagen;
        var colores = boton.colors;
        colores.highlightedColor = new Color(1f, 0.92f, 0.7f);
        colores.pressedColor = new Color(0.75f, 0.7f, 0.6f);
        colores.selectedColor = Color.white;
        boton.colors = colores;
        boton.onClick.AddListener(accion);

        var tamano = objeto.GetComponent<LayoutElement>();
        // Proporción del sprite (890 x 232) para que la filigrana no se deforme.
        tamano.preferredWidth = 440f;
        tamano.preferredHeight = 115f;

        var etiqueta = CrearTexto(objeto.transform, texto, 34f);
        etiqueta.color = new Color(1f, 0.9f, 0.62f);
        var rect = etiqueta.rectTransform;
        rect.anchorMin = Vector2.zero;
        rect.anchorMax = Vector2.one;
        rect.offsetMin = Vector2.zero;
        rect.offsetMax = Vector2.zero;
        return boton;
    }

    private TextMeshProUGUI CrearTexto(Transform padre, string texto, float tamano)
    {
        var objeto = new GameObject("Texto", typeof(RectTransform), typeof(TextMeshProUGUI));
        objeto.transform.SetParent(padre, false);
        var etiqueta = objeto.GetComponent<TextMeshProUGUI>();
        etiqueta.font = fuente;
        etiqueta.text = texto;
        etiqueta.fontSize = tamano;
        etiqueta.alignment = TextAlignmentOptions.Center;
        etiqueta.color = Color.white;
        etiqueta.raycastTarget = false;
        return etiqueta;
    }
}
