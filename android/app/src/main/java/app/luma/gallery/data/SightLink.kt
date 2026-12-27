package app.luma.gallery.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import app.luma.busqueda.IBusqueda
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The add-on «Búsqueda de Galería» (`android/busqueda`), over Android IPC. It is only shown photos when it is signed with Luma's own key.
 * A minute without use and it is let go, with the memory its model takes.
 */
class SightLink(private val app: Context) : SightModel {
    private class Bound(val connection: ServiceConnection, val remote: CompletableDeferred<IBusqueda?>)
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var bound: Bound? = null
    private var rest: Job? = null
    private var using = 0

    private suspend fun remote(): IBusqueda? {
        bound?.let { return it.remote.await() }
        if (!installed(app)) return null
        val answer = CompletableDeferred<IBusqueda?>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) { answer.complete(IBusqueda.Stub.asInterface(binder)) }
            override fun onServiceDisconnected(name: ComponentName) { lost(this) }
            override fun onBindingDied(name: ComponentName) { lost(this) }
            override fun onNullBinding(name: ComponentName) { answer.complete(null) }
        }
        val ok = runCatching { app.bindService(Intent().setClassName(ADDON, "$ADDON.BusquedaService"), connection, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        bound = Bound(connection, answer)
        val remote = try { if (ok) withTimeoutOrNull(WAIT_MS) { answer.await() } else null } finally { if (!answer.isCompleted) drop() }
        if (remote == null) drop()
        return remote
    }

    private fun lost(connection: ServiceConnection) {
        scope.launch { lock.withLock { if (bound?.connection === connection) drop() } }
    }
    private fun drop() { bound?.let { runCatching { app.unbindService(it.connection) } }; bound = null }

    private suspend fun <T> call(ask: (IBusqueda) -> T?): T? {
        lock.withLock { rest?.cancel(); using++ }
        try {
            val remote = lock.withLock { remote() } ?: return null
            // The add-on may be updated or closed by Android halfway: that is «no answer», never a crash.
            return withContext(Dispatchers.IO) { runCatching { ask(remote) } }
                .onFailure { lock.withLock { drop() } }.getOrNull()
        } finally {
            // Not suspending: it also runs when the caller was cancelled.
            scope.launch { lock.withLock { if (--using == 0) { rest?.cancel(); rest = scope.launch { delay(REST_MS); lock.withLock { if (using == 0) drop() } } } } }
        }
    }

    override suspend fun version(): Int? = call { it.modelo() }
    override suspend fun photo(pixels: IntArray): ByteArray? = call { it.foto(pixels) }
    override suspend fun text(phrase: String): ByteArray? = call { it.texto(phrase) }

    companion object {
        const val ADDON = "app.luma.busqueda"
        private const val WAIT_MS = 10_000L
        private const val REST_MS = 60_000L

        /** Installed, and signed like Luma. */
        fun installed(context: Context): Boolean = context.packageManager.checkSignatures(context.packageName, ADDON) == PackageManager.SIGNATURE_MATCH
    }
}
