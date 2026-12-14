-- Módulos que o jogador já teve em alguma filial: as funções deles continuam compilando
create table player_learned_modules (
    player_id uuid        not null references players (id) on delete cascade,
    module_id varchar(40) not null,
    primary key (player_id, module_id)
);

-- o que cada jogador tem agora
insert into player_learned_modules (player_id, module_id)
select player_id, upgrade_id from player_upgrades
where upgrade_id in ('scanner', 'gps', 'radar', 'inventario', 'despacho', 'garra-2');

insert into player_learned_modules (player_id, module_id)
select player_id, case mutator_id when 'quebra' then 'manutencao' else 'composto' end from player_mutators
where mutator_id in ('quebra', 'composto');

-- quem já abriu filial perdeu a caçamba e pode ter jogado com os mutadores numa filial fechada:
-- o histórico não foi guardado, então essas funções ficam liberadas para todos eles
insert into player_learned_modules (player_id, module_id)
select p.id, m.module_id from players p
cross join (values ('garra-2'), ('manutencao'), ('composto')) as m (module_id)
where p.branch > 1
  and not exists (select 1 from player_learned_modules l where l.player_id = p.id and l.module_id = m.module_id);
