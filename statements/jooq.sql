-- workload: singleRowById
select "visit"."id", "visit"."pet_id", "visit"."visit_date", "visit"."description"
from "visit"
where "visit"."id" = ?

-- workload: joinWithMapping
select "pet"."id", "pet"."name", "pet"."birth_date", "pet"."type_id", row ("owner"."id", "owner"."first_name", "owner"."last_name", "owner"."address", "owner"."telephone", row ("city"."id", "city"."name")) as "nested"
from "pet"
join "owner" on "pet"."owner_id" = "owner"."id"
join "city" on "owner"."city_id" = "city"."id"
where ("pet"."id" > ? and "pet"."id" <= ?)

-- workload: selectedColumns
select "pet"."name", "owner"."last_name", "city"."name"
from "pet"
join "owner" on "pet"."owner_id" = "owner"."id"
join "city" on "owner"."city_id" = "city"."id"
where "owner"."city_id" = ?

-- workload: dynamic
select "pet"."name", "owner"."last_name", "city"."name"
from "pet"
join "owner" on "pet"."owner_id" = "owner"."id"
join "city" on "owner"."city_id" = "city"."id"
where ("owner"."city_id" = ? and "pet"."birth_date" >= cast(? as date) and "pet"."type_id" = ?)

-- workload: keyset
select "pet"."id", "pet"."name", "pet"."birth_date", "pet"."type_id", row ("owner"."id", "owner"."first_name", "owner"."last_name", "owner"."address", "owner"."telephone", row ("city"."id", "city"."name")) as "nested"
from "pet"
join "owner" on "pet"."owner_id" = "owner"."id"
join "city" on "owner"."city_id" = "city"."id"
where "pet"."id" > ?
order by "pet"."id"
fetch next 20 rows only

-- workload: objectGraph
select "owner"."id", "owner"."first_name", "owner"."last_name", "owner"."address", "owner"."telephone", "city"."id", "city"."name", (
  select coalesce(jsonb_agg(jsonb_build_array(t."v0", t."v1", t."v2", t."v3")), jsonb_build_array())
  from (
    select "pet"."id" as "v0", "pet"."name" as "v1", "pet"."birth_date" as "v2", "pet"."type_id" as "v3"
    from "pet"
    where "pet"."owner_id" = "owner"."id"
  ) as t
)
from "owner"
join "city" on "owner"."city_id" = "city"."id"
where "owner"."city_id" = ?
order by "owner"."id"

-- workload: manyToMany
select "vet"."id", "vet"."first_name", "vet"."last_name", (
  select coalesce(jsonb_agg(jsonb_build_array(t."v0", t."v1")), jsonb_build_array())
  from (
    select "specialty"."id" as "v0", "specialty"."name" as "v1"
    from "vet_specialty"
    join "specialty" on "vet_specialty"."specialty_id" = "specialty"."id"
    where "vet_specialty"."vet_id" = "vet"."id"
  ) as t
)
from "vet"
where "vet"."city_id" = ?
order by "vet"."id"

-- workload: updateById
SHOW TRANSACTION ISOLATION LEVEL

BEGIN

select "owner"."id", "owner"."first_name", "owner"."last_name", "owner"."address", "owner"."telephone", "owner"."city_id"
from "owner"
where "owner"."id" = ?

update "owner"
set "telephone" = ?
where "owner"."id" = ?

COMMIT

-- workload: batchInsert
SHOW TRANSACTION ISOLATION LEVEL

BEGIN

insert into "visit" ("pet_id", "visit_date", "description")
values (?, cast(? as date), ?), … 99 more
returning "visit"."id"

COMMIT

-- workload: multiStatement
SHOW TRANSACTION ISOLATION LEVEL

BEGIN

insert into "visit" ("pet_id", "visit_date", "description")
values (?, cast(? as date), ?)
returning "visit"."id"

update "visit"
set "description" = ?
where "visit"."id" = ?

COMMIT

-- workload: graphInsert
SHOW TRANSACTION ISOLATION LEVEL

BEGIN

insert into "owner" ("first_name", "last_name", "address", "telephone", "city_id")
values (?, ?, ?, ?, ?), … 19 more
returning "owner"."id"

insert into "pet" ("name", "birth_date", "type_id", "owner_id")
values (?, cast(? as date), ?, ?), … 19 more
returning "pet"."id"

insert into "visit" ("pet_id", "visit_date", "description")
values (?, cast(? as date), ?), … 19 more
returning "visit"."id"

COMMIT
