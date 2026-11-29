package com.restaurantreceptionist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.restaurantreceptionist.notifications.MessagesStatusCallback;
import com.restaurantreceptionist.notifications.NotificationFailureReason;
import com.restaurantreceptionist.notifications.NotificationMessageRequest;
import com.restaurantreceptionist.notifications.NotificationMessageResult;
import com.restaurantreceptionist.notifications.NotificationMessageSender;
import com.restaurantreceptionist.notifications.NotificationRequestOutcomeService;
import com.restaurantreceptionist.notifications.NotificationRequestPreparationService;
import com.restaurantreceptionist.notifications.NotificationStatus;
import com.restaurantreceptionist.notifications.NotificationStatusCallbackService;
import com.restaurantreceptionist.notifications.ReservationNotification;
import com.restaurantreceptionist.notifications.ReservationNotificationRepository;
import com.restaurantreceptionist.notifications.ReservationNotificationRequestService;
import com.restaurantreceptionist.notifications.SmsEligibility;
import com.restaurantreceptionist.notifications.StatusCallbackOutcome;
import com.restaurantreceptionist.reservations.DiningSession;
import com.restaurantreceptionist.reservations.Reservation;
import com.restaurantreceptionist.reservations.ReservationRepository;
import com.restaurantreceptionist.reservations.ReservationStatus;

import org.springframework.context.annotation.Import;

@ExtendWith(OutputCaptureExtension.class)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "vonage.messages.enabled=true")
class NotificationMessageRequestIntegrationTests {

	private static final String MESSAGE_ID = "fictional-message-033";

	@Autowired
	private ReservationNotificationRequestService requestService;

	@Autowired
	private NotificationRequestPreparationService preparationService;

	@Autowired
	private NotificationRequestOutcomeService outcomeService;

	@Autowired
	private NotificationStatusCallbackService callbackService;

	@Autowired
	private ReservationRepository reservationRepository;

	@Autowired
	private ReservationNotificationRepository notificationRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@MockitoBean
	private NotificationMessageSender messageSender;

	private final List<UUID> reservationIds = new ArrayList<>();

	@AfterEach
	void tearDown() {
		for (UUID reservationId : reservationIds) {
			jdbcTemplate.update("DELETE FROM reservation_notifications WHERE reservation_id = ?", reservationId);
			jdbcTemplate.update("DELETE FROM reservations WHERE id = ?", reservationId);
		}
	}

	@Test
	void commitsPendingAndSendsOutsideTransactionBeforeApplyingAnEarlyCallback() {
		UUID reservationId = savedReservationId();
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		when(messageSender.send(any(NotificationMessageRequest.class))).thenAnswer(invocation -> {
			NotificationMessageRequest request = invocation.getArgument(0);
			assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
			assertThat(jdbcTemplate.queryForObject(
				"SELECT status FROM reservation_notifications WHERE id = ?",
				String.class,
				request.notificationId())).isEqualTo("PENDING");
			assertThat(request.recipient()).isEqualTo("+34600000000");

			callbackService.apply(new MessagesStatusCallback(
				MESSAGE_ID, NotificationStatus.DELIVERED, request.notificationId().toString()));
			return new NotificationMessageResult.Accepted(MESSAGE_ID);
		});

		transaction.executeWithoutResult(status -> {
			assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
			requestService.request(reservationId, SmsEligibility.CAN_RECEIVE_SMS, "Fictional confirmation");
			assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
		});

		ReservationNotification notification = notificationRepository.findByReservationId(reservationId).orElseThrow();
		assertThat(notification.getStatus()).isEqualTo(NotificationStatus.DELIVERED);
		assertThat(notification.getProviderMessageId()).isEqualTo(MESSAGE_ID);
		assertThat(reservationRepository.findById(reservationId).orElseThrow().getStatus())
			.isEqualTo(ReservationStatus.CONFIRMED);
		verify(messageSender).send(any(NotificationMessageRequest.class));
	}

