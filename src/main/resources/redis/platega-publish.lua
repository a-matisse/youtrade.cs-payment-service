local invoice = redis.call('GET', KEYS[2])
if ARGV[4] == 'bind' then
    if invoice == 'INTENT\n' .. ARGV[5] then
        redis.call('SET', KEYS[2], 'ISSUED\n' .. ARGV[1], 'KEEPTTL')
        return 1
    end
end
if not invoice then
    return 2
end

local separator = string.find(invoice, '\n', 1, true)
if not separator or string.sub(invoice, separator + 1) ~= ARGV[1] then
    return 3
end

local previous = string.sub(invoice, 1, separator - 1)
local nextState = ARGV[2]
if ARGV[4] == 'bind' then
    if previous == 'ISSUED' then return 1 end
    if previous == 'cancelled' or previous == 'expired' then return 7 end
    return 6
end
if ARGV[4] then
    nextState = ARGV[4]
    if previous == 'paid' or previous == 'credited' or previous == 'disputed' then
        if nextState == 'cancelled' and previous ~= 'disputed' then
            redis.call('SET', KEYS[2], 'disputed\n' .. ARGV[1], 'KEEPTTL')
            return 5
        end
        if nextState == 'credited' and previous == 'paid' then
            redis.call('SET', KEYS[2], 'credited\n' .. ARGV[1], 'KEEPTTL')
        end
        return 6
    end
    if previous == 'cancelled' then return 7 end
    if previous == 'expired' and ARGV[2] == 'CANCELLED' then
        redis.call('SET', KEYS[2], nextState .. '\n' .. ARGV[1], 'KEEPTTL')
        return 7
    end
end
if previous == ARGV[2] or previous == 'COMPLETED' then
    return 0
end

-- The issued record exists before any callback. Restoring it uses the same SET permission.
redis.call('SET', KEYS[2], nextState .. '\n' .. ARGV[1], 'KEEPTTL')
local written = redis.pcall('XADD', KEYS[1], '*', 'payload', ARGV[3])
if type(written) == 'table' and written.err then
    redis.call('SET', KEYS[2], invoice, 'KEEPTTL')
    return written
end
if ARGV[4] then
    if ARGV[2] == 'COMPLETED' then return 6 end
    return 7
end
return 1
