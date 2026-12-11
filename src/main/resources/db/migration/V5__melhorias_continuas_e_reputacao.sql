-- Níveis das melhorias contínuas (compráveis para sempre)
create table player_upgrade_levels (
    player_id  uuid        not null references players (id) on delete cascade,
    upgrade_id varchar(40) not null,
    level      integer     not null,
    primary key (player_id, upgrade_id)
);

-- Experiência das entregas: define o nível do armazém
alter table players add column xp bigint not null default 0;
