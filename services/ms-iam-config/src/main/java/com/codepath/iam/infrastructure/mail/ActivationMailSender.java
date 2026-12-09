package com.codepath.iam.infrastructure.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Envia correo transaccional de activacion de cuenta hacia Mailpit/SMTP (desactivable en F4.3).
 */
@Component
public class ActivationMailSender {

    private static final Logger log = LoggerFactory.getLogger(ActivationMailSender.class);

    private final JavaMailSender mailSender;
    private final boolean directEnabled;
    private final String fromAddress;

    public ActivationMailSender(
            JavaMailSender mailSender,
            @Value("${app.mail.direct-activation-enabled:true}") boolean directEnabled,
            @Value("${app.mail.from:no-reply@codepath.local}") String fromAddress
    ) {
        this.mailSender = mailSender;
        this.directEnabled = directEnabled;
        this.fromAddress = fromAddress;
    }

    public void sendActivationEmail(String toEmail, String firstName, String activationUrl) {
        if (!directEnabled) {
            log.info("Envio directo de activacion deshabilitado; delegando via evento RabbitMQ para {}", toEmail);
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(toEmail);
        message.setSubject("CodePath - Activa tu cuenta");
        message.setText("Hola " + firstName + ",\n\n"
                + "Activa tu cuenta en CodePath usando este enlace de un solo uso (valido por 24 horas):\n"
                + activationUrl + "\n\n"
                + "Si no solicitaste este registro, ignora este mensaje.");
        mailSender.send(message);
        log.info("Correo de activacion enviado a {}", toEmail);
    }
}
