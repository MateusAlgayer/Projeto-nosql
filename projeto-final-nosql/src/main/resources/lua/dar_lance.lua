-- RD02: read-modify-write atômico de um lance.
-- O Redis executa o script inteiro de forma serializada no nó dono da chave,
-- garantindo ordem total entre os lances do mesmo leilão.
-- KEYS[1] = leilao:{id}:estado  (hash)
-- KEYS[2] = leilao:{id}:ranking (sorted set)
-- KEYS[3] = leilao:{id}:lances  (hash lance -> "usuario|valor|epoch_ms")
-- As três chaves compartilham a hash tag {id}, ou seja, o mesmo slot no Redis Cluster.
-- ARGV[1] = usuario_id, ARGV[2] = valor em centavos, ARGV[3] = extensão do cronômetro (ms)
local function cents(s) return math.floor(tonumber(s) * 100 + 0.5) end
local function money(c) return string.format('%d.%02d', math.floor(c / 100), c % 100) end

if redis.call('EXISTS', KEYS[1]) == 0 then return {'ERRO', 'LEILAO_INEXISTENTE'} end
local st = redis.call('HMGET', KEYS[1], 'status', 'encerra_em', 'maior_lance', 'incremento',
                      'qtd_lances', 'vendedor_id', 'lider_id', 'lance_inicial', 'carta_id')
local t = redis.call('TIME')
local agora = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
local encerra = tonumber(st[2])

if st[1] ~= 'ATIVO' or agora >= encerra then return {'ERRO', 'LEILAO_ENCERRADO'} end
if st[6] == ARGV[1] then return {'ERRO', 'VENDEDOR_NAO_PODE_DAR_LANCE'} end
if st[7] == ARGV[1] then return {'ERRO', 'USUARIO_JA_LIDERA'} end

local qtd = tonumber(st[5])
local incremento = cents(st[4])
local minimo
if qtd == 0 then minimo = cents(st[8]) else minimo = cents(st[3]) + incremento end
local valor = tonumber(ARGV[2])
if valor < minimo then return {'ERRO', 'LANCE_ABAIXO_DO_MINIMO', money(minimo)} end

qtd = qtd + 1
local novo_encerra = encerra + tonumber(ARGV[3])
local lance = 'lance:' .. string.format('%03d', qtd)
redis.call('HSET', KEYS[1], 'maior_lance', money(valor), 'lider_id', ARGV[1],
           'qtd_lances', qtd, 'encerra_em', novo_encerra)
redis.call('ZADD', KEYS[2], money(valor), lance)
redis.call('HSET', KEYS[3], lance, ARGV[1] .. '|' .. money(valor) .. '|' .. agora)
return {'OK', lance, money(valor), tostring(novo_encerra), tostring(agora),
        money(valor + incremento), tostring(qtd), st[9]}
