package com.restaurantreceptionist.notifications;

/**
 * Whether a contact number can receive SMS. Shared with the Voice draft's
 * {@code sms_capability}, so no translation between Voice and notification
 * enums is needed.
 */
public enum SmsEligibility {

	CAN_RECEIVE_SMS,
	CANNOT_RECEIVE_SMS,
	UNKNOWN
}
