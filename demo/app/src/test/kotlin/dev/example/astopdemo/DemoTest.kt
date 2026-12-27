package dev.example.astopdemo

import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.FreezeMode
import com.zeaolv.astop.sdk.SetupState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoTest {
    @Test
    fun updateEditableApp() = runBlocking {
        val client = FakeCoreClient(FakeScenario.Ready)
        assertEquals(SetupState.READY, client.setup.state.value)
        assertTrue(client.status.overview.first().totalApps > 0)

        val key = loadPage(client).items.first { !it.critical }.key
        val current = client.apps.get(key).config.mode
        val next = if (current == FreezeMode.EXEMPT) FreezeMode.FREEZE else FreezeMode.EXEMPT
        saveMode(client, key, next)
        assertEquals(next, client.apps.get(key).config.mode)
    }

    @Test
    fun loadNextPage() = runBlocking {
        val client = FakeCoreClient(FakeScenario.ManyApps(111))
        val first = loadPage(client)
        val second = loadPage(client, requireNotNull(first.nextCursor))
        assertEquals(50, first.items.size)
        assertTrue(second.items.isNotEmpty())
        val keys = first.items.map { it.key }.toSet()
        assertTrue(second.items.none { it.key in keys })
    }

    @Test
    fun simulateSetupAndLicenseStates() {
        assertEquals(SetupState.NO_ROOT, FakeCoreClient(FakeScenario.NoRoot).setup.state.value)
        assertEquals(SetupState.DEGRADED, FakeCoreClient(FakeScenario.Degraded).setup.state.value)
        assertFalse(FakeCoreClient(FakeScenario.Unlicensed).license.state.value.authorized)
    }
}
