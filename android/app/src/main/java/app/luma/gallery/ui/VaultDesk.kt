package app.luma.gallery.ui

import app.luma.gallery.R
import app.luma.gallery.data.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What the vault shows instead of its photos. */
sealed interface VaultStep {
    /** The rescue code: the [first] time, the vault does not exist until the person writes its end. */
    data class Code(val code: String, val first: Boolean) : VaultStep
    /** The phone lost the key: the code is asked. */
    data class Rescue(val wrong: Boolean = false) : VaultStep
}

/** Opens and closes the vault, step by step. [ask] runs its argument after the phone's lock is confirmed; [say] shows a message. */
class VaultDesk(private val vault: Vault, private val state: GalleryState, private val scope: CoroutineScope,
    private val ask: (() -> Unit) -> Unit, private val say: (Int, Int?) -> Unit) {
    private var next: (() -> Unit)? = null
    /** Luma left the front after the last confirmation: what was opening stays closed. */
    private var gone = false

    /** [then] runs once it is open (hiding for the first time). */
    fun open(then: (() -> Unit)? = null) {
        next = then
        ask { gone = false; scope.launch {
            when (vault.unlock()) {
                Vault.Door.OPEN -> enter()
                Vault.Door.NEW -> vault.newCode()?.let { state.showVaultStep(VaultStep.Code(it, first = true)) } ?: say(R.string.vault_no_key, null)
                Vault.Door.ASK_AGAIN -> say(R.string.vault_use_pin, null)
                Vault.Door.NEEDS_CODE -> state.showVaultStep(VaultStep.Rescue())
            }
        } }
    }

    /** «Ya lo anoté». */
    fun written() { gone = false; scope.launch { if (vault.start()) enter() else say(R.string.vault_no_key, null) } }

    /** The phone's lock again: the new key can only be made right after it. */
    fun rescue(code: String) = ask { gone = false; scope.launch {
        when (vault.rescue(code)) {
            null -> state.showVaultStep(VaultStep.Rescue(wrong = true))
            true -> enter()
            false -> say(R.string.vault_no_key, null)
        }
    } }

    fun showCode() { vault.code()?.let { state.showVaultStep(VaultStep.Code(it, first = false)) } }

    /** Luma is no longer in front. Someone writing the code down elsewhere finds it as they left it: nothing is open yet. */
    fun left() {
        gone = true
        val step = state.vaultStep
        if (step is VaultStep.Rescue || step is VaultStep.Code && step.first) return
        vault.lock(); state.lockVault()
    }

    private suspend fun enter() {
        if (gone) { vault.lock(); state.lockVault(); return }
        state.unlockVault()
        state.showHidden(vault.list())
        next?.invoke(); next = null
        val left = vault.upgrade() // hidden before Luma 1.4
        if (left > 0) say(R.string.vault_left, left)
        state.showHidden(vault.list())
    }
}
