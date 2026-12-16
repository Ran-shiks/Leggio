package app.leggio.data

import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Role
import app.leggio.core.service.BootstrapService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BootstrapTest {
    private val m = DataModule(context, databaseName = null)

    @After
    fun tearDown() = m.database.close()

    private fun service() = BootstrapService(m.profiles, m.devices, m.settings, m.colorLabels, m.clock)

    @Test
    fun firstLaunchSeedsOwnerDeviceSettingsAndColours() {
        service().start()
        val owner = m.profiles.list().single()
        assertEquals(Role.OWNER, owner.role)
        assertTrue(owner.canDownload && owner.canUpload)
        val dev = m.devices.list().single()
        assertEquals(owner.id, dev.profileId)
        assertEquals(DeviceStatus.APPROVED, dev.status)
        assertEquals("8080", m.settings.get("server.port"))
        assertEquals("300", m.settings.get("server.max_upload_mb"))
        for (c in 1..5) assertTrue("colour $c", !m.colorLabels.get(owner.id, c).isNullOrBlank())
        assertEquals(null, m.colorLabels.get(owner.id, 6))
    }

    @Test
    fun startIsIdempotentAndKeepsUserChanges() {
        service().start()
        val owner = m.profiles.list().single()
        m.settings.put("server.port", "9090")
        m.colorLabels.put(owner.id, 1, "Custom")
        service().start()
        service().start()
        assertEquals(1, m.profiles.list().size)
        assertEquals(1, m.devices.list().size)
        assertEquals("9090", m.settings.get("server.port"))
        assertEquals("Custom", m.colorLabels.get(owner.id, 1))
        assertEquals(owner, m.profiles.list().single())
    }
}
