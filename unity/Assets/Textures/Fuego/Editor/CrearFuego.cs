using UnityEngine;
using UnityEditor;
using UnityEngine.Rendering;

public static class CrearFuego
{
    const string Ruta = "Assets/Fuego/";
    [MenuItem("Herramientas/Fuego/Crear prefab de fuego")]
    public static void Crear()
    {
        var tex = new Texture2D(128,128,TextureFormat.RGBA32,false);
        for(int y=0;y<128;y++) for(int x=0;x<128;x++) {
            float u=(x-63.5f)/63.5f, v=(y-63.5f)/63.5f;
            float r=Mathf.Sqrt(u*u+v*v);
            float a=Mathf.Pow(Mathf.Clamp01(1-r),1.7f);
            tex.SetPixel(x,y,new Color(1,1,1,a));
        }
        tex.Apply();
        System.IO.File.WriteAllBytes(Ruta+"Particula.png",tex.EncodeToPNG());
        Object.DestroyImmediate(tex);
        AssetDatabase.ImportAsset(Ruta+"Particula.png");
        var texture=AssetDatabase.LoadAssetAtPath<Texture2D>(Ruta+"Particula.png");
        bool urp=GraphicsSettings.currentRenderPipeline != null;
        var shader=Shader.Find(urp ? "Universal Render Pipeline/Particles/Unlit" : "Particles/Standard Unlit");
        if(shader==null) { Debug.LogError("Shader de partículas no disponible. Este generador admite Built-in y URP."); return; }
        var mat=AssetDatabase.LoadAssetAtPath<Material>(Ruta+"Fuego.mat");
        if(mat==null){mat=new Material(shader);AssetDatabase.CreateAsset(mat,Ruta+"Fuego.mat");}
        mat.shader=shader;
        mat.SetTexture(urp?"_BaseMap":"_MainTex",texture);
        if(urp){mat.SetFloat("_Surface",1);mat.SetFloat("_Blend",0);mat.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");}
        else {mat.SetFloat("_Mode",2);mat.EnableKeyword("_ALPHABLEND_ON");}
        mat.SetInt("_SrcBlend",(int)BlendMode.SrcAlpha);mat.SetInt("_DstBlend",(int)BlendMode.OneMinusSrcAlpha);mat.SetInt("_ZWrite",0);
        mat.SetOverrideTag("RenderType","Transparent");mat.renderQueue=3000;EditorUtility.SetDirty(mat);
        var root=new GameObject("Fuego_Iluminado");
        Part(root,mat,"Llamas",65,.35f,.8f,.55f,1.5f,.22f,new Color(1,.85f,.22f,1),new Color(1,.12f,.01f,.8f),false);
        Part(root,mat,"Nucleo",35,.2f,.45f,.35f,.9f,.12f,new Color(1,1,.65f,1),new Color(1,.48f,.02f,.8f),false);
        Part(root,mat,"Humo",13,1.2f,2.1f,.45f,.8f,.18f,new Color(.24f,.22f,.2f,.35f),new Color(.12f,.12f,.12f,.22f),false);
        Part(root,mat,"Brasas",18,.7f,1.7f,.025f,2.1f,.23f,new Color(1,.9f,.3f,1),new Color(1,.2f,.01f,1),true);
        var go=new GameObject("Luz calida");go.transform.SetParent(root.transform,false);go.transform.localPosition=new Vector3(0,.55f,0);
        var light=go.AddComponent<Light>();light.type=LightType.Point;light.color=new Color(1,.43f,.12f);light.intensity=2.5f;light.range=5;light.shadows=LightShadows.Soft;go.AddComponent<LuzFuego>();
        var prefab=PrefabUtility.SaveAsPrefabAsset(root,Ruta+"Fuego_Iluminado.prefab");Object.DestroyImmediate(root);AssetDatabase.SaveAssets();Selection.activeObject=prefab;EditorGUIUtility.PingObject(prefab);
    }
    static void Part(GameObject root,Material mat,string name,float rate,float lifeMin,float lifeMax,float size,float speed,float radius,Color start,Color end,bool spark)
    {
        var go=new GameObject(name);go.transform.SetParent(root.transform,false);go.transform.localRotation=Quaternion.Euler(-90,0,0);
        var p=go.AddComponent<ParticleSystem>();p.Stop(true,ParticleSystemStopBehavior.StopEmittingAndClear);
        var m=p.main;m.loop=true;m.duration=5;m.startLifetime=new ParticleSystem.MinMaxCurve(lifeMin,lifeMax);m.startSpeed=new ParticleSystem.MinMaxCurve(speed*.6f,speed*1.3f);m.startSize=new ParticleSystem.MinMaxCurve(size*.65f,size*1.35f);m.startColor=Color.white;m.simulationSpace=ParticleSystemSimulationSpace.World;m.maxParticles=500;m.playOnAwake=true;m.startRotation=new ParticleSystem.MinMaxCurve(-.5f,.5f);
        var em=p.emission;em.rateOverTime=rate;
        var sh=p.shape;sh.shapeType=ParticleSystemShapeType.Cone;sh.angle=spark?22:10;sh.radius=radius;
        var col=p.colorOverLifetime;col.enabled=true;var g=new Gradient();g.SetKeys(new[]{new GradientColorKey(start,0),new GradientColorKey(end,.65f),new GradientColorKey(end,1)},new[]{new GradientAlphaKey(0,0),new GradientAlphaKey(start.a,.12f),new GradientAlphaKey(end.a,.55f),new GradientAlphaKey(0,1)});col.color=g;
        var sz=p.sizeOverLifetime;sz.enabled=true;sz.size=new ParticleSystem.MinMaxCurve(1,new AnimationCurve(new Keyframe(0,.4f),new Keyframe(.3f,1),new Keyframe(1,name=="Humo"?2f:.1f)));
        var noise=p.noise;noise.enabled=true;noise.strength=spark?.35f:.2f;noise.frequency=.7f;noise.scrollSpeed=.5f;
        var rend=p.GetComponent<ParticleSystemRenderer>();rend.sharedMaterial=mat;rend.renderMode=ParticleSystemRenderMode.Billboard;rend.sortMode=ParticleSystemSortMode.Distance;
    }
}
