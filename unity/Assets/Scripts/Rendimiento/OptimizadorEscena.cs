using System;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;
using UnityEngine.SceneManagement;
using UnityEngine.Video;

// Ajustes de rendimiento en tiempo de ejecución que no cambian lo que ve el jugador de cerca:
// sombras solo en las luces más próximas, vídeos lejanos en pausa, tope de 60 FPS
// y, en GPU integradas, resolución interna al 80 % reescalada con FSR.
public class OptimizadorEscena : MonoBehaviour
{
    // Cada luz puntual con sombra renderiza la escena 6 veces; en una GPU integrada 2 es el máximo razonable.
    private const int LucesConSombra = 2;
    private const float EscalaGpuIntegrada = 0.8f;
    private const float DistanciaVideo = 20f;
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

    private void Start()
    {
        // Tope en vez de VSync: con VSync, si no se llega a 60, los FPS caen de golpe a 30 o 20.
        QualitySettings.vSyncCount = 0;
        Application.targetFrameRate = 60;

        asset = GraphicsSettings.currentRenderPipeline as UniversalRenderPipelineAsset;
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

        var todas = FindObjectsByType<Light>(FindObjectsInactive.Include, FindObjectsSortMode.None);
        int n = 0;
        foreach (var luz in todas)
            if (luz.type != LightType.Directional && luz.shadows != LightShadows.None)
                n++;

        luces = new Light[n];
        sombraOriginal = new LightShadows[n];
        distancias = new float[n];
        indices = new int[n];
        n = 0;
        foreach (var luz in todas)
        {
            if (luz.type == LightType.Directional || luz.shadows == LightShadows.None)
                continue;
            luces[n] = luz;
            sombraOriginal[n] = luz.shadows;
            n++;
        }

        videos = FindObjectsByType<VideoPlayer>(FindObjectsInactive.Exclude, FindObjectsSortMode.None);
    }

    private static bool EsGpuIntegrada()
    {
        // shortcut: se detecta por fabricante y memoria; si hay quejas en otros equipos, pasar a un ajuste de calidad en el menú.
        string nombre = SystemInfo.graphicsDeviceName;
        return nombre.Contains("Intel") || SystemInfo.graphicsMemorySize <= 2048;
    }

    private void OnDestroy()
    {
        // El asset de URP es compartido: en el editor el cambio se quedaría guardado al salir de Play.
        if (asset == null)
            return;
        asset.renderScale = escalaOriginal;
        asset.upscalingFilter = filtroOriginal;
    }

    private void Update()
    {
        if (Time.unscaledTime < siguienteRevision)
            return;
        siguienteRevision = Time.unscaledTime + Intervalo;

        if (camara == null)
        {
            var principal = Camera.main != null ? Camera.main : FindAnyObjectByType<Camera>();
            if (principal == null)
                return;
            camara = principal.transform;
        }

        Vector3 posicion = camara.position;
        RepartirSombras(posicion);
        GestionarVideos(posicion);
    }

    private void RepartirSombras(Vector3 posicion)
    {
        for (int i = 0; i < luces.Length; i++)
        {
            indices[i] = i;
            var luz = luces[i];
            distancias[i] = luz != null && luz.isActiveAndEnabled
                ? (luz.transform.position - posicion).sqrMagnitude
                : float.MaxValue;
        }

        // Ordena claves e índices a la vez, sin reservar memoria; las distancias se recalculan en cada revisión.
        Array.Sort(distancias, indices);

        for (int k = 0; k < indices.Length; k++)
        {
            int i = indices[k];
            if (luces[i] == null)
                continue;
            var deseada = k < LucesConSombra ? sombraOriginal[i] : LightShadows.None;
            if (luces[i].shadows != deseada)
                luces[i].shadows = deseada;
        }
    }

    private void GestionarVideos(Vector3 posicion)
    {
        float maximo = DistanciaVideo * DistanciaVideo;
        foreach (var video in videos)
        {
            if (video == null || (video.clip == null && string.IsNullOrEmpty(video.url)))
                continue;

            bool cerca = (video.transform.position - posicion).sqrMagnitude <= maximo;
            if (cerca && !MenuJuego.Pausado)
            {
                if (!video.isPlaying)
                    video.Play();
            }
            // Solo se pausa tras pintar un fotograma, para que el cuadro no se quede en negro.
            else if (video.isPlaying && video.frame > 0)
            {
                video.Pause();
            }
        }
    }
}
