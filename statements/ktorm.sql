-- workload: singleRowById
select visit.id as visit_id, visit.pet_id as visit_pet_id, visit.visit_date as visit_visit_date, visit.description as visit_description
from visit
where visit.id = ?
limit ?

-- workload: joinWithMapping
select pet.id as pet_id, pet."name" as pet_name, pet.birth_date as pet_birth_date, pet.type_id as pet_type_id, pet.owner_id as pet_owner_id, _ref0.id as _ref0_id, _ref0.first_name as _ref0_first_name, _ref0.last_name as _ref0_last_name, _ref0.address as _ref0_address, _ref0.telephone as _ref0_telephone, _ref0.city_id as _ref0_city_id, _ref1.id as _ref1_id, _ref1."name" as _ref1_name
from pet
left join "owner" as _ref0 on pet.owner_id = _ref0.id
left join city as _ref1 on _ref0.city_id = _ref1.id
where (pet.id > ?) and (pet.id <= ?)

-- workload: selectedColumns
select pet."name" as pet_name, "owner".last_name as owner_last_name, city."name" as city_name
from pet
inner join "owner" on pet.owner_id = "owner".id
inner join city on "owner".city_id = city.id
where "owner".city_id = ?

-- workload: dynamic
select pet."name" as pet_name, "owner".last_name as owner_last_name, city."name" as city_name
from pet
inner join "owner" on pet.owner_id = "owner".id
inner join city on "owner".city_id = city.id
where (("owner".city_id = ?) and (pet.birth_date >= ?)) and (pet.type_id = ?)

-- workload: keyset
select pet.id as pet_id, pet."name" as pet_name, pet.birth_date as pet_birth_date, pet.type_id as pet_type_id, pet.owner_id as pet_owner_id, _ref0.id as _ref0_id, _ref0.first_name as _ref0_first_name, _ref0.last_name as _ref0_last_name, _ref0.address as _ref0_address, _ref0.telephone as _ref0_telephone, _ref0.city_id as _ref0_city_id, _ref1.id as _ref1_id, _ref1."name" as _ref1_name
from pet
left join "owner" as _ref0 on pet.owner_id = _ref0.id
left join city as _ref1 on _ref0.city_id = _ref1.id
where pet.id > ?
order by pet.id
limit ?

-- workload: objectGraph
select "owner".id as owner_id, "owner".first_name as owner_first_name, "owner".last_name as owner_last_name, "owner".address as owner_address, "owner".telephone as owner_telephone, "owner".city_id as owner_city_id, _ref0.id as _ref0_id, _ref0."name" as _ref0_name
from "owner"
left join city as _ref0 on "owner".city_id = _ref0.id
where "owner".city_id = ?
order by "owner".id

select pet.id as pet_id, pet."name" as pet_name, pet.birth_date as pet_birth_date, pet.type_id as pet_type_id, pet.owner_id as pet_owner_id
from pet
where pet.owner_id in (?, … 49 more)

-- workload: manyToMany
select vet.id as vet_id, vet.first_name as vet_first_name, vet.last_name as vet_last_name, vet.city_id as vet_city_id, specialty.id as specialty_id, specialty."name" as specialty_name
from vet
left join vet_specialty on vet_specialty.vet_id = vet.id
left join specialty on specialty.id = vet_specialty.specialty_id
where vet.city_id = ?
order by vet.id

-- workload: updateById
BEGIN

select "owner".id as owner_id, "owner".first_name as owner_first_name, "owner".last_name as owner_last_name, "owner".address as owner_address, "owner".telephone as owner_telephone, "owner".city_id as owner_city_id
from "owner"
where "owner".id = ?
limit ?

update "owner"
set telephone = ?
where "owner".id = ?

COMMIT

-- workload: batchInsert
BEGIN

insert into visit (pet_id, visit_date, description)
values (?, ?, ?), … 99 more
returning id

COMMIT

-- workload: multiStatement
BEGIN

insert into visit (pet_id, visit_date, description)
values (?, ?, ?)
RETURNING *

update visit
set description = ?
where visit.id = ?

COMMIT

-- workload: graphInsert
BEGIN

insert into "owner" (first_name, last_name, address, telephone, city_id)
values (?, ?, ?, ?, ?), … 19 more
returning id

insert into pet ("name", birth_date, type_id, owner_id)
values (?, ?, ?, ?), … 19 more
returning id

insert into visit (pet_id, visit_date, description)
values (?, ?, ?), … 19 more
returning id

COMMIT
