using UnityEngine;
[RequireComponent(typeof(Light))]
public class LuzFuego : MonoBehaviour
{
    public float intensidad = 2.5f, variacion = 0.65f, velocidad = 8f;
    public float radio = 5f;
    Light luz;
    float semilla;
    void Awake() { luz = GetComponent<Light>(); semilla = Random.Range(0f, 100f); }
    void Update() {
        float n = Mathf.PerlinNoise(semilla, Time.time * velocidad);
        luz.intensity = Mathf.Max(0, intensidad + (n * 2 - 1) * variacion);
        luz.range = radio + (n - .5f) * .5f;
    }
}
