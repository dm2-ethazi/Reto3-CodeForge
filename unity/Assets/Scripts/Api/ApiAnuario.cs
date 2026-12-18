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

    // Busca personajes por nombre y devuelve el listado.
    public IEnumerator BuscarPersonaje(
        string nombre,
        Action<JObject> alCompletar,
        Action<string> alError)
    {
        if (string.IsNullOrWhiteSpace(nombre))
        {
            alError?.Invoke("No se ha indicado el nombre del personaje.");
            yield break;
        }

        string url = urlBase.TrimEnd('/') +
                     "/characters?q=" +
                     UnityWebRequest.EscapeURL(nombre.Trim());

        using (UnityWebRequest request = UnityWebRequest.Get(url))
        {
            request.timeout = tiempoEspera;
            request.SetRequestHeader("Accept", "application/json");
            request.SetRequestHeader("Cache-Control", "no-cache");

            yield return request.SendWebRequest();

            if (request.result != UnityWebRequest.Result.Success)
            {
                alError?.Invoke(
                    "Error buscando el personaje: " +
                    request.error +
                    " (HTTP " + request.responseCode + ")"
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
                    "Error leyendo los resultados de búsqueda: " +
                    e.Message
                );
            }
        }
    }

    // Obtiene la ficha completa mediante el UUID.
    public IEnumerator ObtenerPersonaje(
        string id,
        Action<JObject> alCompletar,
        Action<string> alError)
    {
        if (string.IsNullOrWhiteSpace(id))
        {
            alError?.Invoke("No se ha indicado el ID del personaje.");
            yield break;
        }

        string url = urlBase.TrimEnd('/') +
                     "/characters/" +
                     UnityWebRequest.EscapeURL(id);

        using (UnityWebRequest request = UnityWebRequest.Get(url))
        {
            request.timeout = tiempoEspera;
            request.SetRequestHeader("Accept", "application/json");

            yield return request.SendWebRequest();

            if (request.result != UnityWebRequest.Result.Success)
            {
                alError?.Invoke(
                    "No se pudo consultar el personaje: " +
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
                    "Error leyendo la ficha del personaje: " +
                    e.Message
                );
            }
        }
    }

    // Descarga la imagen original del personaje.
    public IEnumerator ObtenerImagen(
        string rutaImagen,
        Action<Texture2D> alCompletar,
        Action<string> alError)
    {
        if (string.IsNullOrWhiteSpace(rutaImagen))
        {
            alError?.Invoke("El personaje no tiene imagen.");
            yield break;
        }

        string url;

        if (rutaImagen.StartsWith("http://") ||
            rutaImagen.StartsWith("https://"))
        {
            url = rutaImagen;
        }
        else
        {
            url = urlBase.TrimEnd('/') + "/" +
                  rutaImagen.TrimStart('/');
        }

        using (UnityWebRequest request = UnityWebRequestTexture.GetTexture(url))
        {
            request.timeout = tiempoEspera;

            yield return request.SendWebRequest();

            if (request.result != UnityWebRequest.Result.Success)
            {
                alError?.Invoke(
                    "No se pudo descargar la imagen: " +
                    request.error
                );
                yield break;
            }

            Texture2D textura =
                DownloadHandlerTexture.GetContent(request);

            alCompletar?.Invoke(textura);
        }
    }
}
