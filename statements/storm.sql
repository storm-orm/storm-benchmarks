-- workload: singleRowById
SELECT v.id, v.pet_id, v.visit_date, v.description
FROM visit v
WHERE v.id = ?

-- workload: joinWithMapping
SELECT p.id, p.name, p.birth_date, p.type_id, p.owner_id, o.first_name, o.last_name, o.address, o.telephone, o.city_id, c.name
FROM pet p
INNER JOIN owner o ON p.owner_id = o.id
INNER JOIN city c ON o.city_id = c.id
WHERE p.id > ? AND p.id <= ?

-- workload: selectedColumns
SELECT p.name, o.last_name, c.name
FROM pet p
INNER JOIN owner o ON p.owner_id = o.id
INNER JOIN city c ON o.city_id = c.id
WHERE o.city_id = ?

-- workload: dynamic
SELECT p.name, o.last_name, c.name
FROM pet p
INNER JOIN owner o ON p.owner_id = o.id
INNER JOIN city c ON o.city_id = c.id
WHERE o.city_id = ? AND p.birth_date >= ? AND p.type_id = ?

-- workload: keyset
SELECT p.id, p.name, p.birth_date, p.type_id, p.owner_id, o.first_name, o.last_name, o.address, o.telephone, o.city_id, c.name
FROM pet p
INNER JOIN owner o ON p.owner_id = o.id
INNER JOIN city c ON o.city_id = c.id
WHERE p.id > ?
ORDER BY p.id
LIMIT 21

-- workload: objectGraph
SELECT o.id, o.first_name, o.last_name, o.address, o.telephone, o.city_id, c.name
FROM owner o
INNER JOIN city c ON o.city_id = c.id
WHERE o.city_id = ?
ORDER BY o.id

SELECT pv.id, pv.name, pv.birth_date, pv.type_id, pv.owner_id
FROM pet pv
WHERE pv.owner_id = ANY(?)
ORDER BY pv.id

-- workload: manyToMany
SELECT r.c1, r.c2, r.c3, l1.c1, l1.c2
FROM (
  SELECT v.id AS c1, v.first_name AS c2, v.last_name AS c3, v.id AS k1
  FROM vet v
  WHERE v.city_id = ?
) r
LEFT JOIN (
  SELECT vs.vet_id AS k1, vs.specialty_id AS k2
  FROM vet_specialty vs
) t1 ON t1.k1 = r.k1
LEFT JOIN (
  SELECT s.id AS c1, s.name AS c2, s.id AS k1
  FROM specialty s
) l1 ON l1.k1 = t1.k2
ORDER BY r.k1, l1.k1

-- workload: updateById
BEGIN

SELECT o.id, o.first_name, o.last_name, o.address, o.telephone, o.city_id
FROM owner o
WHERE o.id = ?

UPDATE owner
SET telephone = ?
WHERE id = ?

COMMIT

-- workload: batchInsert
BEGIN

INSERT INTO visit (pet_id, visit_date, description)
VALUES (?, ?, ?), … 99 more
RETURNING "id"

COMMIT

-- workload: multiStatement
BEGIN

INSERT INTO visit (pet_id, visit_date, description)
VALUES (?, ?, ?)
RETURNING "id"

UPDATE visit
SET pet_id = ?, visit_date = ?, description = ?
WHERE id = ?

COMMIT

-- workload: graphInsert
BEGIN

INSERT INTO owner (first_name, last_name, address, telephone, city_id)
VALUES (?, ?, ?, ?, ?), … 19 more
RETURNING "id"

INSERT INTO pet (name, birth_date, type_id, owner_id)
VALUES (?, ?, ?, ?), … 19 more
RETURNING "id"

INSERT INTO visit (pet_id, visit_date, description)
VALUES (?, ?, ?), … 19 more
RETURNING "id"

COMMIT
