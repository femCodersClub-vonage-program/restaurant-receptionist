package com.restaurantreceptionist.voice;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.restaurantreceptionist.TestcontainersConfiguration;
import com.restaurantreceptionist.notifications.ReservationNotificationRequestService;
import com.restaurantreceptionist.notifications.SmsEligibility;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class TelephoneReservationConfirmedListenerIntegrationTests {

	@Autowired
	private ApplicationEventPublisher eventPublisher;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@MockitoBean
	private ReservationNotificationRequestService notificationRequestService;

	@Test
	void requestsNotificationOnlyAfterTheTransactionCommits() {
		var event = new TelephoneReservationConfirmed(UUID.randomUUID(), SmsEligibility.CAN_RECEIVE_SMS);

		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			eventPublisher.publishEvent(event);
			verify(notificationRequestService, never()).request(any(), any());
		});

		verify(notificationRequestService).request(event.reservationId(), SmsEligibility.CAN_RECEIVE_SMS);
	}

	@Test
	void doesNotRequestNotificationWhenTheTransactionRollsBack() {
		var event = new TelephoneReservationConfirmed(UUID.randomUUID(), SmsEligibility.CAN_RECEIVE_SMS);

		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			eventPublisher.publishEvent(event);
			status.setRollbackOnly();
		});

		verify(notificationRequestService, never()).request(any(), any());
	}
}
