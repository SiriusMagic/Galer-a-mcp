package app.luma.gallery.data

import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * What may leave the app: the only door for the names of photos and albums, and for the text of a QR code, that go to
 * Arka. [Secrets] finds the codes, passwords, cards and accounts; here they become «•». A name is read with its album, so
 * «4821.jpg» inside «PIN banco» is still a code. The names cameras and phones give by themselves (dates and shot
 * numbers) stay whole.
 */
object Veil {
    /** [item] with the name and album that may leave. */
    fun of(item: Media): Media {
        if (seen.size > MAX) seen.clear()
        val (folder, name) = seen.getOrPut(item.folder to item.name) { folder(item.folder) to name(item.folder, item.name) }
        return if (folder == item.folder && name == item.name) item else item.copy(folder = folder, name = name)
    }
    fun all(items: List<Media>) = items.map(::of)

    fun folder(folder: String) = text(folder)
    /** Whether an album called [folder] goes out with something hidden: then it can't be named from outside either. */
    fun hides(folder: String) = folder(folder) != folder || DOT in folder

    fun text(text: String, floor: Secrets.Level = Secrets.Level.PLAIN): String = Secrets.hidden(text, floor)?.let { h -> dots(text) { h[it] } } ?: text

    private fun name(folder: String, name: String): String {
        if (named(folder)) return name.lastIndexOf('.').let { dot -> dots(name) { dot < 1 || it < dot } }              // everything inside «Contraseñas»
        val level = Secrets.level(folder)
        return if (level == Secrets.Level.PLAIN && MACHINE.matches(name)) name else text(name, level)
    }

    /**
     * What a QR code says. Many are keys by themselves (a Wi-Fi password, a second-factor seed, the link that opens a
     * session), and they don't look like one to [Secrets]: only what is surely not a key stays.
     */
    fun qr(text: String): String {
        val t = text.trim()
        return when (Qr.kind(t)) {
            QrKind.LINK -> {
                val from = t.indexOf("://") + 3
                val host = t.indexOfAny(charArrayOf('/', '?', '#', '\\'), from).let { if (it < 0) t.length else it }
                val start = t.lastIndexOf('@', host - 1).let { if (it < from) from else it + 1 }                      // user:password@
                val end = t.indexOfAny(charArrayOf('?', '#'), host).let { if (it < 0) t.length else it }
                val path = t.substring(host, end).split('/').joinToString("/") { p -> if (PLAIN.matches(p)) p else dots(p) }
                t.substring(0, from) + dots(t.substring(from, start)) + text(t.substring(start, host)) + path + dots(t.substring(end))
            }
            QrKind.WIFI -> "WIFI:S:" + text(Qr.wifiName(t).orEmpty()) + ";" + DOTS
            QrKind.PHONE, QrKind.EMAIL -> t.substringBefore('?').let(::text) + if ('?' in t) DOTS else ""
            else -> if (SCHEME.containsMatchIn(t)) t.substringBefore(':') + ":" + DOTS                                 // otpauth:, tg:, bitcoin:…
                else if (t.split(SPACE).any { w -> w.length >= 16 || w.any(Char::isDigit) && w.any(Char::isLetter) && w.length >= 6 }) DOTS   // a token
                else text(t, Secrets.Level.CODE)
        }
    }

    private const val DOT = '•'
    private const val DOTS = "••••"
    private const val MAX = 50_000
    private val seen = ConcurrentHashMap<Pair<String, String>, Pair<String, String>>()
    private inline fun dots(text: String, hidden: (Int) -> Boolean = { true }) =
        String(CharArray(text.length) { if (hidden(it) && !text[it].isWhitespace()) DOT else text[it] })
    private val PLAIN = Regex("[A-Za-z]{0,12}([-_.][A-Za-z]{1,12}){0,5}")
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]{1,30}:\\S")
    private val SPACE = Regex("\\s+")

    /**
     * «IMG_20240315_123456.jpg», «Screenshot_2024-03-15-12-34-56-123_com.app.jpg», «IMG-20240315-WA0012.jpg», «DSC01234.JPG»: the
     * whole name, with the words cameras write and nothing else, so «PIN 20240315.jpg» is not one of them.
     */
    private const val WORDS = "IMG|VID|PXL|MVIMG|PANO|BURST|SAVE|GIF|PORTRAIT|Screenshot|Screen_Recording|Screenrecorder|Screenrecord|Captura(?:[ _]de[ _]pantalla)?|" +
        "WhatsApp[ _](?:Image|Video)|signal|Collage|Escaneo|Luma|photo|foto|video"
    private const val DAY = "(?:19|20)\\d\\d[-_.]?(?:0[1-9]|1[0-2])[-_.]?(?:[0-2]\\d|3[01])"
    private const val TIME = "(?:[01]\\d|2[0-3])[-_.]?[0-5]\\d[-_.]?[0-5]\\d(?:[-_.]?\\d{3})?"
    private const val END = "(?:[ _.-](?:WA\\d{4}|BURST\\d{1,4}|COVER|MP|PORTRAIT|NIGHT|HDR|com[A-Za-z.]{1,60}|editada|GIF|recorte|movimiento|sin movimiento|·|Arka|\\d{1,2}))*(?: ?\\(\\d{1,3}\\))?\\.[A-Za-z0-9]{2,5}"
    private val MACHINE = Regex("(?:(?:(?:$WORDS)[ _-]?$DAY(?:[ _-]*(?:at |a las )?$TIME)?|$DAY[ _-]$TIME)|(?:IMG|DSC|DSCN|DSCF|GOPR|DJI|MVI|PICT)[_-]?\\d{4,5})$END", RegexOption.IGNORE_CASE)

    /** An album called «Contraseñas», «Claves del banco», «PIN»…: whatever a file inside is called may be the secret. */
    private fun named(folder: String) = Normalizer.normalize(folder, Normalizer.Form.NFD).replace(MARKS, "").lowercase().split(NOT_WORD)
        .any { w -> w in NAMES || STARTS.any(w::startsWith) }
    private val MARKS = Regex("\\p{M}+")
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val NAMES = setOf("clave", "claves", "pin", "pins", "pines", "nip", "nips", "pass", "passwd", "pwd", "senha", "senhas", "cvv", "token", "tokens")
    private val STARTS = listOf("contrasen", "password", "passcode", "passphrase", "credencial", "credential")

    /** For a person's eyes before saying yes: characters that show nothing, or turn the order of the text around, as «�». */
    fun plain(text: String): String = buildString(text.length) {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.getType(cp).toByte() in UNSEEN || cp in BLANKS) append('\uFFFD') else appendCodePoint(cp)
        }
    }
    private val UNSEEN = setOf(Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED,
        Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR)
    private val BLANKS = setOf(0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800)
}
