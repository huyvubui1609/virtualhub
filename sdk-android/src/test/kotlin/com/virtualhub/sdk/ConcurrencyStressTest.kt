package com.virtualhub.sdk

import com.virtualhub.sdk.api.ConnectionState
import com.virtualhub.sdk.api.PrintResult
import com.virtualhub.sdk.concurrency.PrintCommandActor
import com.virtualhub.sdk.transport.TransportClient
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.*

class ConcurrencyStressTest {

    private class MockTransport : TransportClient {
        val transmittedPackets = CopyOnWriteArrayList<ByteArray>()
        val totalBytesTransmitted = java.util.concurrent.atomic.AtomicLong(0)

        private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Connected("127.0.0.1", 9100))
        override val connectionState: StateFlow<ConnectionState> = _state

        override suspend fun connect() {}

        override suspend fun send(bytes: ByteArray) {
            // Simulate slight wire transmission delay to stress-test concurrent interleaving
            delay(1)
            val copy = bytes.copyOf()
            transmittedPackets.add(copy)
            totalBytesTransmitted.addAndGet(copy.size.toLong())
        }

        override suspend fun queryStatusByte(typeCode: Byte, timeoutMs: Long): Byte? = 0x12

        override fun close() {}
    }

    @Test
    fun test100ConcurrentPrintJobsDoNotInterleave() = runBlocking {
        val mockTransport = MockTransport()
        val actor = PrintCommandActor(mockTransport, this)

        val jobCount = 100
        val results = ConcurrentHashMap<Int, PrintResult>()

        val jobs = (1..jobCount).map { id ->
            async(Dispatchers.Default) {
                // Construct a distinct payload with rigid start/end delimiters
                val payload = "START_JOB_${id}:ThermalReceiptData_Content_${id}:END_JOB_${id}\n".toByteArray(Charsets.UTF_8)
                val res = actor.execute(payload)
                results[id] = res
            }
        }

        jobs.awaitAll()

        // 1. Verify all 100 jobs completed with Success
        assertEquals(jobCount, results.size)
        results.forEach { (id, res) ->
            assertTrue(res is PrintResult.Success, "Job $id should succeed, got $res")
        }

        // 2. Verify exactly 100 atomic packets were transmitted
        assertEquals(jobCount, mockTransport.transmittedPackets.size, "Should have received exactly 100 distinct packets")

        // 3. Verify zero packet interleaving: each packet must contain exactly one START and its corresponding END
        val seenJobs = mutableSetOf<Int>()
        for (packet in mockTransport.transmittedPackets) {
            val str = String(packet, Charsets.UTF_8)
            val startMatch = Regex("""START_JOB_(\d+)""").find(str)
            val endMatch = Regex("""END_JOB_(\d+)""").find(str)

            assertNotNull(startMatch, "Packet missing START delimiter: $str")
            assertNotNull(endMatch, "Packet missing END delimiter: $str")

            val startId = startMatch.groupValues[1].toInt()
            val endId = endMatch.groupValues[1].toInt()

            assertEquals(startId, endId, "Packet delimiters mismatch! Interleaving detected: $str")
            assertTrue(seenJobs.add(startId), "Duplicate job packet detected: $startId")

            // Ensure no foreign jobs were mixed into this packet
            assertEquals(1, Regex("""START_JOB_""").findAll(str).count(), "Multiple START tags in single packet: $str")
            assertEquals(1, Regex("""END_JOB_""").findAll(str).count(), "Multiple END tags in single packet: $str")
        }

        assertEquals(jobCount, seenJobs.size, "All 100 unique jobs must be safely transmitted")
        actor.close()
    }
}
