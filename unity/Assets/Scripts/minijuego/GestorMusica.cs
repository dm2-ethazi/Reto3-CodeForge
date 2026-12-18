using UnityEngine;

public class GestorMusica : MonoBehaviour
{
    public static GestorMusica Instancia;

    [Header("Configuración")]
    [SerializeField] private AudioClip musicaFondo;
    [SerializeField, Range(0f, 1f)] private float volumen = 0.3f;

    private AudioSource audioSource;

    private void Awake()
    {
        if (Instancia != null && Instancia != this)
        {
            Destroy(gameObject);
            return;
        }

        Instancia = this;
        DontDestroyOnLoad(gameObject);

        audioSource = GetComponent<AudioSource>();

        if (audioSource == null)
            audioSource = gameObject.AddComponent<AudioSource>();

        audioSource.clip = musicaFondo;
        audioSource.volume = volumen;
        audioSource.loop = true;
        audioSource.playOnAwake = false;
        audioSource.spatialBlend = 0f;
        audioSource.ignoreListenerPause = true;

        audioSource.Play();
    }
}
