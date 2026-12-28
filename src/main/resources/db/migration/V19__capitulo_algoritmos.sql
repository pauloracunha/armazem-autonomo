-- Palavras que mudaram para um contrato mais adiante, mas que o jogador já podia usar: continuam liberadas
-- para ele, senão o código do turno livre deixaria de compilar (e os turnos automáticos renderiam zero).
create table player_kept_words (
    player_id uuid        not null references players (id) on delete cascade,
    word      varchar(20) not null,
    primary key (player_id, word)
);

-- pop era do c46 e passa para o c53. Já podia usá-lo quem concluiu o c46 ou estava nele (concluiu o c45).
insert into player_kept_words (player_id, word)
select distinct player_id, 'pop' from player_contracts
where contract_id in ('c45', 'c46');

-- remove, wall, width e height eram do c50 (Caminho mais curto). remove passa para o c54, e as outras vão com a
-- aula para o c56. Já podia usá-las quem concluiu o c50 ou estava nele (concluiu o c49).
insert into player_kept_words (player_id, word)
select distinct p.player_id, w.word
from player_contracts p
cross join (values ('remove'), ('wall'), ('width'), ('height')) as w (word)
where p.contract_id in ('c49', 'c50');

-- O capítulo 9 (Construir algoritmos) ocupa c50..c55: Caminho mais curto passa a ser c56.
-- Os contratos novos não são concedidos.
update player_contracts set contract_id = 'c56' where contract_id = 'c50';
