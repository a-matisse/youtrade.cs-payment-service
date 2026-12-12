local invoice = redis.call('GET', KEYS[2])
if not invoice then
    return 2
end

local separator = string.find(invoice, '\n', 1, true)
if not separator or string.sub(invoice, separator + 1) ~= ARGV[1] then
    return 3
end

local previous = string.sub(invoice, 1, separator - 1)
if previous == ARGV[2] or previous == 'COMPLETED' then
    return 0
end

-- The issued record exists before any callback. Restoring it uses the same SET permission.
redis.call('SET', KEYS[2], ARGV[2] .. '\n' .. ARGV[1], 'KEEPTTL')
local written = redis.pcall('XADD', KEYS[1], '*', 'payload', ARGV[3])
if type(written) == 'table' and written.err then
    redis.call('SET', KEYS[2], invoice, 'KEEPTTL')
    return written
end
return 1
