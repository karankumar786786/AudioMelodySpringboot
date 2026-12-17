package me.one_org.melody.Lake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.AbstractKafkaListenerContainerFactory;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

import me.one_org.melody.Events.Kafka.KafkaConsumersConfig;

/**
 * Archiver ON hone pe Spring context ban jaata hai ya nahi. Prod me pehli baar ON hua to
 * LakeArchiver <-> lakeArchiveFactory ka circular dependency aaya aur core start hi nahi hua -
 * unit test isse nahi pakadta, isliye yahan asli @EnableKafka wiring (containers start nahi hote).
 */
class LakeArchiverWiringTest {

    @EnableKafka
    static class KafkaOn {
    }

    @Test
    void contextStartsWithTheArchiverOn() {
        KafkaConsumersConfig consumers = mock(KafkaConsumersConfig.class);
        when(consumers.consumerProps("melody-archive")).thenReturn(new HashMap<>());

        new ApplicationContextRunner()
                .withInitializer(ctx -> {
                    ctx.getBeanFactory().setConversionService(ApplicationConversionService.getSharedInstance());
                    // Asli Kafka se connect na ho: sirf wiring check karni hai, consumer start nahi
                    ctx.getBeanFactory().addBeanPostProcessor(new BeanPostProcessor() {
                        @Override
                        public Object postProcessAfterInitialization(Object bean, String name) {
                            if (bean instanceof AbstractKafkaListenerContainerFactory<?, ?, ?> f) {
                                f.setAutoStartup(false);
                            }
                            return bean;
                        }
                    });
                })
                .withUserConfiguration(PropertyPlaceholderAutoConfiguration.class, KafkaOn.class,
                        LakeArchiverConfig.class, LakeArchiver.class)
                .withBean(LakeStore.class, () -> mock(LakeStore.class))
                .withBean(KafkaConsumersConfig.class, () -> consumers)
                .withPropertyValues("melody.lake.archiver.enabled=true")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx.getBean(KafkaListenerEndpointRegistry.class)
                            .getListenerContainer(LakeArchiver.LISTENER_ID)).isNotNull();
                });
    }
}
