-- Contratos guiados concluídos (trilha de aprendizado)
create table player_contracts (
    player_id   uuid        not null references players (id) on delete cascade,
    contract_id varchar(20) not null,
    primary key (player_id, contract_id)
);
