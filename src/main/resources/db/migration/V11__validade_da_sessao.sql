-- Sessões expiram depois de um tempo sem uso (auth.session-ttl); a faxina diária apaga as vencidas
alter table player_sessions add column last_used_at timestamp with time zone;
update player_sessions set last_used_at = created_at;
alter table player_sessions alter column last_used_at set not null;
create index player_sessions_last_used on player_sessions (last_used_at);
