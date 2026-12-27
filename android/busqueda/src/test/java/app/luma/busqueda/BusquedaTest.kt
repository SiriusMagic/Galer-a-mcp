package app.luma.busqueda

import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.IBinder
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder

/** El complemento con el motor y el modelo de verdad: a quién responde, qué da y qué pide. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es")
class BusquedaTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun instala(uid: Int, paquete: String, firma: String) {
        val pm = shadowOf(context.packageManager)
        pm.installPackage(PackageInfo().apply {
            packageName = paquete
            applicationInfo = android.content.pm.ApplicationInfo().also { it.packageName = paquete; it.uid = uid }
            @Suppress("DEPRECATION") signatures = arrayOf(Signature(firma))
        })
        pm.setPackagesForUid(uid, paquete)
    }
    private fun servicio(): IBusqueda {
        val b: IBinder = Robolectric.buildService(BusquedaService::class.java).create().get().onBind(Intent())
        return IBusqueda.Stub.asInterface(b)
    }

    @Test fun soloRespondeALumaConLaMismaFirma() {
        instala(android.os.Process.myUid(), context.packageName, "aa")
        instala(20001, "app.luma.gallery", "aa")
        instala(20002, "app.otra", "aa")
        assertTrue(BusquedaService.deLuma(context, 20001))
        assertFalse(BusquedaService.deLuma(context, 20002))
        assertFalse(BusquedaService.deLuma(context, 29999))
        val s = servicio()
        ShadowBinder.setCallingUid(20002)
        assertThrows(SecurityException::class.java) { s.modelo() }
        assertThrows(SecurityException::class.java) { s.texto("perro") }
        assertThrows(SecurityException::class.java) { s.foto(IntArray(Motor.LADO * Motor.LADO)) }
        ShadowBinder.reset()
    }

    @Test fun unaLumaConOtraFirmaNoEntra() {
        instala(android.os.Process.myUid(), context.packageName, "aa")
        instala(20001, "app.luma.gallery", "bb")
        assertFalse(BusquedaService.deLuma(context, 20001))
    }

    @Test fun daNumerosYVuelveAAbrirTrasSoltar() {
        val v = Motor.texto(context, "un perro en la playa", uno = true)
        assertEquals(768, v!!.size)
        val p = Motor.foto(context, IntArray(Motor.LADO * Motor.LADO) { -1 }, uno = true)
        assertEquals(768, p!!.size)
        assertNull(Motor.foto(context, IntArray(5), uno = false))
        Motor.suelta(); Motor.suelta()
        assertArrayEquals(v, Motor.texto(context, "un perro en la playa", uno = false))
        Motor.suelta()
    }

    @Test fun noPideNingunPermiso() {
        @Suppress("DEPRECATION")
        val p = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        assertTrue(p.requestedPermissions.isNullOrEmpty())
    }

    @Test fun laPantallaDiceSiFaltaLuma() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertEquals("Este complemento necesita Galería. Instálala desde la Tienda.", a.findViewById<TextView>(R.id.estado).text)
        assertEquals(View.GONE, a.findViewById<Button>(R.id.abrir).visibility)
        a.findViewById<Button>(R.id.licencias).performClick()
        assertNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog())
    }
}
