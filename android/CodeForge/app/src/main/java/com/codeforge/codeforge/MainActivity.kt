package com.codeforge.codeforge

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.fragment.NavHostFragment

/** Actividad que aloja la navegación y ajusta el contenido a las barras del sistema y al teclado. */
class MainActivity : AppCompatActivity() {
    /**
     * Configura los márgenes del sistema y el destino inicial según la sesión, respetando la navegación
     * restaurada.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { view, insets ->
            val bars =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
                )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        if (savedInstanceState == null) {
            val host = supportFragmentManager.findFragmentById(R.id.nav_host) as NavHostFragment
            val graph = host.navController.navInflater.inflate(R.navigation.nav_graph)
            graph.setStartDestination(
                if ((application as AnuarioApplication).session.hasSession) R.id.yearbookFragment
                else R.id.loginFragment
            )
            host.navController.graph = graph
        }
    }
}
