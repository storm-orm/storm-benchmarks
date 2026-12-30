-- workload: singleRowById
BEGIN

SELECT visit.id, visit.pet_id, visit.visit_date, visit.description
FROM visit
WHERE visit.id = ?

COMMIT

-- workload: joinWithMapping
BEGIN

SELECT pet.id, pet."name", pet.birth_date, pet.type_id, pet.owner_id, "owner".id, "owner".first_name, "owner".last_name, "owner".address, "owner".telephone, "owner".city_id, city.id, city."name"
FROM pet
INNER JOIN "owner" ON "owner".id = pet.owner_id
INNER JOIN city ON city.id = "owner".city_id
WHERE (pet.id > ?) AND (pet.id <= ?)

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

SELECT pet.id, pet."name", pet.birth_date, pet.type_id, pet.owner_id, "owner".id, "owner".first_name, "owner".last_name, "owner".address, "owner".telephone, "owner".city_id, city.id, city."name"
FROM pet
INNER JOIN "owner" ON "owner".id = pet.owner_id
INNER JOIN city ON city.id = "owner".city_id
WHERE pet.id > ?
ORDER BY pet.id ASC
LIMIT 20

COMMIT

-- workload: objectGraph
BEGIN

SELECT "owner".id, "owner".first_name, "owner".last_name, "owner".address, "owner".telephone, "owner".city_id, city.id, city."name"
FROM "owner"
INNER JOIN city ON city.id = "owner".city_id
WHERE "owner".city_id = ?
ORDER BY "owner".id ASC

SELECT pet.id, pet."name", pet.birth_date, pet.type_id, pet.owner_id
FROM pet
WHERE pet.owner_id IN (?, … 49 more)

COMMIT

-- workload: manyToMany
BEGIN

SELECT vet.id, vet.first_name, vet.last_name, vet.city_id, vet_specialty.vet_id, vet_specialty.specialty_id, specialty.id, specialty."name"
FROM vet
LEFT JOIN vet_specialty ON vet.id = vet_specialty.vet_id
LEFT JOIN specialty ON specialty.id = vet_specialty.specialty_id
WHERE vet.city_id = ?
ORDER BY vet.id ASC

COMMIT

-- workload: updateById
BEGIN

SELECT "owner".id, "owner".first_name, "owner".last_name, "owner".address, "owner".telephone, "owner".city_id
FROM "owner"
WHERE "owner".id = ?

UPDATE "owner"
SET telephone=?
WHERE "owner".id = ?

COMMIT

-- workload: batchInsert
BEGIN

INSERT INTO visit (pet_id, visit_date, description)
VALUES (?, ?, ?), … 99 more
RETURNING *

COMMIT

-- workload: multiStatement
BEGIN

INSERT INTO visit (pet_id, visit_date, description)
VALUES (?, ?, ?)
RETURNING *

UPDATE visit
SET description=?
WHERE visit.id = ?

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
