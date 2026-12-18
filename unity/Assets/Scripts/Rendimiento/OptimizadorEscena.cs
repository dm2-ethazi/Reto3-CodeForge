using System;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;
using UnityEngine.SceneManagement;
using UnityEngine.Video;

// Ajustes de rendimiento:
// sombras solo en las luces más próximas y límite de 60 FPS.
// Los vídeos se reproducen durante la partida y se pausan con los menús.
public class OptimizadorEscena : MonoBehaviour
{
    private const int LucesConSombra = 2;
    private const float EscalaGpuIntegrada = 0.8f;
    private const float Intervalo = 0.25f;

    private Light[] luces;
    private LightShadows[] sombraOriginal;
    private float[] distancias;
    private int[] indices;

    private VideoPlayer[] videos;
    private Transform camara;

    private float siguienteRevision;

    private UniversalRenderPipelineAsset asset;
    private float escalaOriginal;
    private UpscalingFilterSelection filtroOriginal;

    // =================================
    // REGISTRO
    // =================================

    [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.BeforeSceneLoad)]
    private static void Registrar()
    {
        SceneManager.sceneLoaded -= Crear;
        SceneManager.sceneLoaded += Crear;
    }

    private static void Crear(Scene escena, LoadSceneMode modo)
    {
        var objeto = new GameObject("OptimizadorEscena");

        SceneManager.MoveGameObjectToScene(objeto, escena);

        objeto.AddComponent<OptimizadorEscena>();
    }

    // =================================
    // INICIO
    // =================================

    private void Start()
    {
        QualitySettings.vSyncCount = 0;
        Application.targetFrameRate = 60;

        // Configuración de URP.

        asset = GraphicsSettings.currentRenderPipeline
            as UniversalRenderPipelineAsset;

        if (asset != null && EsGpuIntegrada())
        {
            escalaOriginal = asset.renderScale;
            filtroOriginal = asset.upscalingFilter;

            asset.renderScale = EscalaGpuIntegrada;
            asset.upscalingFilter = UpscalingFilterSelection.FSR;
        }
        else
        {
            asset = null;
        }

        // Buscar luces.

        var todas = FindObjectsByType<Light>(
            FindObjectsInactive.Include,
            FindObjectsSortMode.None
        );

        int n = 0;

        foreach (var luz in todas)
        {
            if (luz.type != LightType.Directional &&
                luz.shadows != LightShadows.None)
            {
                n++;
            }
        }

        luces = new Light[n];
        sombraOriginal = new LightShadows[n];
        distancias = new float[n];
        indices = new int[n];

        n = 0;

        foreach (var luz in todas)
        {
            if (luz.type == LightType.Directional ||
                luz.shadows == LightShadows.None)
            {
                continue;
            }

            luces[n] = luz;
            sombraOriginal[n] = luz.shadows;

            n++;
        }

        // Buscar reproductores de vídeo.

        videos = FindObjectsByType<VideoPlayer>(
            FindObjectsInactive.Exclude,
            FindObjectsSortMode.None
        );
    }

    // =================================
    // DETECTAR GPU
    // =================================

    private static bool EsGpuIntegrada()
    {
        string nombre = SystemInfo.graphicsDeviceName;

        return nombre.Contains("Intel") ||
               SystemInfo.graphicsMemorySize <= 2048;
    }

    // =================================
    // RESTAURAR CONFIGURACION
    // =================================

    private void OnDestroy()
    {
        if (asset == null)
            return;

        asset.renderScale = escalaOriginal;
        asset.upscalingFilter = filtroOriginal;
    }

    // =================================
    // ACTUALIZACION
    // =================================

    private void Update()
    {
        if (Time.unscaledTime < siguienteRevision)
            return;

        siguienteRevision = Time.unscaledTime + Intervalo;

        if (camara == null)
        {
            var principal = Camera.main != null
                ? Camera.main
                : FindAnyObjectByType<Camera>();

            if (principal == null)
                return;

            camara = principal.transform;
        }

        Vector3 posicion = camara.position;

        RepartirSombras(posicion);

        GestionarVideos(posicion);
    }

    // =================================
    // OPTIMIZAR SOMBRAS
    // =================================

    private void RepartirSombras(Vector3 posicion)
    {
        for (int i = 0; i < luces.Length; i++)
        {
            indices[i] = i;

            var luz = luces[i];

            distancias[i] =
                luz != null && luz.isActiveAndEnabled
                ? (luz.transform.position - posicion).sqrMagnitude
                : float.MaxValue;
        }

        Array.Sort(distancias, indices);

        for (int k = 0; k < indices.Length; k++)
        {
            int i = indices[k];

            if (luces[i] == null)
                continue;

            var deseada = k < LucesConSombra
                ? sombraOriginal[i]
                : LightShadows.None;

            if (luces[i].shadows != deseada)
                luces[i].shadows = deseada;
        }
    }

    // =================================
    // GESTIONAR VIDEOS
    // =================================

    private void GestionarVideos(Vector3 posicion)
    {
        foreach (var video in videos)
        {
            if (video == null || !video.isActiveAndEnabled)
                continue;

            if (video.clip == null &&
                string.IsNullOrEmpty(video.url))
                continue;

            // MENÚ ABIERTO: PAUSAR VÍDEOS.

            if (MenuJuego.Pausado)
            {
                if (video.isPlaying && video.frame > 0)
                    video.Pause();
            }
            else
            {
                // PARTIDA: MANTENER VÍDEOS REPRODUCIÉNDOSE.

                if (!video.isPlaying)
                    video.Play();
            }
        }
    }
}
