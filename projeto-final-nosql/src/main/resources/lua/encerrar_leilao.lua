-- Encerramento atômico: apenas uma instância da aplicação consegue encerrar o leilão,
-- e somente se o cronômetro (relógio do próprio Redis) já zerou.
-- KEYS[1] = leilao:{id}:estado
if redis.call('EXISTS', KEYS[1]) == 0 then return {'INEXISTENTE'} end
local st = redis.call('HMGET', KEYS[1], 'status', 'encerra_em', 'qtd_lances')
if st[1] ~= 'ATIVO' then return {'JA_ENCERRADO'} end
local t = redis.call('TIME')
local agora = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
if agora < tonumber(st[2]) then return {'NAO_EXPIRADO', st[2]} end
local status = 'SEM_LANCES'
if tonumber(st[3]) > 0 then status = 'VENDIDO' end
redis.call('HSET', KEYS[1], 'status', status, 'encerrado_em', agora)
return {status, tostring(agora)}
