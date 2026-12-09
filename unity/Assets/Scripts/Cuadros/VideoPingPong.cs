using UnityEngine;
using UnityEngine.Video;

public class VideoPingPong : MonoBehaviour
{
    public VideoPlayer videoPlayer;

    private bool haciaDelante = true;
    private bool cambiando = false;

    void Start()
    {
        if (videoPlayer == null)
        {
            Debug.LogError("Asigna el Video Player en el Inspector.");
            return;
        }

        videoPlayer.isLooping = false;
        videoPlayer.playbackSpeed = 1f;

        videoPlayer.loopPointReached += AlLlegarAlFinal;
        videoPlayer.Play();
    }

    void AlLlegarAlFinal(VideoPlayer vp)
    {
        if (cambiando) return;

        cambiando = true;

        // Unity Video Player no garantiza velocidad negativa.
        // Por ahora detenemos el vídeo al llegar al final.
        Debug.Log("El vídeo ha llegado al final.");
    }

    void OnDestroy()
    {
        if (videoPlayer != null)
            videoPlayer.loopPointReached -= AlLlegarAlFinal;
    }
}
