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

        // RaycastAll permite encontrar pergaminos aunque haya
        // paredes u otros objetos delante.
        RaycastHit[] impactos = Physics.RaycastAll(
            rayo,
            distanciaMaxima,
            Physics.DefaultRaycastLayers,
            QueryTriggerInteraction.Collide
        );

        System.Array.Sort(
            impactos,
            (a, b) => a.distance.CompareTo(b.distance)
        );

        foreach (RaycastHit impacto in impactos)
        {
            PinturaRobada pintura =
                impacto.collider.GetComponentInParent<PinturaRobada>();

            if (pintura == null)
                continue;

            if (pintura.EstaSiendoAtraida())
                continue;

            nuevaPintura = pintura;
            break;
        }

        // Si seguimos mirando el mismo pergamino, no hacemos nada.
        if (pinturaMirada == nuevaPintura)
            return;

        // Apagar el aura del pergamino anterior.
        if (pinturaMirada != null)
            pinturaMirada.MostrarAuraAccio(false);

        pinturaMirada = nuevaPintura;

        // Activar el aura del nuevo pergamino.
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
