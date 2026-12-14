-- Login com Google: o jogador pode ser vinculado a uma conta Google (sub = id estável da conta)
alter table players add column google_sub varchar(255);
alter table players add column google_email varchar(320);
alter table players add column google_name varchar(200);
create unique index players_google_sub on players (google_sub);

-- Sessões de quem entrou com Google: só o hash SHA-256 do token fica no banco
create table player_sessions (
    token_hash varchar(64)              not null primary key,
    player_id  uuid                     not null references players (id) on delete cascade,
    created_at timestamp with time zone not null
);
create index player_sessions_player on player_sessions (player_id);
