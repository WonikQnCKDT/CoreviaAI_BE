package org.wonik.coreviaai_be.domain.deliverable.service.result;

import java.util.List;

import org.wonik.coreviaai_be.domain.deliverable.entity.Deliverable;
import org.wonik.coreviaai_be.domain.deliverable.entity.DeliverableApprovalHistory;
import org.wonik.coreviaai_be.domain.deliverable.entity.DeliverableApprovalRequest;
import org.wonik.coreviaai_be.domain.deliverable.entity.DeliverableVersion;

public record DeliverableDetail(
	Deliverable deliverable,
	List<DeliverableVersion> versions,
	DeliverableApprovalRequest latestRequest,
	List<DeliverableApprovalHistory> histories
) {
}
