-- O capítulo 6 (Encontrar erros) entra como c32..c36. Os contratos c32..c37 passam a ser c37..c42.
update player_contracts set contract_id = 'old-' || contract_id
where contract_id in ('c32', 'c33', 'c34', 'c35', 'c36', 'c37');

insert into player_contracts (player_id, contract_id)
select p.player_id, m.novo
from player_contracts p
join (values ('old-c32', 'c37'), ('old-c33', 'c38'), ('old-c34', 'c39'), ('old-c35', 'c40'), ('old-c36', 'c41'),
             ('old-c37', 'c42')) as m (antigo, novo)
  on p.contract_id = m.antigo;

delete from player_contracts where contract_id like 'old-%';
