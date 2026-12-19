local raw = redis.call('GET', KEYS[1])
if not raw then
    return 'EXPIRED'
end

local data = cjson.decode(raw)
local storedCode = tostring(data['code'] or '')
if storedCode == tostring(ARGV[1]) then
    redis.call('DEL', KEYS[1])
    return 'OK'
end

local attempts = (tonumber(data['attempts']) or 0) + 1
local maxAttempts = tonumber(ARGV[2]) or 1
if attempts >= maxAttempts then
    redis.call('DEL', KEYS[1])
    return 'ATTEMPTS_EXCEEDED'
end

local pttl = redis.call('PTTL', KEYS[1])
data['attempts'] = attempts
local updated = cjson.encode(data)
if pttl and pttl > 0 then
    redis.call('SET', KEYS[1], updated, 'PX', pttl)
else
    redis.call('SET', KEYS[1], updated)
end
return 'MISMATCH'
