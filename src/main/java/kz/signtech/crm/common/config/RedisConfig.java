package kz.signtech.crm.common.config;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import kz.signtech.crm.branch.BranchDto;
import kz.signtech.crm.dashboard.DashboardDtos.Dashboard;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.redis.spring.RedisLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Redis в трёх ролях: кэш (Spring Cache), распределённые блокировки фоновых задач (ShedLock)
 * и счётчики попыток входа (LoginThrottle). Всё это должно быть общим для всех экземпляров приложения.
 */
@Configuration
@EnableCaching
@EnableSchedulerLock(defaultLockAtMostFor = "PT10M")
public class RedisConfig {

    public static final String BRANCHES = "branches";
    public static final String DASHBOARD = "dashboard";

    /**
     * Для каждого кэша — свой типизированный JSON-сериализатор: в Redis лежит читаемый JSON без имён Java-классов,
     * и переименование класса не ломает десериализацию (в отличие от default typing).
     */
    @Bean
    RedisCacheManager cacheManager(RedisConnectionFactory factory, JsonMapper json) {
        RedisCacheConfiguration base = RedisCacheConfiguration.defaultCacheConfig()
                .prefixCacheNameWith("crm:")
                .disableCachingNullValues();
        JavaType branchList = json.getTypeFactory().constructCollectionType(List.class, BranchDto.class);
        JavaType dashboard = json.getTypeFactory().constructType(Dashboard.class);
        return RedisCacheManager.builder(factory)
                .cacheDefaults(base.entryTtl(Duration.ofMinutes(5)))
                .withInitialCacheConfigurations(Map.of(
                        // ключ версионирован (BranchCacheVersion), старые версии просто истекают
                        BRANCHES, typed(base, json, branchList).entryTtl(Duration.ofHours(1)),
                        // Сводку смотрят десятки раз в минуту, а пересчёт — тяжёлые агрегаты по заказам
                        DASHBOARD, typed(base, json, dashboard).entryTtl(Duration.ofMinutes(1))))
                .build();
    }

    @Bean
    LockProvider lockProvider(RedisConnectionFactory factory) {
        return new RedisLockProvider(factory, "crm");
    }

    private static RedisCacheConfiguration typed(RedisCacheConfiguration base, JsonMapper json, JavaType type) {
        return base.serializeValuesWith(SerializationPair.fromSerializer(new JacksonJsonRedisSerializer<>(json, type)));
    }
}
