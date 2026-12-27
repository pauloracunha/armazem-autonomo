-- O capítulo 3 (Tomar decisões) entra como c12..c18 e substitui "Norte e sul" (antigo c12).
-- Os contratos c13..c25 passam a ser c19..c31.
delete from player_contracts where contract_id = 'c12';

update player_contracts set contract_id = 'old-' || contract_id
where contract_id in ('c13', 'c14', 'c15', 'c16', 'c17', 'c18', 'c19', 'c20', 'c21', 'c22', 'c23', 'c24', 'c25');

update player_contracts set contract_id = 'c' || lpad((substring(contract_id from 6)::int + 6)::text, 2, '0')
where contract_id like 'old-c%';
