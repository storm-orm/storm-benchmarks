-- workload: singleRowById
select v1_0.id,v1_0.description,v1_0.pet_id,v1_0.visit_date
from visit v1_0
where v1_0.id=?

-- workload: joinWithMapping
select p1_0.id,p1_0.birth_date,p1_0.name,o1_0.id,o1_0.address,c1_0.id,c1_0.name,o1_0.first_name,o1_0.last_name,o1_0.telephone,p1_0.type_id
from pet p1_0
join owner o1_0 on o1_0.id=p1_0.owner_id
join city c1_0 on c1_0.id=o1_0.city_id
where p1_0.id>? and p1_0.id<=?

-- workload: selectedColumns
select p1_0.name,o1_0.last_name,c1_0.name
from pet p1_0
join owner o1_0 on o1_0.id=p1_0.owner_id
join city c1_0 on c1_0.id=o1_0.city_id
where c1_0.id=?

-- workload: dynamic
select p1_0.name,o1_0.last_name,c1_0.name
from pet p1_0
join owner o1_0 on o1_0.id=p1_0.owner_id
join city c1_0 on c1_0.id=o1_0.city_id
where c1_0.id=? and p1_0.birth_date>=? and p1_0.type_id=?

-- workload: keyset
select p1_0.id,p1_0.birth_date,p1_0.name,o1_0.id,o1_0.address,c1_0.id,c1_0.name,o1_0.first_name,o1_0.last_name,o1_0.telephone,p1_0.type_id
from pet p1_0
join owner o1_0 on o1_0.id=p1_0.owner_id
join city c1_0 on c1_0.id=o1_0.city_id
where p1_0.id>?
order by p1_0.id
fetch first 20 rows only

-- workload: objectGraph
select o1_0.id,o1_0.address,c1_0.id,c1_0.name,o1_0.first_name,o1_0.last_name,p1_0.owner_id,p1_0.id,p1_0.birth_date,p1_0.name,p1_0.type_id,o1_0.telephone
from owner o1_0
join pet p1_0 on o1_0.id=p1_0.owner_id
join city c1_0 on c1_0.id=o1_0.city_id
where c1_0.id=?
order by o1_0.id

-- workload: manyToMany
select v1_0.id,v1_0.city_id,v1_0.first_name,v1_0.last_name,s1_0.vet_id,s1_1.id,s1_1.name
from vet v1_0
left join vet_specialty s1_0 on v1_0.id=s1_0.vet_id
left join specialty s1_1 on s1_1.id=s1_0.specialty_id
where v1_0.city_id=?
order by v1_0.id

-- workload: updateById
BEGIN

select o1_0.id,o1_0.address,o1_0.city_id,o1_0.first_name,o1_0.last_name,o1_0.telephone
from owner o1_0
where o1_0.id=?

update owner
set telephone=?
where id=?

COMMIT

-- workload: batchInsert
BEGIN

-- 2 times
select nextval('visit_seq')

-- 100 times
insert into visit (description,pet_id,visit_date,id)
values (?,?,?,?)

COMMIT

-- workload: multiStatement
BEGIN

insert into visit (description,pet_id,visit_date,id)
values (?,?,?,?)

update visit
set description=?,pet_id=?,visit_date=?
where id=?

COMMIT

-- workload: graphInsert
BEGIN

select nextval('visit_seq')

select nextval('owner_seq')

select nextval('pet_seq')

-- 20 times
insert into owner (address,city_id,first_name,last_name,telephone,id)
values (?,?,?,?,?,?)

-- 20 times
insert into pet (birth_date,name,owner_id,type_id,id)
values (?,?,?,?,?)

-- 20 times
insert into visit (description,pet_id,visit_date,id)
values (?,?,?,?)

COMMIT
