using UnityEngine;
using UnityEngine.InputSystem;

public class HechizoAccio : MonoBehaviour
{
    [Header("Deteccion de pergaminos")]
    [SerializeField] private Camera camaraJugador;
    [SerializeField] private float distanciaMaxima = 50f;

    [Header("Punto de absorcion")]
    [SerializeField] private Transform puntoAbsorcion;

    [Header("Atraccion Accio")]
    [SerializeField] private float velocidadAtraccion = 15f;

    private PinturaRobada pinturaMirada;

    private void Update()
    {
        DetectarPintura();

        if (Keyboard.current != null &&
            Keyboard.current.fKey.wasPressedThisFrame)
        {
            LanzarAccio();
        }
    }

    private void DetectarPintura()
    {
        if (camaraJugador == null)
            return;

        PinturaRobada nuevaPintura = null;

        Ray rayo = new Ray(
            camaraJugador.transform.position,
            camaraJugador.transform.forward
        );

        if (Physics.Raycast(
            rayo,
            out RaycastHit impacto,
            distanciaMaxima))
        {
            nuevaPintura =
                impacto.collider.GetComponentInParent<PinturaRobada>();

            if (nuevaPintura != null &&
                nuevaPintura.EstaSiendoAtraida())
            {
                nuevaPintura = null;
            }
        }

        if (pinturaMirada == nuevaPintura)
            return;

        if (pinturaMirada != null)
            pinturaMirada.MostrarAuraAccio(false);

        pinturaMirada = nuevaPintura;

        if (pinturaMirada != null)
            pinturaMirada.MostrarAuraAccio(true);
    }

    private void LanzarAccio()
    {
        if (pinturaMirada == null)
            return;

        if (puntoAbsorcion == null)
        {
            Debug.LogError(
                "No has asignado el PuntoAbsorcion en HechizoAccio."
            );
            return;
        }

        PinturaRobada pintura = pinturaMirada;
        pinturaMirada = null;

        pintura.MostrarAuraAccio(false);

        pintura.AtraerHacia(
            puntoAbsorcion,
            velocidadAtraccion
        );

        Debug.Log("Accio lanzado: " + pintura.name);
    }

    private void OnDisable()
    {
        if (pinturaMirada != null)
            pinturaMirada.MostrarAuraAccio(false);

        pinturaMirada = null;
    }
}
