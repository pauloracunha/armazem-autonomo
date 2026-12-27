-- O capítulo 7 (Trabalhar com dados) ocupa c37..c43 e substitui "Listas" e "Para cada". Quem já os concluiu
-- recebe os contratos novos que cobrem o mesmo conteúdo; "Dividir a frota" já ensinava push.
-- Dois robôs, Trânsito, Dividir a frota e Caminho mais curto passam a ser c44..c47.
update player_contracts set contract_id = 'old-' || contract_id
where contract_id in ('c37', 'c38', 'c39', 'c40', 'c41', 'c42');

insert into player_contracts (player_id, contract_id)
select distinct p.player_id, m.novo
from player_contracts p
join (values ('old-c39', 'c37'), ('old-c39', 'c38'), ('old-c39', 'c39'), ('old-c40', 'c40'), ('old-c40', 'c41'),
             ('old-c41', 'c42'), ('old-c37', 'c44'), ('old-c38', 'c45'), ('old-c41', 'c46'), ('old-c42', 'c47'))
     as m (antigo, novo)
  on p.contract_id = m.antigo;

delete from player_contracts where contract_id like 'old-%';
