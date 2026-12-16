package tests

import MockSession
import TestUtils
import core.api.sendMessage
import core.game.system.SystemManager
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.Update

/**
 * Rooscape: the update countdown sends no chat line (the "System update in" timer says it; platform.live.Update). A game
 * message reaching the chat box whole is upstream's now (core.api.ChatLines, from Rooscape); kept here as a guard.
 */
class RooscapeChatLinesTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val nightly = "<col=ff0000>Update in 3:00: nightly maintenance: backup and updates. Your progress is saved. Back in about 5 minutes.</col>"

    private fun messages(s: MockSession) = s.getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) }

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
