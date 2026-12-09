package ch.orellbuehler.acolyte.api

import ch.orellbuehler.acolyte.api.model.AiApprovalDecided
import ch.orellbuehler.acolyte.api.model.AiApprovalDecision
import ch.orellbuehler.acolyte.api.model.AiApprovals

internal data object AiApprovalsEndpoints : EndpointGroup() {
    val list = get("/api/v1/ai/approvals", AiApprovals.serializer(), Need.SIGNED_IN)
    val decide = post("/api/v1/ai/approvals/{token}", AiApprovalDecision.serializer(), AiApprovalDecided.serializer(), Need.SIGNED_IN)
}
