package me.one_org.melody.Mail;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Events.Kafka.KafkaConsumersConfig;

/**
 * Mail consumer ki setting: provider (smtp | ses | resend | log) aur notification.email.v1 ka listener factory.
 * Pehle ye streams/ (notification profile) aur Bun mail worker me tha.
 */
@Configuration
@Slf4j
@ConditionalOnProperty(name = "melody.kafka-consumers.enabled", havingValue = "true", matchIfMissing = true)
public class MailConsumerConfig {

    /** Provider ko jo settings chahiye (coreEngine/.env ya asli env vars se). */
    static final List<String> MAIL_KEYS = List.of(
            "MAIL_PROVIDER", "MAIL_FROM",
            "SMTP_HOST", "SMTP_PORT", "SMTP_USER", "SMTP_PASS", "SMTP_FROM",
            "SES_REGION", "SES_CONFIGURATION_SET", "AWS_REGION",
            "RESEND_API_KEY", "RESEND_API_URL");

    /** Env se mail provider. Spring Environment se padhte hain taaki .env file wali values bhi milein. */
    @Bean
    public MailProvider mailProvider(Environment env) {
        Map<String, String> values = new HashMap<>();
        for (String key : MAIL_KEYS) {
            String v = env.getProperty(key);
            if (v != null) values.put(key, v);
        }
        return MailProviders.fromEnv(values);
    }

    /**
     * notification.email.v1 ka listener (ek ek email). Jo record padha hi na jaaye (kharab Avro) use DLQ nahi,
     * sirf log karke chhod do - email ka code waise bhi expire ho jaata hai.
     */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, Object> emailFactory(KafkaConsumersConfig config) {
        return config.recordFactory("melody-mail", (record, ex) ->
                log.error("Unreadable email record at {}-{}@{} dropped: {}",
                        record.topic(), record.partition(), record.offset(), ex.getMessage()));
    }
}
