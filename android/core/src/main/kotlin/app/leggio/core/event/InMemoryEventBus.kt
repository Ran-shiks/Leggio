package app.leggio.core.event

import app.leggio.core.model.DomainEvent
import app.leggio.core.port.DomainEventBus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Plain fan-out of events to whoever collects [events] (the server's WebSocket handler). No replay. */
class InMemoryEventBus : DomainEventBus {
    private val flow = MutableSharedFlow<DomainEvent>(extraBufferCapacity = 256)

    override fun publish(event: DomainEvent) {
        flow.tryEmit(event)
    }

    override fun events(): Flow<DomainEvent> = flow.asSharedFlow()
}
