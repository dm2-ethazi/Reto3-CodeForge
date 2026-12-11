using System.Collections;
using UnityEngine;

public class PinturaRobada : MonoBehaviour
{
    [Header("Aura de Revelio")]
    [SerializeField] private GameObject aura;

    private Coroutine corrutinaAura;

    private void Awake()
    {
        if (aura != null)
            aura.SetActive(false);
    }

    public void Revelar(float duracion)
    {
        if (aura == null)
        {
            Debug.LogWarning("No se ha asignado el aura en " + name);
            return;
        }

        // Reinicia el tiempo si Revelio vuelve a detectar la pintura.
        if (corrutinaAura != null)
            StopCoroutine(corrutinaAura);

        corrutinaAura = StartCoroutine(
            ActivarAuraTemporalmente(duracion)
        );
    }

    private IEnumerator ActivarAuraTemporalmente(float duracion)
    {
        aura.SetActive(true);

        yield return new WaitForSeconds(duracion);

        aura.SetActive(false);
        corrutinaAura = null;
    }
}
