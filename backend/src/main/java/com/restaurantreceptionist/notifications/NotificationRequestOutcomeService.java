package com.restaurantreceptionist.notifications;

import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationRequestOutcomeService {

	private static final Logger log = LoggerFactory.getLogger(NotificationRequestOutcomeService.class);

	private final ReservationNotificationRepository repository;

	public NotificationRequestOutcomeService(ReservationNotificationRepository repository) {
		this.repository = repository;
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void record(UUID notificationId, NotificationMessageResult result) {
		Objects.requireNonNull(notificationId, "notificationId must not be null");
		Objects.requireNonNull(result, "result must not be null");
		ReservationNotification notification = repository.findForUpdateById(notificationId)
			.orElseThrow(() -> new IllegalArgumentException("Notification does not exist"));

		boolean changed;
		if (result instanceof NotificationMessageResult.Accepted accepted) {
			changed = notification.markAccepted(accepted.providerMessageId());
		} else if (result instanceof NotificationMessageResult.RequestFailed failed) {
			changed = notification.markRequestFailed(failed.failureReason());
		} else {
			changed = notification.markOutcomeUnknown();
		}

		if (!changed && result instanceof NotificationMessageResult.RequestFailed failed) {
			log.warn(
				"Notification request outcome ignored for notification {}: {}",
				notificationId,
				failed.failureReason());
		} else if (!changed && result instanceof NotificationMessageResult.OutcomeUnknown) {
			log.warn(
				"Notification request outcome ignored for notification {}: {}",
				notificationId,
				NotificationFailureReason.PROVIDER_OUTCOME_UNKNOWN);
		} else if (!changed) {
			log.info("Notification request outcome ignored for notification {}", notificationId);
		} else if (result instanceof NotificationMessageResult.RequestFailed failed) {
			log.warn("Notification request failed for notification {}: {}", notificationId, failed.failureReason());
		} else if (result instanceof NotificationMessageResult.OutcomeUnknown) {
			log.warn("Notification request outcome unknown for notification {}", notificationId);
		}
	}
}
