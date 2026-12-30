-- workload: singleRowById
SELECT id, pet_id, visit_date, description
FROM visit
WHERE id = ?

-- workload: joinWithMapping
SELECT p.id, p.name, p.birth_date, p.type_id, o.id, o.first_name, o.last_name, o.address, o.telephone, c.id, c.name
FROM pet p
JOIN owner o ON p.owner_id = o.id
JOIN city c ON o.city_id = c.id
WHERE p.id > ? AND p.id <= ?

-- workload: selectedColumns
SELECT p.name, o.last_name, c.name
FROM pet p
JOIN owner o ON p.owner_id = o.id
JOIN city c ON o.city_id = c.id
WHERE o.city_id = ?

-- workload: dynamic
SELECT p.name, o.last_name, c.name
FROM pet p
JOIN owner o ON p.owner_id = o.id
JOIN city c ON o.city_id = c.id
WHERE o.city_id = ? AND p.birth_date >= ? AND p.type_id = ?

-- workload: keyset
SELECT p.id, p.name, p.birth_date, p.type_id, o.id, o.first_name, o.last_name, o.address, o.telephone, c.id, c.name
FROM pet p
JOIN owner o ON p.owner_id = o.id
JOIN city c ON o.city_id = c.id
WHERE p.id > ?
ORDER BY p.id
LIMIT 20

-- workload: objectGraph
SELECT o.id, o.first_name, o.last_name, o.address, o.telephone, c.id, c.name
FROM owner o
JOIN city c ON o.city_id = c.id
WHERE o.city_id = ?
ORDER BY o.id

SELECT id, name, birth_date, type_id, owner_id
FROM pet
WHERE owner_id = ANY (?)
ORDER BY id

-- workload: manyToMany
SELECT v.id, v.first_name, v.last_name, s.id, s.name
FROM vet v
LEFT JOIN vet_specialty vs ON vs.vet_id = v.id
LEFT JOIN specialty s ON s.id = vs.specialty_id
WHERE v.city_id = ?
ORDER BY v.id, s.id

-- workload: updateById
BEGIN

SELECT id, first_name, last_name, address, telephone, city_id
FROM owner
WHERE id = ?

UPDATE owner
SET telephone = ?
WHERE id = ?

COMMIT

-- workload: batchInsert
BEGIN

INSERT INTO visit (pet_id, visit_date, description)
VALUES (?, ?, ?), … 99 more
RETURNING id

COMMIT

-- workload: multiStatement
BEGIN

INSERT INTO visit (pet_id, visit_date, description)
VALUES (?, ?, ?)
RETURNING *

UPDATE visit
SET description = ?
WHERE id = ?

COMMIT

-- workload: graphInsert
BEGIN

INSERT INTO owner (first_name, last_name, address, telephone, city_id)
VALUES (?, ?, ?, ?, ?), … 19 more
RETURNING id

INSERT INTO pet (name, birth_date, type_id, owner_id)
VALUES (?, ?, ?, ?), … 19 more
RETURNING id

INSERT INTO visit (pet_id, visit_date, description)
VALUES (?, ?, ?), … 19 more
RETURNING id

COMMIT
