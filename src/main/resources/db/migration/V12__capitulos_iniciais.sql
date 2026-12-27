-- A trilha ganhou sete aulas depois de "Caminho de volta" (c04).
-- Os contratos antigos c05..c18 passam a ser c12..c25.
update player_contracts set contract_id = 'old-' || contract_id
where contract_id in ('c05', 'c06', 'c07', 'c08', 'c09', 'c10', 'c11', 'c12', 'c13', 'c14', 'c15', 'c16', 'c17', 'c18');

update player_contracts set contract_id = 'c' || lpad((substring(contract_id from 6)::int + 7)::text, 2, '0')
where contract_id like 'old-c%';
