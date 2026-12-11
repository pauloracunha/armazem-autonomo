-- Filiais (prestígio): número da filial, faturamento das fechadas e da atual
alter table players add column branch integer not null default 1;
alter table players add column banked_earnings bigint not null default 0;
alter table players add column branch_earnings bigint not null default 0;

-- quem já jogava conta o faturamento dos turnos livres como da filial atual
update players p set branch_earnings = coalesce((select sum(earnings) from shift_records s where s.player_id = p.id), 0);

-- Mutadores ligados na filial atual
create table player_mutators (
    player_id  uuid        not null references players (id) on delete cascade,
    mutator_id varchar(40) not null,
    primary key (player_id, mutator_id)
);
