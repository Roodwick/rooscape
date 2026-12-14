package core.api

/**
 * Rooscape: a game message goes to the chat box as one message, and the client wraps it at the box's edge
 * (RooscapeChatWrap, client patch 0063), as OSRS's chat box does.
 *
 * Upstream's [sendMessage] cut every message at 86 letters into separate messages, for a chat box that could not
 * wrap. With the client's wrap on top, a cut message broke twice: the nightly restart's line came out as
 * "...Your progress is saved." / "Back" / "in about 5 minutes.", one word stranded on a row of its own. Now only a
 * message too long for one game-message packet ([MAX] characters, PacketDispatch.sendMessage) is still cut, at
 * spaces, each part reopening the colour and style tags still open. (Upstream's cut, splitLines, is dialogue's: it
 * keeps four lines and joins the rest with <br>, so a message over about 340 letters lost its end.)
 *
 * Also Rooscape: the update countdown (platform.live.Update.countdown) sends no "Update in 3:00: ..." chat line;
 * the client's own "System update in" timer above the chat box says it (Toddwick, 2026-12-14).
 */
object RooscapeChatLines {
    /** The most characters, tags included, one game message carries (PacketDispatch.sendMessage cuts longer ones). */
    const val MAX = 254
    private val TAG = Regex("<(/?)([a-z]+)(=[^>]*)?>")
    /** Tags that stay on until closed, and so are opened again at the start of the next part. */
    private val PAIRED = setOf("col", "shad", "str", "u", "trans")

    @JvmStatic fun of(message: String): Array<String> {
        if (message.length <= MAX) return arrayOf(message)
        val parts = ArrayList<String>()
        var open = listOf<String>()
        val line = StringBuilder()
        var words = 0
        fun flush() {
            if (words == 0) return
            val text = line.toString()
            parts.add(text)
            open = stillOpen(text)
            line.setLength(0)
            open.forEach { line.append(it) }
            words = 0
        }
        open.forEach { line.append(it) }
        for (word in message.split(' ')) {
            var w = word
            if (words > 0 && line.length + 1 + w.length > MAX) flush()
            if (words > 0) line.append(' ')
            while (line.length + w.length > MAX) { // a word longer than a whole message: cut where it must be
                val room = MAX - line.length
                line.append(w, 0, room)
                words++
                w = w.substring(room)
                flush()
            }
            line.append(w)
            words++
        }
        flush()
        return parts.toTypedArray()
    }

    /** The paired tags opened and not closed by the end of [text], in order. */
    private fun stillOpen(text: String): List<String> {
        val open = ArrayList<Pair<String, String>>()
        for (m in TAG.findAll(text)) {
            val name = m.groupValues[2]
            if (name !in PAIRED) continue
            if (m.groupValues[1] == "/") open.indexOfLast { it.first == name }.takeIf { it >= 0 }?.let { open.removeAt(it) }
            else open.add(name to m.value)
        }
        return open.map { it.second }
    }
}
