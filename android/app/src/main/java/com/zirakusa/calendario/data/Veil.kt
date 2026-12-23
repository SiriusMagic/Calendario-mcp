package com.zirakusa.calendario.data

import java.text.Normalizer

/**
 * What may leave the app: the only door for the texts of the events that go to Arka or Inicio. [Secrets] finds the codes,
 * passwords, cards and accounts; here they become «•». An event is read whole (title, place and notes together), so «PIN
 * banco» as the title and «4821» as the notes is still a code; and under a title or a heading like «Contraseñas» short
 * lines are hidden too, because a password can look like any word.
 */
class Veil {
    /** Something of what was shown was hidden. */
    var hid = false; private set

    /** An event as it may leave, and whether something of it was [hidden]. */
    class Seen(val event: Event, val hidden: Boolean)

    fun text(text: String): String = Secrets.hidden(text).let { h ->
        if (h == null) text else { hid = true; String(CharArray(text.length) { if (h[it] && !text[it].isWhitespace()) '•' else text[it] }) }
    }
    fun event(e: Event): Event = out(of(e))
    /** [s] goes out: what it hid counts. */
    fun out(s: Seen): Event = s.event.also { if (s.hidden) hid = true }

    companion object {
        fun of(e: Event): Seen {
            val whole = e.title + "\n" + e.location + "\n" + e.notes
            val hidden = Secrets.hidden(whole) ?: BooleanArray(whole.length)
            named(whole, names(e.title), hidden)
            if (hidden.none { it }) return Seen(e, false)
            val out = String(CharArray(whole.length) { if (hidden[it] && !whole[it].isWhitespace()) '•' else whole[it] })
            val place = e.title.length + 1; val notes = place + e.location.length + 1
            return Seen(e.copy(title = out.substring(0, e.title.length), location = out.substring(place, notes - 1), notes = out.substring(notes)), true)
        }

        /** Lines under a name like «Contraseñas»: what follows «:», «=», a tab or a bar, or the whole of a short line. */
        private fun named(text: String, all: Boolean, hidden: BooleanArray) {
            var start = text.indexOf('\n') + 1                                                       // past the title
            var heading = false
            while (start <= text.lastIndex) {
                val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
                val body = text.substring(start, end)
                val cut = SPLIT.find(body)?.let { it.range.last + 1 }
                val words = body.split(' ', '\t').count { w -> w.any { it.isLetterOrDigit() } }
                when {
                    words == 0 && body.isBlank() -> heading = false
                    cut == null && words <= 4 && names(body) -> heading = true
                    !all && !heading -> Unit
                    cut != null -> for (i in start + cut until end) hidden[i] = true
                    words <= 3 -> for (i in start until end) hidden[i] = true
                }
                start = end + 1
            }
        }
        private val SPLIT = Regex("[:=|\\t]| [-–—] ")

        /** «Contraseñas», «Claves del banco», «PIN»: what comes under it is a secret. */
        private fun names(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase().split(WORD)
            .any { w -> w in NAMES || STARTS.any(w::startsWith) }
        private val MARKS = Regex("\\p{M}+")
        private val WORD = Regex("[^\\p{L}\\p{N}]+")
        private val NAMES = setOf("clave", "claves", "pin", "pins", "pines", "nip", "nips", "pass", "passwd", "pwd", "senha", "senhas", "cvv", "token", "tokens")
        private val STARTS = listOf("contrasen", "password", "passcode", "passphrase", "credencial", "credential")

        /** For a person's eyes before saying yes: characters that show nothing, or turn the order of the text around, as «�». */
        fun plain(text: String): String = buildString(text.length) {
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                i += Character.charCount(cp)
                if (cp != '\n'.code && cp != '\t'.code && (Character.getType(cp).toByte() in UNSEEN || cp in BLANKS)) append('\uFFFD') else appendCodePoint(cp)
            }
        }
        private val UNSEEN = setOf(Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED,
            Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR)
        private val BLANKS = setOf(0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800)

        /** A web or mail address in the event: something the person may tap later, so an AI never adds it without them. */
        fun links(e: Event): Boolean = listOf(e.title, e.location, e.notes).any { t ->
            LINK.containsMatchIn(Normalizer.normalize(t, Normalizer.Form.NFKC).filterNot { Character.getType(it).toByte() == Character.FORMAT })
        }
        /** «https:», «geo:»…, «algo@algo», «sitio.com/…»: with or without its «https://», also with letters of other alphabets. */
        private val LINK = Regex("\\b[a-z][a-z0-9+.-]{1,20}:/|\\b(mailto|tel|sms|smsto|geo|intent|market|data|javascript|whatsapp|tg):|\\S@\\S|\\bwww\\.|" +
            "[\\p{L}\\p{N}][.。](?!(?:pdf|jpg|png|docx?|xlsx?|txt|mp3|ics)\\b)\\p{L}{2,}(?=$|[^\\p{L}\\p{N}])|\\b\\d{1,3}(\\.\\d{1,3}){3}\\b", RegexOption.IGNORE_CASE)
    }
}
