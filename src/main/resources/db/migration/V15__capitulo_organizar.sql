-- O capítulo 5 (Organizar código) ocupa c26..c31 e substitui "Funções" (antigo c26): quem já o concluiu
-- recebe os seis contratos novos. Os contratos c27..c32 passam a ser c32..c37.
update player_contracts set contract_id = 'old-' || contract_id
where contract_id in ('c26', 'c27', 'c28', 'c29', 'c30', 'c31', 'c32');

insert into player_contracts (player_id, contract_id)
select p.player_id, m.novo
from player_contracts p
join (values ('old-c26', 'c26'), ('old-c26', 'c27'), ('old-c26', 'c28'), ('old-c26', 'c29'), ('old-c26', 'c30'),
             ('old-c26', 'c31'), ('old-c27', 'c32'), ('old-c28', 'c33'), ('old-c29', 'c34'), ('old-c30', 'c35'),
             ('old-c31', 'c36'), ('old-c32', 'c37')) as m (antigo, novo)
  on p.contract_id = m.antigo;

delete from player_contracts where contract_id like 'old-%';
