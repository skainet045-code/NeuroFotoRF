package com.neurofotorf.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class OrtSessionProviderFallbackTest {
    @Test
    fun closesFailedSessionBeforeOpeningNextProvider() {
        val events = mutableListOf<String>()
        val xnnpack = FakeSession(OrtExecutionProvider.XNNPACK, events)
        var selectedProvider: OrtExecutionProvider? = null

        val selected = OrtSessionProviderFallback.open(
            providers = listOf(
                OrtExecutionProvider.NNAPI,
                OrtExecutionProvider.XNNPACK,
                OrtExecutionProvider.CPU
            ),
            openSession = { provider ->
                events += "open:$provider"
                if (provider == OrtExecutionProvider.XNNPACK) xnnpack
                else FakeSession(provider, events)
            },
            validateSession = { session ->
                events += "validate:${session.provider}"
                if (session.provider == OrtExecutionProvider.NNAPI) {
                    throw IllegalStateException("NNAPI smoke test failed")
                }
            },
            onSelected = { selectedProvider = it }
        )

        assertSame(xnnpack, selected)
        assertEquals(OrtExecutionProvider.XNNPACK, selectedProvider)
        assertEquals(
            listOf(
                "open:NNAPI",
                "validate:NNAPI",
                "close:NNAPI",
                "open:XNNPACK",
                "validate:XNNPACK"
            ),
            events
        )
        assertFalse(xnnpack.closed)
        selected.close()
        assertTrue(xnnpack.closed)
    }

    @Test
    fun continuesAfterProviderSessionCreationFails() {
        val events = mutableListOf<String>()
        val cpu = FakeSession(OrtExecutionProvider.CPU, events)

        val selected = OrtSessionProviderFallback.open(
            providers = listOf(OrtExecutionProvider.NNAPI, OrtExecutionProvider.XNNPACK, OrtExecutionProvider.CPU),
            openSession = { provider ->
                events += "open:$provider"
                if (provider != OrtExecutionProvider.CPU) {
                    throw IllegalStateException("$provider unavailable")
                }
                cpu
            },
            validateSession = { events += "validate:${it.provider}" }
        )

        assertSame(cpu, selected)
        assertEquals(
            listOf("open:NNAPI", "open:XNNPACK", "open:CPU", "validate:CPU"),
            events
        )
    }

    @Test
    fun closesEveryRejectedSessionWhenAllProvidersFail() {
        val events = mutableListOf<String>()

        val error = runCatching {
            OrtSessionProviderFallback.open(
                providers = listOf(OrtExecutionProvider.NNAPI, OrtExecutionProvider.XNNPACK, OrtExecutionProvider.CPU),
                openSession = { provider ->
                    events += "open:$provider"
                    FakeSession(provider, events)
                },
                validateSession = { session ->
                    events += "validate:${session.provider}"
                    throw IllegalStateException("${session.provider} failed")
                }
            )
        }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
        assertEquals(
            listOf(
                "open:NNAPI", "validate:NNAPI", "close:NNAPI",
                "open:XNNPACK", "validate:XNNPACK", "close:XNNPACK",
                "open:CPU", "validate:CPU", "close:CPU"
            ),
            events
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyProviderList() {
        OrtSessionProviderFallback.open<FakeSession>(
            providers = emptyList(),
            openSession = { error("No provider should be opened") },
            validateSession = {}
        )
    }

    private class FakeSession(
        val provider: OrtExecutionProvider,
        private val events: MutableList<String>
    ) : AutoCloseable {
        var closed: Boolean = false
            private set

        override fun close() {
            closed = true
            events += "close:$provider"
        }
    }
}