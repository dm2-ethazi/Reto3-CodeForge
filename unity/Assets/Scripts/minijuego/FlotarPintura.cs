using UnityEngine;

public class FlotarPintura : MonoBehaviour
{
    [Header("Movimiento vertical")]
    [SerializeField] private float amplitud = 0.25f;
    [SerializeField] private float velocidad = 1.5f;

    [Header("Movimiento de rotacion")]
    [SerializeField] private bool rotar = true;
    [SerializeField] private float velocidadRotacion = 10f;

    private Vector3 posicionInicial;
    private bool flotando = true;

    private void Start()
    {
        posicionInicial = transform.localPosition;
    }

    private void Update()
    {
        if (!flotando)
            return;

        float desplazamiento = Mathf.Sin(
            Time.time * velocidad
        ) * amplitud;

        transform.localPosition = posicionInicial +
            Vector3.up * desplazamiento;

        if (rotar)
        {
            transform.Rotate(
                Vector3.up,
                velocidadRotacion * Time.deltaTime,
                Space.Self
            );
        }
    }

    public void DetenerFlotacion()
    {
        flotando = false;
        enabled = false;
    }
}
