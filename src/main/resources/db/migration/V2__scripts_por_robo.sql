-- Script próprio de cada robô (o script comum continua em players.code)
create table player_robot_scripts (
    player_id uuid           not null references players (id) on delete cascade,
    slot      integer        not null,
    code      varchar(20000) not null,
    primary key (player_id, slot)
);
