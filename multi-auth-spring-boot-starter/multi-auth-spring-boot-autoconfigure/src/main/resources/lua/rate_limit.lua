local cooldownMs = tonumber(ARGV[1])
local dailyLimitPerTarget = tonumber(ARGV[2])
local dailyLimitPerIp = tonumber(ARGV[3])
local dailyTtlSeconds = tonumber(ARGV[4])

if cooldownMs and cooldownMs > 0 then
    if redis.call('EXISTS', KEYS[1]) == 1 then
        return 'COOLDOWN'
    end
end

if dailyLimitPerTarget and dailyLimitPerTarget > 0 then
    local targetCount = tonumber(redis.call('GET', KEYS[2]) or '0')
    if targetCount >= dailyLimitPerTarget then
        return 'DAILY_TARGET_EXCEEDED'
    end
end

if dailyLimitPerIp and dailyLimitPerIp > 0 then
    local ipCount = tonumber(redis.call('GET', KEYS[3]) or '0')
    if ipCount >= dailyLimitPerIp then
        return 'IP_LIMIT_EXCEEDED'
    end
end

if cooldownMs and cooldownMs > 0 then
    redis.call('SET', KEYS[1], '1', 'PX', cooldownMs)
end

if dailyLimitPerTarget and dailyLimitPerTarget > 0 then
    local nextTarget = redis.call('INCR', KEYS[2])
    if nextTarget == 1 and dailyTtlSeconds and dailyTtlSeconds > 0 then
        redis.call('EXPIRE', KEYS[2], dailyTtlSeconds)
    end
end

if dailyLimitPerIp and dailyLimitPerIp > 0 then
    local nextIp = redis.call('INCR', KEYS[3])
    if nextIp == 1 and dailyTtlSeconds and dailyTtlSeconds > 0 then
        redis.call('EXPIRE', KEYS[3], dailyTtlSeconds)
    end
end

return 'ALLOWED'
