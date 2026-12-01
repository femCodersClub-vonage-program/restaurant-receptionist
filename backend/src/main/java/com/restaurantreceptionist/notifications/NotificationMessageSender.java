package com.restaurantreceptionist.notifications;

public interface NotificationMessageSender {

	NotificationMessageResult send(NotificationMessageRequest message);
}
