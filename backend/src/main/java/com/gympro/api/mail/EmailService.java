package com.gympro.api.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/** Transactional email via SMTP. Disabled gracefully when unconfigured. */
@Service
public class EmailService {
    private static final Logger log = LoggerFactory.getLogger(EmailService.class);
    private final JavaMailSender mailSender;
    private final String from;
    private final String baseUrl;
    private final boolean configured;

    public EmailService(JavaMailSender mailSender,
                        @Value("${app.mail-from:gympro@localhost}") String from,
                        @Value("${app.base-url:http://localhost:5173}") String baseUrl,
                        @Value("${MAIL_USERNAME:}") String username) {
        this.mailSender = mailSender;
        this.from = from;
        this.baseUrl = baseUrl;
        this.configured = username != null && !username.isBlank();
    }

    public boolean isConfigured() { return configured; }

    /**
     * Member invitation email. Returns true only when the provider accepted
     * the message; false when SMTP is unconfigured or delivery failed — callers
     * must surface that truthfully and still offer the copy-link flow.
     * Raw invitation tokens are never written to logs.
     */
    public boolean sendMemberInvite(String toEmail, String memberName, String token, String inviteId) {
        if (!configured) {
            log.info("[mail:dev] member invite {} to {} suppressed — SMTP not configured", inviteId, toEmail);
            return false;
        }
        String inviteUrl = inviteLink(token);
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(from);
            msg.setTo(toEmail);
            msg.setSubject("You're invited to join your gym on GymPro");
            msg.setText("Hi " + (memberName != null && !memberName.isBlank() ? memberName : "there") + ",\n\n"
                    + "You've been invited to join your gym on GymPro.\n\n"
                    + "1. Open the invitation link below\n"
                    + "2. Sign in or create your account\n"
                    + "3. Accept the invitation to link your member profile\n\n"
                    + "Invitation link:\n" + inviteUrl + "\n\n"
                    + "The invitation expires in 7 days and can only be used once.\n\n"
                    + "— GymPro");
            mailSender.send(msg);
            return true;
        } catch (Exception e) {
            log.warn("Failed to send invite email to {} (invite {}): {}", toEmail, inviteId, e.getMessage());
            return false;
        }
    }

    /** Staff/trainer invitation email — same truthful-delivery contract. */
    public boolean sendOrgInvite(String toEmail, String roleLabel, String token, String inviteId) {
        if (!configured) {
            log.info("[mail:dev] org invite {} to {} suppressed — SMTP not configured", inviteId, toEmail);
            return false;
        }
        String inviteUrl = inviteLink(token);
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(from);
            msg.setTo(toEmail);
            msg.setSubject("You've been invited to join a gym team on GymPro");
            msg.setText("Hello,\n\n"
                    + "You've been invited to join a gym team on GymPro as " + roleLabel + ".\n\n"
                    + "1. Open the invitation link below\n"
                    + "2. Sign in or create your account\n"
                    + "3. Accept the invitation to activate your access\n\n"
                    + "Invitation link:\n" + inviteUrl + "\n\n"
                    + "The invitation expires in 7 days and can only be used once.\n\n"
                    + "— GymPro");
            mailSender.send(msg);
            return true;
        } catch (Exception e) {
            log.warn("Failed to send org invite email to {} (invite {}): {}", toEmail, inviteId, e.getMessage());
            return false;
        }
    }

    /** Copyable invitation link — token rides in the URL fragment path. */
    public String inviteLink(String token) {
        return baseUrl + "/#/login?mode=member&token=" + token;
    }
}
