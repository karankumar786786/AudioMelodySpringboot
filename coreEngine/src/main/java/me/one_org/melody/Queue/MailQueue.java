package me.one_org.melody.Queue;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import me.one_org.melody.Dto.Queue.MailQueueDto;
import me.one_org.melody.Events.Kafka.OutboxWriter;
import me.oneorg.melody.events.Topics;

/**
 * OTP / transactional email bhejne ka kaam (email khud yahan se nahi jaata).
 *
 * notification.email.v1 ka outbox row likhta hai (caller ke transaction me); coreEngine ka outbox relay
 * use Kafka pe daalta hai aur coreEngine ka EmailConsumer bhejta hai. Pehle yahan 30 second ka Redis
 * fallback bhi tha (Bun mail worker ke liye) - ab relay isi process me hai, to uski zaroorat nahi, aur
 * Redis sirf cache ke liye hai.
 */
@Component
public class MailQueue {

    private final OutboxWriter outboxWriter;

    public MailQueue(OutboxWriter outboxWriter) {
        this.outboxWriter = outboxWriter;
    }

    /** Email ka outbox row likho. */
    public void queueMail(MailQueueDto data) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("to", data.to());
        payload.put("kind", data.subject());
        payload.put("subject", data.subject());
        payload.put("body", data.otp());
        payload.put("attempt", 0);
        outboxWriter.write(Topics.EMAIL, addressKey(data.to()), payload);
    }

    /** Email events ki Kafka key: email ka SHA-256 hash, taaki asli email address topic keys me na dikhe. */
    public static String addressKey(String email) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(email.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
