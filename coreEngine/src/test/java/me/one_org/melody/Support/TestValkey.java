package me.one_org.melody.Support;

import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;

import me.one_org.melody.Services.General.StateKv;

/**
 * Tests ke liye asli Valkey (prod me Aiven Valkey): ek container saari test classes me share hota hai
 * (pehli baar chalu, JVM band hone pe Testcontainers khud hatata hai). Har test pehle flush() kare.
 */
public final class TestValkey {

    private static GenericContainer<?> container;
    private static StringRedisTemplate template;

    private TestValkey() {}

    public static synchronized StringRedisTemplate template() {
        if (template == null) {
            container = new GenericContainer<>("valkey/valkey:8").withExposedPorts(6379);
            container.start();
            var factory = new LettuceConnectionFactory(
                    new RedisStandaloneConfiguration(container.getHost(), container.getMappedPort(6379)));
            factory.afterPropertiesSet();
            factory.start();
            template = new StringRedisTemplate(factory);
        }
        return template;
    }

    public static StateKv kv() {
        return new StateKv(template());
    }

    /** Pichle test ka sab data hatao. */
    public static void flush() {
        template().execute((org.springframework.data.redis.core.RedisCallback<Object>) c -> {
            c.serverCommands().flushAll();
            return null;
        });
    }
}
