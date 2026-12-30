package pe.pisanucas.tikdoxer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import pe.pisanucas.tikdoxer.ui.App
import pe.pisanucas.tikdoxer.ui.Modelo
import pe.pisanucas.tikdoxer.ui.Tema

class MainActivity : ComponentActivity() {
    private val modelo: Modelo by viewModels { Modelo.Fabrica((application as TikDoxerApp).repositorio) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val oscuro = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(oscuro, oscuro)
        setContent { Tema { App(modelo) } }
    }
}
