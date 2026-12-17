package me.one_org.melody;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.AbstractKafkaListenerContainerFactory;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import me.one_org.melody.Events.Kafka.OutboxRelay;
import me.one_org.melody.Lake.LakeArchiver;
import me.one_org.melody.Mail.EmailConsumer;

/**
 * Poora app prod wale flags ke saath boot karo: Kafka consumers ON, lake archiver ON, outbox relay ON.
 * Baaki tests ye sab band rakhte hain, isliye LakeArchiver ka circular bean seedha prod me pakda gaya tha.
 * Yahan sirf wiring check hoti hai: listener containers start nahi hote (koi broker nahi chahiye).
 */
@SpringBootTest(properties = {
        "melody.kafka-consumers.enabled=true",
        "melody.lake.archiver.enabled=true",
        "melody.outbox-relay.enabled=true"
})
@ActiveProfiles("test")
// Relay ka safety sweep 5s baad Postgres SQL chalata hai; H2 pe context zinda na rahe isliye band kar do
@DirtiesContext
class ProdFlagsBootTest {

    @TestConfiguration
    static class NoKafkaStartup {
        /** Har listener factory ke containers autoStartup=false - wiring banti hai, broker se connect nahi. */
        @Bean
        static BeanPostProcessor kafkaContainersStayStopped() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (bean instanceof AbstractKafkaListenerContainerFactory<?, ?, ?> f) {
                        f.setAutoStartup(false);
                    }
                    return bean;
                }
            };
        }
    }

    @Autowired
    ApplicationContext ctx;

    @Autowired
    KafkaListenerEndpointRegistry registry;

    @Test
    void appStartsWithEveryProdFeatureOn() {
        assertThat(ctx.getBeansOfType(LakeArchiver.class)).hasSize(1);
        assertThat(ctx.getBeansOfType(EmailConsumer.class)).hasSize(1);
        assertThat(ctx.getBeansOfType(OutboxRelay.class)).hasSize(1);

        // Dono @KafkaListener bane (LakeArchiver.LISTENER_ID aur EmailConsumer ka "email"), par chale nahi
        assertThat(registry.getListenerContainerIds()).contains("lake-archive", "email");
        assertThat(registry.getListenerContainers())
                .allSatisfy(c -> assertThat(c.isRunning()).isFalse());
    }
}
