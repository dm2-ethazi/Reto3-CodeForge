using UnityEngine;
using UnityEngine.InputSystem;

public class HechizoLumos : MonoBehaviour
{
    [Header("Efecto de la varita")]
    [SerializeField] private EfectoVarita efectoVarita;

    [Header("Sonido")]
    [SerializeField] private AudioSource audioSource;
    [SerializeField] private AudioClip sonidoLumos;

    private void Update()
    {
        if (MenuJuego.Pausado) return;
        if (Keyboard.current != null && Keyboard.current.lKey.wasPressedThisFrame)
        {
            AlternarLumos();
        }
    }

    private void AlternarLumos()
    {
        if (efectoVarita == null) return;

        // Comprobamos si estaba apagado antes de pulsar.
        bool estabaApagado = !efectoVarita.LumosActivo;

        efectoVarita.AlternarLumos();

        // El sonido solo se reproduce al encenderlo.
        if (estabaApagado && audioSource != null && sonidoLumos != null)
        {
            audioSource.PlayOneShot(sonidoLumos);
        }
    }
}
