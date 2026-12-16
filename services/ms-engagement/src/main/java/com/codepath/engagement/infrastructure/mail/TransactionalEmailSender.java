package com.codepath.engagement.infrastructure.mail;

import com.codepath.engagement.domain.model.EmailDeliveryLogEntity;
import com.codepath.engagement.domain.repository.EmailDeliveryLogRepository;
import com.codepath.engagement.domain.service.EmailChannelPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.UUID;

/**
 * Emisor SMTP restringido exclusivamente a eventos permitidos por {@link EmailChannelPolicy}.
 * Nunca persiste URLs ni tokens de activacion en email_delivery_logs.
 */
@Component
public class TransactionalEmailSender {

    private static final Logger log = LoggerFactory.getLogger(TransactionalEmailSender.class);

    private final JavaMailSender mailSender;
    private final EmailChannelPolicy emailChannelPolicy;
    private final EmailDeliveryLogRepository deliveryLogRepository;
    private final Clock clock;
    private final String fromAddress;

    public TransactionalEmailSender(
            JavaMailSender mailSender,
            EmailChannelPolicy emailChannelPolicy,
            EmailDeliveryLogRepository deliveryLogRepository,
            Clock clock,
            @Value("${app.mail.from:no-reply@codepath.local}") String fromAddress
    ) {
        this.mailSender = mailSender;
        this.emailChannelPolicy = emailChannelPolicy;
        this.deliveryLogRepository = deliveryLogRepository;
        this.clock = clock;
        this.fromAddress = fromAddress;
    }

    public void sendIfAllowed(
            UUID eventId,
            String eventType,
            String recipientEmail,
            String subject,
            String body
    ) {
        if (!emailChannelPolicy.isEmailAllowed(eventType)) {
            return;
        }
        if (eventId == null || recipientEmail == null || recipientEmail.isBlank()) {
            return;
        }
        if (deliveryLogRepository.existsByEventId(eventId)) {
            return;
        }

        String normalizedEmail = recipientEmail.trim().toLowerCase();
        String safeSubject = subject != null && subject.length() > 255 ? subject.substring(0, 255) : subject;
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(normalizedEmail);
            message.setSubject(safeSubject);
            message.setText(body);
            mailSender.send(message);

            deliveryLogRepository.save(EmailDeliveryLogEntity.record(
                    eventId,
                    eventType,
                    normalizedEmail,
                    safeSubject,
                    "SENT",
                    null,
                    clock.instant()
            ));
            log.info("Correo transaccional enviado eventType={} eventId={} recipient={}",
                    eventType, eventId, normalizedEmail);
        } catch (Exception ex) {
            deliveryLogRepository.save(EmailDeliveryLogEntity.record(
                    eventId,
                    eventType,
                    normalizedEmail,
                    safeSubject,
                    "FAILED",
                    ex.getMessage(),
                    clock.instant()
            ));
            log.warn("Fallo envio SMTP eventType={} eventId={} error={}",
                    eventType, eventId, ex.getMessage());
        }
    }
}
