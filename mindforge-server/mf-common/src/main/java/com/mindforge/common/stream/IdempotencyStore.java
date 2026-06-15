package com.mindforge.common.stream;

import com.mindforge.common.config.MindForgeProperties;
import com.mindforge.common.util.Json;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

/**
 * 流式幂等与回放（§18.2）。<b>真实 Redis</b> 实现（原内存替身已替换）：
 * 所有触发 LLM 的写操作携 idempotencyKey；首次以 SETNX 原子占锁后正常执行，并边发边
 * RPUSH 进 Redis 列表缓冲；重复键<b>不重新调 LLM</b>，直接 LRANGE 回放已缓冲事件
 * （避免二次计费 + 输出漂移）。客户端重连带 lastSeq，从 lastSeq+1 续传。
 * 过期由 Redis TTL（stream.idempotency.ttl 秒）承担，无需应用层清理。
 */
@Slf4j
@Component
public class IdempotencyStore {

    /** 首占锁键前缀：SETNX 成功者执行，失败者回放。 */
    private static final String LOCK_PREFIX = "mf:idem:lock:";
    /** 事件缓冲列表键前缀：序列化后的 StreamEvent 逐条 RPUSH。 */
    private static final String DATA_PREFIX = "mf:idem:data:";

    private final MindForgeProperties props;
    private final StringRedisTemplate redis;
    private final Json json;

    public IdempotencyStore(MindForgeProperties props, StringRedisTemplate redis, Json json) {
        this.props = props;
        this.redis = redis;
        this.json = json;
    }

    /**
     * 幂等执行：key 为空直接透传；SETNX 首占成功则首次执行（边发边缓冲）；
     * 占锁失败说明是重复键，回放 Redis 缓冲（lastSeq 之后）。
     */
    public Flux<StreamEvent> execute(String key, long lastSeq, Supplier<Flux<StreamEvent>> action) {
        if (key == null || key.isBlank()) {
            return action.get();
        }
        Duration ttl = Duration.ofSeconds(props.getStream().getIdempotencyTtl());
        String lockKey = LOCK_PREFIX + key;
        String dataKey = DATA_PREFIX + key;

        Boolean firstClaim = redis.opsForValue().setIfAbsent(lockKey, "1", ttl);
        if (Boolean.FALSE.equals(firstClaim)) {
            log.info("幂等键命中，回放 Redis 缓冲: key={} lastSeq={}", key, lastSeq);
            List<String> raw = redis.opsForList().range(dataKey, 0, -1);
            if (raw == null || raw.isEmpty()) {
                return Flux.empty();
            }
            return Flux.fromIterable(raw)
                    .map(s -> json.read(s, StreamEvent.class))
                    .filter(e -> e.getSeq() > lastSeq);
        }
        // 首次执行：边发边 RPUSH 进缓冲列表并续 TTL，供后续重复键回放。
        return action.get().doOnNext(e -> {
            redis.opsForList().rightPush(dataKey, json.write(e));
            redis.expire(dataKey, ttl);
        });
    }
}
