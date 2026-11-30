package com.restaurantreceptionist.notifications;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.restaurantreceptionist.reservations.Reservation;
import com.restaurantreceptionist.reservations.ReservationRepository;
import com.restaurantreceptionist.reservations.ReservationStatus;

@Service
public class NotificationRequestPreparationService {

	private final ReservationRepository reservationRepository;
	private final ReservationNotificationRepository notificationRepository;

	public NotificationRequestPreparationService(
		ReservationRepository reservationRepository,
		ReservationNotificationRepository notificationRepository) {
		this.reservationRepository = reservationRepository;
		this.notificationRepository = notificationRepository;
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public Optional<NotificationMessageRequest> prepare(
		UUID reservationId,
		SmsEligibility eligibility) {
		Objects.requireNonNull(reservationId, "reservationId must not be null");
		Objects.requireNonNull(eligibility, "eligibility must not be null");

		Reservation reservation = reservationRepository.findForUpdateById(reservationId)
			.orElseThrow(() -> new IllegalArgumentException("Reservation does not exist"));
		if (reservation.getStatus() != ReservationStatus.CONFIRMED) {
			throw new IllegalStateException("Only confirmed reservations can request a notification");
		}
		if (notificationRepository.findByReservationId(reservationId).isPresent()) {
			return Optional.empty();
		}

		return switch (eligibility) {
			case CANNOT_RECEIVE_SMS -> {
				notificationRepository.saveAndFlush(
					ReservationNotification.notRequestedCannotReceive(reservationId));
				yield Optional.empty();
			}
			case UNKNOWN -> {
				notificationRepository.saveAndFlush(
					ReservationNotification.notRequestedCapabilityUnknown(reservationId));
				yield Optional.empty();
			}
			case CAN_RECEIVE_SMS -> {
				String text = ReservationConfirmationSmsMessageFormatter.format(reservation);
				NotificationMessageRequest.validate(reservation.getPhoneNumber(), text);
				ReservationNotification notification = notificationRepository.saveAndFlush(
					ReservationNotification.pending(reservationId));
				yield Optional.of(new NotificationMessageRequest(
					notification.getId(), reservation.getPhoneNumber(), text));
			}
		};
	}
}