	@Test
	void resolvesUnknownRequestFromLaterCallbackUsingClientReference() {
		UUID reservationId = savedReservationId();
		when(messageSender.send(any(NotificationMessageRequest.class)))
			.thenReturn(new NotificationMessageResult.OutcomeUnknown());

		requestService.request(reservationId, SmsEligibility.CAN_RECEIVE_SMS, "Fictional confirmation");

		ReservationNotification pendingResolution =
			notificationRepository.findByReservationId(reservationId).orElseThrow();
		assertThat(pendingResolution.getStatus()).isEqualTo(NotificationStatus.REQUEST_OUTCOME_UNKNOWN);

		var outcome = callbackService.apply(new MessagesStatusCallback(
			"fictional-late-message-uuid",
			NotificationStatus.DELIVERED,
			pendingResolution.getId().toString()));

		assertThat(outcome).isEqualTo(StatusCallbackOutcome.APPLIED);
		ReservationNotification resolved = notificationRepository.findByReservationId(reservationId).orElseThrow();
		assertThat(resolved.getStatus()).isEqualTo(NotificationStatus.DELIVERED);
		assertThat(resolved.getProviderMessageId()).isEqualTo("fictional-late-message-uuid");
		verify(messageSender).send(any(NotificationMessageRequest.class));
	}

	@Test
	void doesNotSendAgainForAnExistingAmbiguousNotification() {
		UUID reservationId = savedReservationId();
		when(messageSender.send(any(NotificationMessageRequest.class)))
			.thenReturn(new NotificationMessageResult.OutcomeUnknown());

		requestService.request(reservationId, SmsEligibility.CAN_RECEIVE_SMS, "Fictional confirmation");
		requestService.request(reservationId, SmsEligibility.CAN_RECEIVE_SMS, "Fictional confirmation");

		ReservationNotification notification = notificationRepository.findByReservationId(reservationId).orElseThrow();
		assertThat(notification.getStatus()).isEqualTo(NotificationStatus.REQUEST_OUTCOME_UNKNOWN);
		assertThat(reservationRepository.findById(reservationId).orElseThrow().getStatus())
			.isEqualTo(ReservationStatus.CONFIRMED);
		verify(messageSender).send(any(NotificationMessageRequest.class));
	}

	@Test
	void treatsConcurrentRequestAsIdempotentWhenPendingNotificationIsCreatedFirst() throws Exception {
		UUID reservationId = savedReservationId();
		CountDownLatch reservationLocked = new CountDownLatch(1);
		CountDownLatch releaseReservation = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);

		Future<?> firstRequest = executor.submit(() -> new TransactionTemplate(transactionManager)
			.executeWithoutResult(status -> {
				jdbcTemplate.queryForObject(
					"SELECT id FROM reservations WHERE id = ? FOR UPDATE",
					UUID.class,
					reservationId);
				reservationLocked.countDown();
				await(releaseReservation);
				notificationRepository.saveAndFlush(ReservationNotification.pending(reservationId));
			}));

