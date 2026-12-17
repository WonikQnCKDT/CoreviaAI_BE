package org.wonik.coreviaai_be.domain.feature.deliverable.service.result;

import java.util.List;

import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableApprovalHistory;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableApprovalRequest;

public record DeliverableApprovalView(
	DeliverableApprovalRequest request,
	List<DeliverableApprovalHistory> histories
) {
}
