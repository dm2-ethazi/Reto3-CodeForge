using System;
using System.Collections;
using UnityEngine;
using UnityEngine.Networking;
using Newtonsoft.Json.Linq;

public class ApiAnuario : MonoBehaviour
{
    [Header("Configuracion de la API")]
    [SerializeField]
    private string urlBase =
        "https://anuario-api.tailcfa8c2.ts.net/api/v1";

    [SerializeField]
    private int tiempoEspera = 15;

    public IEnumerator ObtenerPersonaje(
        string id,
        Action<JObject> alCompletar,
        Action<string> alError)
    {
        if (string.IsNullOrWhiteSpace(id))
        {
            alError?.Invoke("El cuadro no tiene un ID de personaje.");
            yield break;
        }

        string url = urlBase.TrimEnd('/') +
                     "/characters/" +
                     UnityWebRequest.EscapeURL(id);

        using (UnityWebRequest request = UnityWebRequest.Get(url))
        {
            request.timeout = tiempoEspera;
            request.SetRequestHeader("Accept", "application/json");
            request.SetRequestHeader("Cache-Control", "no-cache");

            yield return request.SendWebRequest();

            if (request.result != UnityWebRequest.Result.Success)
            {
                alError?.Invoke(
                    "No se pudo consultar el personaje. " +
                    request.error +
                    " (HTTP " + request.responseCode + ")"
                );
                yield break;
            }

            try
            {
                JObject personaje = JObject.Parse(
                    request.downloadHandler.text
                );

                alCompletar?.Invoke(personaje);
            }
            catch (Exception e)
            {
                alError?.Invoke(
                    "La respuesta de la API no tiene el formato esperado: " +
                    e.Message
                );
            }
        }
    }

    public IEnumerator ObtenerListado(
        int pagina,
        int tamano,
        Action<JObject> alCompletar,
        Action<string> alError)
    {
        string url = urlBase.TrimEnd('/') +
                     "/characters?pagina=" + pagina +
                     "&tamano=" + tamano;

        using (UnityWebRequest request = UnityWebRequest.Get(url))
        {
            request.timeout = tiempoEspera;
            request.SetRequestHeader("Accept", "application/json");

            yield return request.SendWebRequest();

            if (request.result != UnityWebRequest.Result.Success)
            {
                alError?.Invoke(
                    "Error al cargar personajes: " + request.error
                );
                yield break;
            }

            try
            {
                JObject respuesta = JObject.Parse(
                    request.downloadHandler.text
                );

                alCompletar?.Invoke(respuesta);
            }
            catch (Exception e)
            {
                alError?.Invoke(
                    "Error leyendo el listado: " + e.Message
                );
            }
        }
    }
}
