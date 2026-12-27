package app.luma.busqueda

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast

/** Una sola pantalla: qué es, y el botón para ir a Luma, donde se usa. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.principal)
        val luma = packageManager.getLaunchIntentForPackage(BusquedaService.LUMA)
        findViewById<TextView>(R.id.estado).setText(if (luma != null) R.string.listo else R.string.falta_luma)
        findViewById<Button>(R.id.abrir).run {
            visibility = if (luma != null) View.VISIBLE else View.GONE
            setOnClickListener { runCatching { startActivity(luma) }.onFailure { Toast.makeText(context, R.string.falta_luma, Toast.LENGTH_LONG).show() } }
        }
        findViewById<Button>(R.id.licencias).setOnClickListener {
            AlertDialog.Builder(this).setTitle(R.string.licencias).setMessage(assets.open("licencias.txt").bufferedReader().use { it.readText() })
                .setPositiveButton(android.R.string.ok, null).show()
        }
    }
}