		try {
			assertThat(reservationLocked.await(10, TimeUnit.SECONDS)).isTrue();
			Future<?> duplicateRequest = executor.submit(() -> requestService.request(
				reservationId, SmsEligibility.CAN_RECEIVE_SMS, "Fictional confirmation"));

			assertThatThrownBy(() -> duplicateRequest.get(500, TimeUnit.MILLISECONDS))
				.isInstanceOf(TimeoutException.class);

			releaseReservation.countDown();
			firstRequest.get(10, TimeUnit.SECONDS);
			assertThatCode(() -> duplicateRequest.get(10, TimeUnit.SECONDS)).doesNotThrowAnyException();

			ReservationNotification notification = notificationRepository.findByReservationId(reservationId).orElseThrow();
			assertThat(notification.getStatus()).isEqualTo(NotificationStatus.PENDING);
			verifyNoInteractions(messageSender);
		} finally {
			releaseReservation.countDown();
			executor.shutdownNow();
		}
	}

	@Test
	void rejectsTextOverTheSdkLimitWithoutPersistingPending() {
		UUID reservationId = savedReservationId();

		assertThatThrownBy(() -> requestService.request(
			reservationId, SmsEligibility.CAN_RECEIVE_SMS, "x".repeat(1001)))
			.isInstanceOf(IllegalArgumentException.class);

		assertThat(notificationRepository.findByReservationId(reservationId)).isEmpty();
		verifyNoInteractions(messageSender);
	}

	@Test
	void suppressesVonageSdkLogsThatCouldContainSensitiveRequestOrResponseData(CapturedOutput output) {
		Logger requestLogger = Logger.getLogger("com.vonage.client.AbstractMethod");
		Level previousLevel = requestLogger.getLevel();
		try {
			requestLogger.setLevel(Level.FINE);
			requestLogger.fine("SENSITIVE-SMS-REQUEST-BODY");
			requestLogger.warning("SENSITIVE-SMS-AUTH-HEADER");
			Logger.getLogger("com.vonage.client.messages.MessagesClient$1Endpoint")
				.warning("SENSITIVE-SMS-PROVIDER-ERROR");
		} finally {
			requestLogger.setLevel(previousLevel);
		}

		assertThat(output)
			.doesNotContain("SENSITIVE-SMS-REQUEST-BODY")
			.doesNotContain("SENSITIVE-SMS-AUTH-HEADER")
			.doesNotContain("SENSITIVE-SMS-PROVIDER-ERROR");
	}

	@Test
	void recordsKnownRequestFailureWithoutCancellingTheReservation() {
		UUID reservationId = savedReservationId();
		when(messageSender.send(any(NotificationMessageRequest.class)))
			.thenReturn(new NotificationMessageResult.RequestFailed(
				NotificationFailureReason.PROVIDER_REQUEST_REJECTED));

		requestService.request(reservationId, SmsEligibility.CAN_RECEIVE_SMS, "Fictional confirmation");

		ReservationNotification notification = notificationRepository.findByReservationId(reservationId).orElseThrow();
		assertThat(notification.getStatus()).isEqualTo(NotificationStatus.REQUEST_FAILED);
		assertThat(notification.getFailureReason())
			.isEqualTo(NotificationFailureReason.PROVIDER_REQUEST_REJECTED);
		assertThat(reservationRepository.findById(reservationId).orElseThrow().getStatus())
			.isEqualTo(ReservationStatus.CONFIRMED);
	}

	@Test
	void recordsNoRequestWithoutCallingTheProviderWhenSmsCannotBeReceived() {
		UUID reservationId = savedReservationId();

		requestService.request(reservationId, SmsEligibility.CANNOT_RECEIVE_SMS, null);

		ReservationNotification notification = notificationRepository.findByReservationId(reservationId).orElseThrow();
		assertThat(notification.getStatus()).isEqualTo(NotificationStatus.NOT_REQUESTED_CANNOT_RECEIVE);
		verifyNoInteractions(messageSender);
	}

	@Test
	void recordsCannotReceiveReasonWhenMessagesAreDisabled() {
		UUID reservationId = savedReservationId();

		disabledRequestService().request(reservationId, SmsEligibility.CANNOT_RECEIVE_SMS, null);

		ReservationNotification notification = notificationRepository.findByReservationId(reservationId).orElseThrow();
		assertThat(notification.getStatus()).isEqualTo(NotificationStatus.NOT_REQUESTED_CANNOT_RECEIVE);
		verifyNoInteractions(messageSender);
	}

	@Test
	void recordsUnknownReasonWhenMessagesAreDisabled() {
		UUID reservationId = savedReservationId();

		disabledRequestService().request(reservationId, SmsEligibility.UNKNOWN, null);

		ReservationNotification notification = notificationRepository.findByReservationId(reservationId).orElseThrow();
		assertThat(notification.getStatus()).isEqualTo(NotificationStatus.NOT_REQUESTED_CAPABILITY_UNKNOWN);
		verifyNoInteractions(messageSender);
	}

	private ReservationNotificationRequestService disabledRequestService() {
		return new ReservationNotificationRequestService(
			preparationService, Optional.empty(), outcomeService);
	}

	private UUID savedReservationId() {
		UUID reservationId = new TransactionTemplate(transactionManager).execute(status -> {
			Reservation reservation = reservationRepository.saveAndFlush(new Reservation(
				"Fictional",
				"Guest",
				"+34600000000",
				LocalDate.of(2027, 5, 14),
				LocalTime.of(13, 30),
				DiningSession.LUNCH,
				(short) 2));
			return reservation.getId();
		});
		reservationIds.add(reservationId);
		return reservationId;
	}

	private static void await(CountDownLatch latch) {
		try {
			if (!latch.await(10, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Timed out waiting for the test to release the reservation lock");
			}
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(exception);
		}
	}
}
