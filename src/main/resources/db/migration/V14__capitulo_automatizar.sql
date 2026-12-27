-- O capítulo 4 (Automatizar tarefas) ocupa c19..c25. Quem já concluiu um contrato antigo equivalente
-- recebe os novos que cobrem o mesmo conteúdo. "Dois produtos" e "Três produtos" saem da trilha;
-- "Funções" (antigo c24) e os contratos c26..c31 passam a ser c26..c32.
update player_contracts set contract_id = 'old-' || contract_id
where contract_id in ('c19', 'c20', 'c21', 'c22', 'c23', 'c24', 'c25', 'c26', 'c27', 'c28', 'c29', 'c30', 'c31');

insert into player_contracts (player_id, contract_id)
select p.player_id, m.novo
from player_contracts p
join (values ('old-c19', 'c19'), ('old-c19', 'c20'), ('old-c21', 'c21'), ('old-c23', 'c22'), ('old-c23', 'c23'),
             ('old-c25', 'c24'), ('old-c25', 'c25'), ('old-c24', 'c26'), ('old-c26', 'c27'), ('old-c27', 'c28'),
             ('old-c28', 'c29'), ('old-c29', 'c30'), ('old-c30', 'c31'), ('old-c31', 'c32')) as m (antigo, novo)
  on p.contract_id = m.antigo;

delete from player_contracts where contract_id like 'old-%';
