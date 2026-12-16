package app.leggio.hosting

import app.leggio.core.model.ApprovalRequest
import app.leggio.core.port.ApprovalNotifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** The phone side of an approval: keeps the waiting requests; the dialog and the notification observe [pending]. */
class ApprovalInbox : ApprovalNotifier {
    private val state = MutableStateFlow<List<ApprovalRequest>>(emptyList())
    val pending: StateFlow<List<ApprovalRequest>> = state

    override fun requestArrived(request: ApprovalRequest) {
        state.update { list -> list.filter { it.id != request.id } + request }
    }

    override fun requestClosed(requestId: String) {
        state.update { list -> list.filter { it.id != requestId } }
    }
}
