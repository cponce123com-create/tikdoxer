package pe.pisanucas.tikdoxer

import android.app.Application
import pe.pisanucas.tikdoxer.datos.Base
import pe.pisanucas.tikdoxer.datos.Repositorio
import pe.pisanucas.tikdoxer.datos.RevisionDiaria
import pe.pisanucas.tikdoxer.datos.TikTokWeb
import pe.pisanucas.tikdoxer.directo.ServicioRegistro

class TikDoxerApp : Application() {
    val repositorio by lazy { Repositorio(this, Base.abre(this).tablas(), TikTokWeb()) }
    override fun onCreate() { super.onCreate(); ServicioRegistro.canal(this); RevisionDiaria.programa(this) }
}
