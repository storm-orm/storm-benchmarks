-- workload: singleRowById
BEGIN

SELECT visit.id, visit.pet_id, visit.visit_date, visit.description
FROM visit
WHERE visit.id = ?

COMMIT

-- workload: joinWithMapping
BEGIN

SELECT pet.id, pet."name", pet.birth_date, pet.type_id, pet.owner_id
FROM pet
WHERE (pet.id > ?) AND (pet.id <= ?)

SELECT "owner".id, "owner".first_name, "owner".last_name, "owner".address, "owner".telephone, "owner".city_id
FROM "owner"
WHERE "owner".id IN (?, … 99 more)

SELECT city.id, city."name"
FROM city
WHERE city.id IN (?, … 99 more)

COMMIT

-- workload: selectedColumns
BEGIN

SELECT pet."name", "owner".last_name, city."name"
FROM pet
INNER JOIN "owner" ON "owner".id = pet.owner_id
INNER JOIN city ON city.id = "owner".city_id
WHERE "owner".city_id = ?

COMMIT

-- workload: dynamic
BEGIN

SELECT pet."name", "owner".last_name, city."name"
FROM pet
INNER JOIN "owner" ON "owner".id = pet.owner_id
INNER JOIN city ON city.id = "owner".city_id
WHERE ("owner".city_id = ?) AND (pet.birth_date >= ?) AND (pet.type_id = ?)

COMMIT

-- workload: keyset
BEGIN

SELECT pet.id, pet."name", pet.birth_date, pet.type_id, pet.owner_id
FROM pet
WHERE pet.id > ?
ORDER BY pet.id ASC
LIMIT 20

SELECT "owner".id, "owner".first_name, "owner".last_name, "owner".address, "owner".telephone, "owner".city_id
FROM "owner"
WHERE "owner".id IN (?, … 19 more)

SELECT city.id, city."name"
FROM city
WHERE city.id IN (?, … 19 more)

COMMIT

-- workload: objectGraph
BEGIN

SELECT "owner".id, "owner".first_name, "owner".last_name, "owner".address, "owner".telephone, "owner".city_id
FROM "owner"
WHERE "owner".city_id = ?
ORDER BY "owner".id ASC

SELECT city.id, city."name"
FROM city
WHERE city.id = ?

SELECT pet.id, pet."name", pet.birth_date, pet.type_id, pet.owner_id
FROM pet
WHERE pet.owner_id IN (?, … 49 more)

COMMIT

-- workload: manyToMany
BEGIN

SELECT vet.id, vet.first_name, vet.last_name, vet.city_id
FROM vet
WHERE vet.city_id = ?
ORDER BY vet.id ASC

SELECT specialty.id, specialty."name", vet_specialty.vet_id, vet_specialty.specialty_id
FROM specialty
INNER JOIN vet_specialty ON vet_specialty.specialty_id = specialty.id
WHERE vet_specialty.vet_id IN (?, … 49 more)

COMMIT

-- workload: updateById
BEGIN

SELECT "owner".id, "owner".first_name, "owner".last_name, "owner".address, "owner".telephone, "owner".city_id
FROM "owner"
WHERE "owner".id = ?

UPDATE "owner"
SET telephone=?
WHERE id = ?

COMMIT

-- workload: batchInsert
BEGIN

-- 100 times
INSERT INTO visit (pet_id, visit_date, description)
VALUES (?, ?, ?)
RETURNING *

COMMIT

-- workload: multiStatement
BEGIN

INSERT INTO visit (pet_id, visit_date, description)
VALUES (?, ?, ?)
RETURNING *

UPDATE visit
SET description=?
WHERE id = ?

COMMIT

-- workload: graphInsert
BEGIN

INSERT INTO "owner" (first_name, last_name, address, telephone, city_id)
VALUES (?, ?, ?, ?, ?), … 19 more
RETURNING *

INSERT INTO pet ("name", birth_date, type_id, owner_id)
VALUES (?, ?, ?, ?), … 19 more
RETURNING *

INSERT INTO visit (pet_id, visit_date, description)
VALUES (?, ?, ?), … 19 more
RETURNING *

COMMIT
