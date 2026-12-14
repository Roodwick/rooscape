package tests

import MockSession
import TestUtils
import core.api.RooscapeChatLines
import core.api.sendMessage
import core.game.system.SystemManager
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.Update

/**
 * Rooscape: a game message goes to the chat box whole (the client wraps it), and the update countdown sends no chat
 * line (the "System update in" timer says it). See core.api.RooscapeChatLines.
 */
class RooscapeChatLinesTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val nightly = "<col=ff0000>Update in 3:00: nightly maintenance: backup and updates. Your progress is saved. Back in about 5 minutes.</col>"

    private fun messages(s: MockSession) = s.getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) }

    @Test fun aMessageThatFitsOnePacketIsNotCut() {
        assertEquals(listOf("You bury the bones."), RooscapeChatLines.of("You bury the bones.").toList())
        assertEquals(listOf(nightly), RooscapeChatLines.of(nightly).toList(), "the line that broke into three rows")
        val longest = "y".repeat(RooscapeChatLines.MAX)
        assertEquals(listOf(longest), RooscapeChatLines.of(longest).toList())
    }

    @Test fun aMessageTooLongForOnePacketIsStillCutIntoMessagesThatFit() {
        val words = (1..80).joinToString(" ") { "word$it" }
        val lines = RooscapeChatLines.of(words)
        assertTrue(lines.size > 1)
        assertTrue(lines.all { it.length <= RooscapeChatLines.MAX }, lines.map { it.length }.toString())
        assertEquals(words, lines.joinToString(" "), "nothing lost, no <br>")
        assertEquals(listOf("<col=ff0000>" + words + "</col>"), listOf(RooscapeChatLines.of("<col=ff0000>" + words + "</col>").let { parts ->
            assertTrue(parts.drop(1).all { it.startsWith("<col=ff0000>") }, "each part keeps the colour: ${parts.toList()}")
            assertTrue(parts.all { it.length <= RooscapeChatLines.MAX })
            parts.mapIndexed { i, s -> if (i == 0) s else s.removePrefix("<col=ff0000>") }.joinToString(" ")
        }))
        val word = "z".repeat(600)
        val cut = RooscapeChatLines.of(word)
        assertTrue(cut.all { it.length <= RooscapeChatLines.MAX } && cut.joinToString("") == word, cut.map { it.length }.toString())
    }

    @Test fun sendMessageSendsALongLineAsOneMessage() {
        TestUtils.getMockPlayer("chatlines-one").use { p ->
            val s = p.details.session as MockSession
            PacketWriteQueue.flush(); s.receivedPackets.clear()
            sendMessage(p, nightly)
            PacketWriteQueue.flush()
            val sent = messages(s)
            assertEquals(1, sent.size, sent.toString())
            assertTrue(sent[0].contains("Back in about 5 minutes."))
        }
    }

    @Test fun theUpdateCountdownSendsNoChatLine() {
        TestUtils.getMockPlayer("chatlines-update").use { p ->
            val s = p.details.session as MockSession
            try {
                PacketWriteQueue.flush(); s.receivedPackets.clear()
                assertEquals(180, Update.countdown(180, "nightly maintenance"))
                assertTrue(SystemManager.isUpdating(), "the timer still runs")
                PacketWriteQueue.flush()
                assertTrue(messages(s).none { it.contains("Update in") || it.contains("nightly maintenance") }, messages(s).toString())
            } finally {
                try { SystemManager.getUpdater().cancel() } catch (_: IllegalThreadStateException) {}
            }
        }
    }
}
