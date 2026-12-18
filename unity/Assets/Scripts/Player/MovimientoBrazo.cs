
using UnityEngine;

public class MovimientoBrazo : MonoBehaviour
{
    [Header("Referencias")]
    public CharacterController jugador;

    [Header("Movimiento al caminar")]
    public float velocidadBalanceo = 8f;
    public float movimientoVertical = 0.035f;
    public float movimientoLateral = 0.025f;
    public float rotacionBalanceo = 3f;

    [Header("Movimiento en reposo")]
    public float velocidadRespiracion = 1.5f;
    public float movimientoRespiracion = 0.008f;
    public float rotacionRespiracion = 0.5f;

    [Header("Suavidad")]
    public float velocidadTransicion = 8f;

    private Vector3 posicionInicial;
    private Quaternion rotacionInicial;

    private float tiempoCaminar;
    private float tiempoRespirar;

    private void Start()
    {
        // Guardamos la posición y rotación originales.
        posicionInicial = transform.localPosition;
        rotacionInicial = transform.localRotation;

        // Buscamos el CharacterController si no se ha asignado.
        if (jugador == null)
        {
            jugador = GetComponentInParent<CharacterController>();
        }

        if (jugador == null)
        {
            Debug.LogError(
                "MovimientoBrazo: no se ha encontrado el CharacterController."
            );
        }
    }

    private void Update()
    {
        if (jugador == null)
            return;

        // Obtenemos la velocidad horizontal del jugador.
        Vector3 velocidad = jugador.velocity;
        velocidad.y = 0f;

        float intensidad = Mathf.Clamp01(velocidad.magnitude / 4f);

        // Si se está moviendo, balanceamos el brazo.
        if (intensidad > 0.05f)
        {
            MoverBrazo(intensidad);
        }
        else
        {
            // Si está quieto, simulamos la respiración.
            BrazoEnReposo();
        }
    }

    private void MoverBrazo(float intensidad)
    {
        tiempoCaminar += Time.deltaTime * velocidadBalanceo;

        // Movimiento vertical y lateral.
        float vertical =
            Mathf.Abs(Mathf.Sin(tiempoCaminar)) *
            movimientoVertical * intensidad;

        float lateral =
            Mathf.Cos(tiempoCaminar) *
            movimientoLateral * intensidad;

        Vector3 posicionObjetivo = posicionInicial +
            new Vector3(lateral, vertical, 0f);

        // Rotación suave del brazo.
        Quaternion rotacionObjetivo = rotacionInicial *
            Quaternion.Euler(
                Mathf.Sin(tiempoCaminar) * rotacionBalanceo * intensidad,
                0f,
                Mathf.Cos(tiempoCaminar) * rotacionBalanceo * intensidad
            );

        transform.localPosition = Vector3.Lerp(
            transform.localPosition,
            posicionObjetivo,
            Time.deltaTime * velocidadTransicion
        );

        transform.localRotation = Quaternion.Slerp(
            transform.localRotation,
            rotacionObjetivo,
            Time.deltaTime * velocidadTransicion
        );
    }

    private void BrazoEnReposo()
    {
        tiempoRespirar += Time.deltaTime * velocidadRespiracion;

        Vector3 posicionObjetivo = posicionInicial +
            new Vector3(
                0f,
                Mathf.Sin(tiempoRespirar) * movimientoRespiracion,
                0f
            );

        Quaternion rotacionObjetivo = rotacionInicial *
            Quaternion.Euler(
                0f,
                0f,
                Mathf.Sin(tiempoRespirar) * rotacionRespiracion
            );

        transform.localPosition = Vector3.Lerp(
            transform.localPosition,
            posicionObjetivo,
            Time.deltaTime * velocidadTransicion
        );

        transform.localRotation = Quaternion.Slerp(
            transform.localRotation,
            rotacionObjetivo,
            Time.deltaTime * velocidadTransicion
        );
    }
}
