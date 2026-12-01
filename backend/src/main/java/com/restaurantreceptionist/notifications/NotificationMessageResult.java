package com.restaurantreceptionist.notifications;

import java.util.Objects;

public sealed interface NotificationMessageResult
	permits NotificationMessageResult.Accepted, NotificationMessageResult.RequestFailed,
	NotificationMessageResult.OutcomeUnknown {

	record Accepted(String providerMessageId) implements NotificationMessageResult {
		public Accepted {
			if (providerMessageId == null || providerMessageId.isBlank()) {
				throw new IllegalArgumentException("providerMessageId must not be blank");
			}
		}
	}

	record RequestFailed(NotificationFailureReason failureReason) implements NotificationMessageResult {
		public RequestFailed {
			Objects.requireNonNull(failureReason, "failureReason must not be null");
			if (failureReason == NotificationFailureReason.PROVIDER_OUTCOME_UNKNOWN) {
				throw new IllegalArgumentException("An ambiguous outcome is not a known request failure");
			}
		}
	}

	record OutcomeUnknown() implements NotificationMessageResult {
	}
}
