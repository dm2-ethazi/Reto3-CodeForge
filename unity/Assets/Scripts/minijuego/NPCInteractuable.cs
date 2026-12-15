using UnityEngine;

public class NPCInteractuable : MonoBehaviour
{
    [Header("Datos del NPC")]
    public string nombreNPC;

    [TextArea(2, 5)]
    public string[] dialogos;
}
