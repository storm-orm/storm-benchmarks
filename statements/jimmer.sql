-- workload: singleRowById
select tb_1_.ID, tb_1_.PET_ID, tb_1_.VISIT_DATE, tb_1_.DESCRIPTION
from VISIT tb_1_
where tb_1_.ID = ?

-- workload: joinWithMapping
select tb_1_.ID, tb_1_.NAME, tb_1_.BIRTH_DATE, tb_1_.TYPE_ID, tb_2_.ID, tb_2_.FIRST_NAME, tb_2_.LAST_NAME, tb_2_.ADDRESS, tb_2_.TELEPHONE, tb_3_.ID, tb_3_.NAME
from PET tb_1_
inner join OWNER tb_2_ on tb_1_.OWNER_ID = tb_2_.ID
inner join CITY tb_3_ on tb_2_.CITY_ID = tb_3_.ID
where tb_1_.ID > ? and tb_1_.ID <= ?

-- workload: selectedColumns
select tb_1_.NAME, tb_2_.LAST_NAME, tb_3_.NAME
from PET tb_1_
inner join OWNER tb_2_ on tb_1_.OWNER_ID = tb_2_.ID
inner join CITY tb_3_ on tb_2_.CITY_ID = tb_3_.ID
where tb_2_.CITY_ID = ?

-- workload: dynamic
select tb_1_.NAME, tb_2_.LAST_NAME, tb_3_.NAME
from PET tb_1_
inner join OWNER tb_2_ on tb_1_.OWNER_ID = tb_2_.ID
inner join CITY tb_3_ on tb_2_.CITY_ID = tb_3_.ID
where tb_2_.CITY_ID = ? and tb_1_.BIRTH_DATE >= ? and tb_1_.TYPE_ID = ?

-- workload: keyset
select tb_1_.ID, tb_1_.NAME, tb_1_.BIRTH_DATE, tb_1_.TYPE_ID, tb_2_.ID, tb_2_.FIRST_NAME, tb_2_.LAST_NAME, tb_2_.ADDRESS, tb_2_.TELEPHONE, tb_3_.ID, tb_3_.NAME
from PET tb_1_
inner join OWNER tb_2_ on tb_1_.OWNER_ID = tb_2_.ID
inner join CITY tb_3_ on tb_2_.CITY_ID = tb_3_.ID
where tb_1_.ID > ?
order by tb_1_.ID asc
limit ?

-- workload: objectGraph
select tb_1_.ID, tb_1_.FIRST_NAME, tb_1_.LAST_NAME, tb_1_.ADDRESS, tb_1_.TELEPHONE, tb_2_.ID, tb_2_.NAME
from OWNER tb_1_
inner join CITY tb_2_ on tb_1_.CITY_ID = tb_2_.ID
where tb_1_.CITY_ID = ?
order by tb_1_.ID asc

-- 4 times
select tb_1_.OWNER_ID, tb_1_.ID, tb_1_.NAME, tb_1_.BIRTH_DATE, tb_1_.TYPE_ID
from PET tb_1_
where tb_1_.OWNER_ID = any(?)

-- workload: manyToMany
select tb_1_.ID, tb_1_.FIRST_NAME, tb_1_.LAST_NAME
from VET tb_1_
where tb_1_.CITY_ID = ?
order by tb_1_.ID asc

-- 4 times
select tb_2_.vet_id, tb_1_.ID, tb_1_.NAME
from SPECIALTY tb_1_
inner join vet_specialty tb_2_ on tb_1_.ID = tb_2_.specialty_id
where tb_2_.vet_id = any(?)

-- workload: updateById
BEGIN

select tb_1_.ID, tb_1_.FIRST_NAME, tb_1_.LAST_NAME, tb_1_.ADDRESS, tb_1_.TELEPHONE, tb_1_.CITY_ID
from OWNER tb_1_
where tb_1_.ID = ?

update OWNER
set TELEPHONE = ?
where ID = ?

COMMIT

-- workload: batchInsert
BEGIN

-- 100 times
insert into VISIT(PET_ID, VISIT_DATE, DESCRIPTION)
values(?, ?, ?)
returning ID

COMMIT

-- workload: multiStatement
BEGIN

insert into VISIT(PET_ID, VISIT_DATE, DESCRIPTION)
values(?, ?, ?)
returning ID

update VISIT
set DESCRIPTION = ?
where ID = ?

COMMIT

-- workload: graphInsert
BEGIN

-- 20 times
insert into OWNER(FIRST_NAME, LAST_NAME, ADDRESS, TELEPHONE, CITY_ID)
values(?, ?, ?, ?, ?)
returning ID

-- 20 times
insert into PET(NAME, BIRTH_DATE, TYPE_ID, OWNER_ID)
values(?, ?, ?, ?)
returning ID

-- 20 times
insert into VISIT(PET_ID, VISIT_DATE, DESCRIPTION)
values(?, ?, ?)
returning ID

COMMIT
