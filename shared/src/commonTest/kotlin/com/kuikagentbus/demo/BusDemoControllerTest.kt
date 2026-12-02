package com.kuikagentbus.demo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BusDemoControllerTest {

    @Test
    fun startNotifiesAndStopClosesSession() {
        val seen = mutableListOf<BusDemoSession?>()
        val unsubscribe = BusDemoController.observe { seen += it }
        try {
            assertNull(seen.last())

            val session = BusDemoController.start { _, _ -> }
            assertNotNull(session)
            assertEquals(session, seen.last())
            assertTrue(BusDemoController.active)
            assertNotNull(BusDemoController.snapshotJson())

            BusDemoController.stop()
            assertNull(seen.last())
            assertTrue(!BusDemoController.active)
            assertNull(BusDemoController.snapshotJson())
            assertNull(session.homeJson())
        } finally {
            unsubscribe()
            BusDemoController.stop()
        }
    }

    @Test
    fun startReplacesPreviousSession() {
        try {
            val first = BusDemoController.start { _, _ -> }
            val second = BusDemoController.start { _, _ -> }

            assertNotNull(first)
            assertNotNull(second)
            assertNull(first.homeJson())
            assertNotNull(BusDemoController.snapshotJson())
        } finally {
            BusDemoController.stop()
        }
    }

    @Test
    fun sendCommandReportsWhetherDemoHandledIt() {
        try {
            var ack: com.kuikagentbus.protocol.BusCommandAck? = null
            assertTrue(!BusDemoController.sendCommand("{}") { ack = it })
            assertNull(ack)

            BusDemoController.start { _, _ -> }
            assertTrue(BusDemoController.sendCommand("{}") { ack = it })
            assertEquals(400, ack?.status)
        } finally {
            BusDemoController.stop()
        }
    }
}
