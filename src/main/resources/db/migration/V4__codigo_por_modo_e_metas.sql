-- Contratos e turnos livres têm mapas diferentes: cada modo guarda o próprio código.
alter table players add column contract_code varchar(20000) not null default '';

create table player_contract_scripts (
    player_id uuid not null references players (id) on delete cascade,
    slot      integer not null,
    code      varchar(20000) not null,
    primary key (player_id, slot)
);

-- quem já jogava segue com o código atual também na trilha
update players set contract_code = coalesce(code, '');
insert into player_contract_scripts (player_id, slot, code)
select player_id, slot, code from player_robot_scripts;

-- meta opcional do turno livre
alter table shift_records add column goal_achieved boolean not null default false;
