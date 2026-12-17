package org.wonik.coreviaai_be.domain.ai.assistant.action;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * Redis에 승인 대기를 둔다. 키는 {@code chat:pending-action:{actionId}}이고 TTL이 지나면 사라진다.
 * 소비는 사용자 ID가 같을 때만 삭제한다. 다른 사용자의 존재 여부는 성공과 구분하지 않는다.
 */
@Component
@ConditionalOnProperty(name = "app.ai.chat.pending-action-store", havingValue = "redis", matchIfMissing = true)
public class RedisPendingActionStore implements PendingActionStore {

	static final String KEY_PREFIX = "chat:pending-action:";

	private static final DefaultRedisScript<Long> CONSUME_SCRIPT = new DefaultRedisScript<>("""
		local value = redis.call('get', KEYS[1])
		if not value then
		  return 0
		end
		local prefix = ARGV[1] .. '\\n'
		if string.sub(value, 1, string.len(prefix)) ~= prefix then
		  return 0
		end
		return redis.call('del', KEYS[1])
		""", Long.class);

	private final StringRedisTemplate redisTemplate;
	private final JsonMapper jsonMapper;

	public RedisPendingActionStore(final StringRedisTemplate redisTemplate, final JsonMapper jsonMapper) {
		this.redisTemplate = redisTemplate;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public void save(final PendingAction action, final Duration ttl) {
		redisTemplate.opsForValue().set(KEY_PREFIX + action.actionId(), encode(action), ttl);
	}

	@Override
	public Optional<PendingAction> find(final String actionId) {
		return decode(redisTemplate.opsForValue().get(KEY_PREFIX + actionId));
	}

	@Override
	public boolean consume(final String actionId, final Long userId) {
		if (actionId == null || userId == null) {
			return false;
		}
		final Long deleted = redisTemplate.execute(CONSUME_SCRIPT, List.of(KEY_PREFIX + actionId), userId.toString());
		return deleted != null && deleted > 0;
	}

	private String encode(final PendingAction action) {
		return action.userId() + "\n" + jsonMapper.writeValueAsString(action);
	}

	private Optional<PendingAction> decode(final String value) {
		if (value == null) {
			return Optional.empty();
		}
		final int split = value.indexOf('\n');
		if (split < 0) {
			return Optional.empty();
		}
		try {
			return Optional.of(jsonMapper.readValue(value.substring(split + 1), PendingAction.class));
		} catch (RuntimeException exception) {
			return Optional.empty();
		}
	}
}
