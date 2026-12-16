package app.leggio.core.testing

import app.leggio.core.model.NetworkAddress
import app.leggio.core.port.NetworkAddressProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Networks the phone is on; change them with [set], observers see them in [changes]. For server and UI tests. */
class FakeNetworkAddressProvider(
    initial: List<NetworkAddress> = emptyList(),
) : NetworkAddressProvider {
    private val state = MutableStateFlow(initial)

    fun set(addresses: List<NetworkAddress>) {
        state.value = addresses
    }

    override fun current(): List<NetworkAddress> = state.value

    override fun changes(): Flow<List<NetworkAddress>> = state
}
