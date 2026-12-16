package app.leggio.test

import app.leggio.AppContainer
import app.leggio.core.port.ApprovalNotifier
import app.leggio.core.port.Clock
import app.leggio.core.port.NetworkAddressProvider
import app.leggio.core.port.ServerController
import app.leggio.core.service.AccessService
import app.leggio.core.service.DeviceService

/*
 * Test-side adapters so the suite compiles before the T3 app code exists (the design notes, "T3 additions").
 * Once the AppContainer members exist, Kotlin resolves `container.x` to the member and these extensions are unused.
 */

private fun Any.t3Member(name: String): Any =
    try {
        javaClass.getMethod("get" + name.replaceFirstChar { it.uppercase() }).invoke(this)!!
    } catch (e: NoSuchMethodException) {
        throw AssertionError("${javaClass.simpleName}.$name is not implemented yet (T3 seam, see the design notes)", e)
    }

val AppContainer.serverController: ServerController get() = t3Member("serverController") as ServerController

val AppContainer.networkAddresses: NetworkAddressProvider get() = t3Member("networkAddresses") as NetworkAddressProvider

val AppContainer.access: AccessService get() = t3Member("access") as AccessService

val AppContainer.devices: DeviceService get() = t3Member("devices") as DeviceService

val AppContainer.clock: Clock get() = t3Member("clock") as Clock

/** App class that implements [ApprovalNotifier] and has `pending: StateFlow<List<ApprovalRequest>>`. */
val AppContainer.approvalInbox: ApprovalNotifier get() = t3Member("approvalInbox") as ApprovalNotifier
