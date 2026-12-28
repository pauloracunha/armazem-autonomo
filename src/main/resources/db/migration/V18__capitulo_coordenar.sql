-- O capítulo 8 (Coordenar robôs) ocupa c44..c49. Quem concluiu as aulas antigas recebe as equivalentes:
-- Dois robôs → Duas cabines e Uma equipe; Dividir a frota → Distribuir cartas; Trânsito → Vez de passar.
-- Caminho mais curto passa a ser c50. Pedido disputado (c48) e o chefão (c49) não são concedidos.
update player_contracts set contract_id = 'old-' || contract_id
where contract_id in ('c44', 'c45', 'c46', 'c47');

insert into player_contracts (player_id, contract_id)
select p.player_id, m.novo
from player_contracts p
join (values ('old-c44', 'c44'), ('old-c44', 'c45'), ('old-c46', 'c46'), ('old-c45', 'c47'), ('old-c47', 'c50'))
     as m (antigo, novo)
  on p.contract_id = m.antigo;

delete from player_contracts where contract_id like 'old-%';
