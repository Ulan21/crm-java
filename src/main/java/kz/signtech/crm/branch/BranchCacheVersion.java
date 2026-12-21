package kz.signtech.crm.branch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Версия кэша справочника филиалов — часть ключа кэша.
 *
 * <p>Почему не @CacheEvict: читатель, начавший чтение до коммита изменения, видит старые данные
 * и кладёт их в кэш уже ПОСЛЕ сброса — и устаревший список живёт до конца TTL (поймано тестом CacheIT,
 * читателем был потребитель Kafka). С версией читатель кладёт результат под ту версию, что была
 * в начале чтения; после изменения версия растёт, и старая запись больше никем не читается.
 */
@Component("branchCacheVersion")
public class BranchCacheVersion {

    private static final Logger log = LoggerFactory.getLogger(BranchCacheVersion.class);
    private static final String KEY = "crm:branches:version";

    private final StringRedisTemplate redis;

    BranchCacheVersion(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Используется в SpEL ключа @Cacheable. */
    public String current() {
        try {
            String v = redis.opsForValue().get(KEY);
            return v == null ? "0" : v;
        } catch (DataAccessException e) {
            // Redis лежит — кэш всё равно не работает; уникальный ключ гарантирует промах, а не старые данные
            return "nocache-" + System.nanoTime();
        }
    }

    /** Новая версия — после коммита, чтобы читатели между изменением и коммитом не закэшировали старое под новым ключом. */
    void bump() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    increment();
                }
            });
        } else {
            increment();
        }
    }

    private void increment() {
        try {
            redis.opsForValue().increment(KEY);
        } catch (DataAccessException e) {
            log.warn("Не удалось сбросить кэш филиалов: {}", e.getMessage());
        }
    }
}
