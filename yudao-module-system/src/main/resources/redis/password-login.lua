-- 单键原子状态机，使用 Redis 时钟，避免多副本时钟偏差和客户端伪造时间。
-- ARGV: check/fail/success, 滚动窗口与重置间隔(ms), 首次/后续阈值, 各档锁定时长(ms)
local key = KEYS[1]
local op = ARGV[1]
local t = redis.call('TIME')
local now = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
local state = redis.call('HMGET', key, 'level', 'last', 'untilAt', 'failures')
local remaining = tonumber(state[3] or '0') - now
-- 每个操作都再次检查，阻止并发校验中的正确密码清除刚生效的锁。
if remaining > 0 then return remaining end
if op == 'check' then return 0 end
if op == 'success' then
    redis.call('DEL', key)
    return 0
end
if op ~= 'fail' then return redis.error_reply('invalid operation') end

local window, reset = tonumber(ARGV[2]), tonumber(ARGV[3])
local level, last = tonumber(state[1] or '0'), tonumber(state[2] or '0')
local failures = {}
if level > 0 and now - last >= reset then
    level, last = 0, 0
else
    -- 不用时间戳作唯一键：同一毫秒发生多次错误，必须逐次计数。
    for stamp in string.gmatch(state[4] or '', '%d+') do
        if tonumber(stamp) > now - window then table.insert(failures, stamp) end
    end
end
table.insert(failures, tostring(now))
local threshold = tonumber(level == 0 and ARGV[4] or ARGV[5])
if #failures >= threshold then
    level = math.min(level + 1, 3)
    local duration = tonumber(ARGV[5 + level])
    redis.call('HSET', key, 'level', level, 'last', now, 'untilAt', now + duration, 'failures', '')
    redis.call('PEXPIREAT', key, now + reset)
    return duration
end
-- 触发后的 24 小时从最近一次实际锁定开始计算；失败和被拦截的请求均不能续期。
redis.call('HSET', key, 'level', level, 'last', last, 'untilAt', 0, 'failures', table.concat(failures, ','))
redis.call('PEXPIREAT', key, level == 0 and now + window or last + reset)
return 0
