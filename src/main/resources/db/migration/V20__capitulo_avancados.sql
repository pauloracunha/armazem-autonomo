-- O capítulo 10 (Resolver problemas avançados) ocupa c56..c60 e substitui "Caminho mais curto" (o c56 provisório).
-- Quem o concluiu já fez matriz, vizinhos, visitados e busca em largura: recebe as quatro aulas, sem pagar de novo.
-- O chefão (c60) não é concedido. wall, width e height continuam no c56, então ninguém perde palavras.
insert into player_contracts (player_id, contract_id)
select p.player_id, n.novo
from player_contracts p
cross join (values ('c57'), ('c58'), ('c59')) as n (novo)
where p.contract_id = 'c56';
