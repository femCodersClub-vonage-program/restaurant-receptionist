package com.restaurantreceptionist.notifications;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationNotificationRequestService {

	private static final Logger log = LoggerFactory.getLogger(ReservationNotificationRequestService.class);

	private final NotificationRequestPreparationService preparationService;
	private final Optional<NotificationMessageSender> messageSender;
	private final NotificationRequestOutcomeService outcomeService;

	public ReservationNotificationRequestService(
		NotificationRequestPreparationService preparationService,
		Optional<NotificationMessageSender> messageSender,
		NotificationRequestOutcomeService outcomeService) {
		this.preparationService = preparationService;
		this.messageSender = Objects.requireNonNull(messageSender, "messageSender must not be null");
		this.outcomeService = outcomeService;
	}

	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public void request(UUID reservationId, SmsEligibility eligibility, String text) {
		Objects.requireNonNull(reservationId, "reservationId must not be null");
		Objects.requireNonNull(eligibility, "eligibility must not be null");
		if (messageSender.isEmpty()) {
			if (eligibility != SmsEligibility.CAN_RECEIVE_SMS) {
				preparationService.prepare(reservationId, eligibility, null);
			}
			return;
		}

		preparationService.prepare(reservationId, eligibility, text).ifPresent(request -> {
			NotificationMessageResult result;
			try {
				result = Objects.requireNonNull(
					messageSender.orElseThrow().send(request), "messageSender result must not be null");
			} catch (RuntimeException exception) {
				log.error(
					"Unexpected notification sender failure for notification {} ({}); recording unknown outcome",
					request.notificationId(),
					exception.getClass().getSimpleName());
				result = new NotificationMessageResult.OutcomeUnknown();
			}
			outcomeService.record(request.notificationId(), result);
		});
	}
}
