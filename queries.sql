-- search products by category, price and rating
-- URL: /products
SELECT p.p_id, p.p_name, p.img_url, p.price, p.stars, p.bestseller, c.c_name
FROM product p JOIN category c ON p.c_id = c.c_id
WHERE c.c_id=? AND p.price BETWEEN ? AND ? AND p.stars >= ?
ORDER BY p.stars DESC, p.price ASC
LIMIT ?;

-- claim an item from a friend's list
-- URL: /lists/{id}/view
INSERT INTO gift (i_id, giver)
SELECT i.i_id, ?
FROM item i JOIN wishlist w ON i.w_id = w.w_id
WHERE i.i_id = ? AND w.wisher <> ?;

-- mark a claimed item as bought
-- URL: /lists/{id}/view, /budget
UPDATE gift
SET bought = 1
WHERE i_id = ? AND giver = ?;

-- unclaim an item
-- URL: /lists/{id}/view, /budget
DELETE
FROM gift
WHERE i_id = ? AND giver = ?;

-- add a product to your wishlist
-- URL: /products, /lists, /finder
INSERT INTO item (p_id, w_id, priority)
SELECT ?, w.w_id, ?
FROM wishlist w
WHERE w.w_id = ? AND w.wisher = ?;

-- view a list without showing its owner who claimed what
-- URL: /lists/{id}/view
SELECT i.i_id, p.p_name, p.img_url, p.price, i.priority, i.note, u.u_name, g.bought
FROM item i JOIN wishlist w ON i.w_id = w.w_id
JOIN product p ON i.p_id = p.p_id
LEFT JOIN gift g ON i.i_id = g.i_id AND w.wisher <> ?
LEFT JOIN user u ON g.giver = u.u_id
WHERE i.w_id = ?
ORDER BY i.i_id;

-- total you're spending on each person you're buying for
-- URL: /budget
SELECT receiver.u_id, receiver.u_name, SUM(p.price) AS total_price, COUNT(*) AS item_count, giver.budget AS budget
FROM gift g JOIN item i ON g.i_id = i.i_id
JOIN product p ON i.p_id = p.p_id
JOIN wishlist w ON i.w_id = w.w_id
JOIN user receiver ON w.wisher = receiver.u_id
JOIN user giver ON g.giver = giver.u_id
WHERE g.giver = ?
GROUP BY receiver.u_id, receiver.u_name, giver.budget
ORDER BY total_price DESC;

-- each member's list value and unclaimed items in a group
-- URL: /groups/{id}
SELECT u.u_id, u.u_name, SUM(p.price) AS total_value, COUNT(i.i_id)-COUNT(g.i_id) AS unclaimed_items
FROM user_group ug JOIN user u ON ug.u_id = u.u_id
JOIN wishlist w on w.wisher = u.u_id AND w.g_id = ug.g_id
JOIN item i ON i.w_id = w.w_id
JOIN product p ON i.p_id = p.p_id
LEFT JOIN gift g on g.i_id = i.i_id
WHERE ug.g_id = ?
GROUP BY u.u_id, u.u_name;

-- Log in and sign up

-- look up a user by username to check their password at login
-- URL: /login (POST)
select * from user where u_name = ?;

-- create an account; the password is stored as a bcrypt hash
-- URL: /register (POST)
insert into user (u_name, password, f_name, l_name, budget) values (?, ?, ?, ?, ?);


-- Groups

-- your groups, with member count and whether names have been drawn
-- URL: /groups, /lists
SELECT g.g_id, g.g_name, g.g_code, g.exchange_date, DATEDIFF(g.exchange_date, CURDATE()) AS days_left, COUNT(DISTINCT everyone.u_id) AS member_count, (SELECT COUNT(*) FROM pair p WHERE p.g_id = g.g_id) AS pair_count
FROM user_group mine
JOIN giftgroup g ON g.g_id = mine.g_id
JOIN user_group everyone ON everyone.g_id = g.g_id
WHERE mine.u_id = ?
GROUP BY g.g_id, g.g_name, g.g_code, g.exchange_date
ORDER BY g.exchange_date, g.g_name;

-- the members of each of your groups (for the avatars on each card)
-- URL: /groups
SELECT ug.g_id, u.u_id, u.f_name, u.l_name
FROM user_group ug
JOIN user u ON u.u_id = ug.u_id
WHERE ug.g_id IN (SELECT g_id FROM user_group WHERE u_id = ?)
ORDER BY ug.g_id, u.f_name, u.l_name;

-- make sure a new invite code is not already taken
-- URL: /groups (POST)
SELECT 1
FROM giftgroup
WHERE g_code = ?;

-- create a group
-- URL: /groups (POST)
INSERT INTO giftgroup (g_name, g_code, exchange_date)
VALUES (?, ?, ?);

-- add the creator to their new group
-- URL: /groups (POST)
INSERT INTO user_group (u_id, g_id)
VALUES (?, ?);

-- find a group by its invite code
-- URL: /groups/join (POST)
SELECT g_id
FROM giftgroup
WHERE g_code = ?;

-- join a group (skipped if already a member)
-- URL: /groups/join (POST)
INSERT IGNORE INTO user_group (u_id, g_id)
VALUES (?, ?);

-- check the user is in a group before showing or changing anything in it
-- URL: /groups/{id}, /groups/{id}/santa, /lists, /lists/{id}/view
SELECT 1
FROM user_group
WHERE u_id = ? AND g_id = ?;

-- a group's name, invite code and days until the exchange
-- URL: /groups/{id}, /groups/{id}/santa
SELECT g_id, g_name, g_code, exchange_date, DATEDIFF(exchange_date, CURDATE()) AS days_left
FROM giftgroup
WHERE g_id = ?;

-- each member's item count, unclaimed items and list value (join + aggregation)
-- URL: /groups/{id}
SELECT u.u_id, u.f_name, u.l_name, MIN(w.w_id) AS w_id, COUNT(i.i_id) AS item_count, COUNT(i.i_id) - COUNT(gf.i_id) AS unclaimed, COALESCE(SUM(p.price), 0) AS list_value
FROM user_group ug
JOIN user u ON u.u_id = ug.u_id
LEFT
JOIN wishlist w ON w.wisher = u.u_id AND w.g_id = ug.g_id
LEFT
JOIN item i ON i.w_id = w.w_id
LEFT
JOIN product p ON p.p_id = i.p_id
LEFT
JOIN gift gf ON gf.i_id = i.i_id
WHERE ug.g_id = ?
GROUP BY u.u_id, u.f_name, u.l_name
ORDER BY u.f_name, u.l_name;

-- the most-wished-for categories in a group (join + aggregation)
-- URL: /groups/{id}
SELECT c.c_name, COUNT(*) AS n
FROM wishlist w
JOIN item i ON i.w_id = w.w_id
JOIN product p ON p.p_id = i.p_id
JOIN category c ON c.c_id = p.c_id
WHERE w.g_id = ?
GROUP BY c.c_id, c.c_name
ORDER BY n DESC, c.c_name
LIMIT 6;

-- leaving a group, step 1: release your claims on lists in that group
-- URL: /groups/{id}/leave (POST)
DELETE gf
FROM gift gf
JOIN item i ON i.i_id = gf.i_id
JOIN wishlist w ON w.w_id = i.w_id
WHERE gf.giver = ? AND w.g_id = ?;

-- leaving a group, step 2: unshare your lists from it
-- URL: /groups/{id}/leave (POST)
UPDATE wishlist
SET g_id = NULL
WHERE wisher = ? AND g_id = ?;

-- leaving a group, step 3: remove your Secret Santa pairs
-- URL: /groups/{id}/leave (POST)
DELETE
FROM pair
WHERE g_id = ? AND (giver = ? OR receiver = ?);

-- leaving a group, step 4: remove exclusions that name you
-- URL: /groups/{id}/leave (POST)
DELETE
FROM exclude
WHERE g_id = ? AND (user_a = ? OR user_b = ?);

-- leaving a group, step 5: remove your membership
-- URL: /groups/{id}/leave (POST)
DELETE
FROM user_group
WHERE u_id = ? AND g_id = ?;

-- leaving a group, step 6: delete the group if nobody is left
-- URL: /groups/{id}/leave (POST)
DELETE
FROM giftgroup
WHERE g_id = ?
AND NOT EXISTS  (SELECT 1 FROM user_group WHERE g_id = ?);


-- My wish lists

-- your wish lists with item count and total value (join + aggregation)
-- URL: /lists, /products, /finder
SELECT w.w_id, w.w_name, w.g_id, g.g_name, COUNT(i.i_id) AS item_count, COALESCE(SUM(p.price), 0) AS total
FROM wishlist w
LEFT
JOIN giftgroup g ON g.g_id = w.g_id
LEFT
JOIN item i ON i.w_id = w.w_id
LEFT
JOIN product p ON p.p_id = i.p_id
WHERE w.wisher = ?
GROUP BY w.w_id, w.w_name, w.g_id, g.g_name
ORDER BY w.w_id;

-- the items on one of your lists
-- URL: /lists
SELECT i.i_id, i.priority, i.note, p.p_id, p.p_name, p.img_url, p.p_url, p.price, c.c_name
FROM item i
JOIN product p ON p.p_id = i.p_id
JOIN category c ON c.c_id = p.c_id
WHERE i.w_id = ?
ORDER BY i.priority DESC, i.i_id;

-- which products are already on a list, so their buttons show "Added"
-- URL: /lists, /products, /finder
SELECT p_id
FROM item
WHERE w_id = ?;

-- create a list (g_id may be NULL to keep it private)
-- URL: /lists (POST)
INSERT INTO wishlist (w_name, wisher, g_id)
VALUES (?, ?, ?);

-- add your list to a group, or unshare it with NULL
-- URL: /lists/{id}/share (POST)
UPDATE wishlist
SET g_id = ?
WHERE w_id = ? AND wisher = ?;

-- delete one of your lists
-- URL: /lists/{id}/delete (POST)
DELETE
FROM wishlist
WHERE w_id = ? AND wisher = ?;

-- add a product to your list with a priority and note, never twice
-- URL: /lists/items (POST), from /lists, /products and /finder
INSERT INTO item (p_id, w_id, priority, note)
SELECT ?, w.w_id, ?, ?
FROM wishlist w
WHERE w.w_id = ? AND w.wisher = ?
AND NOT EXISTS  (SELECT 1 FROM item i WHERE i.w_id = w.w_id AND i.p_id = ?);

-- a list's name, checking it is yours
-- URL: /lists/items (POST), /lists/{listId}/items/{itemId}/delete (POST)
SELECT w_name
FROM wishlist
WHERE w_id = ? AND wisher = ?;

-- a list's item count and total, refreshed after an add or remove
-- URL: /lists/items (POST), /lists/{listId}/items/{itemId}/delete (POST)
SELECT COUNT(i.i_id) AS item_count, COALESCE(SUM(p.price), 0) AS total
FROM wishlist w
LEFT
JOIN item i ON i.w_id = w.w_id
LEFT
JOIN product p ON p.p_id = i.p_id
WHERE w.w_id = ? AND w.wisher = ?;

-- one item on your list, to redraw its row or put it back with Undo
-- URL: /lists/{listId}/items/{itemId}/row, /lists/{listId}/items/{itemId}/delete (POST)
SELECT i.i_id, i.w_id, i.priority, i.note, p.p_id, p.p_name, p.img_url, p.p_url, p.price, c.c_name
FROM item i
JOIN wishlist w ON w.w_id = i.w_id
JOIN product p ON p.p_id = i.p_id
JOIN category c ON c.c_id = p.c_id
WHERE i.i_id = ? AND w.wisher = ?;

-- edit an item's priority and note
-- URL: /lists/{listId}/items/{itemId} (POST)
UPDATE item i
JOIN wishlist w ON w.w_id = i.w_id
SET i.priority = ?, i.note = ?
WHERE i.i_id = ? AND w.wisher = ?;

-- remove an item from your list
-- URL: /lists/{listId}/items/{itemId}/delete (POST)
DELETE i
FROM item i
JOIN wishlist w ON w.w_id = i.w_id
WHERE i.i_id = ? AND w.wisher = ?;


--  A member's list and claims

-- a list's name, owner and group
-- URL: /lists/{id}/view
SELECT w.w_id, w.w_name, w.wisher, w.g_id, g.g_name, u.u_id, u.f_name, u.l_name
FROM wishlist w
JOIN user u ON u.u_id = w.wisher
LEFT
JOIN giftgroup g ON g.g_id = w.g_id
WHERE w.w_id = ?;

-- the items on a list with claims hidden from its owner (spoiler protection)
-- URL: /lists/{id}/view
SELECT i.i_id, i.priority, i.note, p.p_name, p.img_url, p.p_url, p.price, c.c_name, gf.giver, gf.bought, u.f_name AS giver_name
FROM item i
JOIN wishlist w ON w.w_id = i.w_id
JOIN product p ON p.p_id = i.p_id
JOIN category c ON c.c_id = p.c_id
LEFT
JOIN gift gf ON gf.i_id = i.i_id AND w.wisher <> ?
LEFT
JOIN user u ON u.u_id = gf.giver
WHERE i.w_id = ?
ORDER BY i.priority DESC, i.i_id;

-- the other lists shared with the same group
-- URL: /lists/{id}/view
SELECT w.w_id, w.w_name, u.u_id, u.f_name, u.l_name
FROM wishlist w
JOIN user u ON u.u_id = w.wisher
WHERE w.g_id = ? AND w.w_id <> ?
ORDER BY u.f_name, u.l_name, w.w_id;

-- claim an item on another member's list in your group
-- URL: /claims (POST), from /lists/{id}/view
INSERT INTO gift (i_id, giver) SELECT i.i_id, ?
FROM item i
JOIN wishlist w ON w.w_id = i.w_id
JOIN user_group ug ON ug.g_id = w.g_id AND ug.u_id = ?
WHERE i.i_id = ? AND w.wisher <> ?;

-- mark a claimed item as bought
-- URL: /claims/{itemId}/purchased (POST), from /lists/{id}/view and /budget
UPDATE gift
SET bought = 1
WHERE i_id = ? AND giver = ?;

-- unclaim an item
-- URL: /claims/{itemId}/delete (POST), from /lists/{id}/view and /budget
DELETE
FROM gift
WHERE i_id = ? AND giver = ?;


-- all categories, for the filter menu
-- URL: /products, /finder
SELECT c_id, c_name
FROM category
ORDER BY c_name;

-- how many products are in the catalog
-- URL: /products
SELECT COUNT(*) AS n
FROM product
WHERE price > 0;

-- count the products that match the filters (for "N results" and paging); each filter line is added only when that filter is used
-- URL: /products
SELECT COUNT(*) AS n
FROM product p
WHERE p.price > 0
  AND MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE)   -- only with a search term
  AND p.c_id = ?                                    -- only with a category
  AND p.price >= ?                                  -- only with a minimum price
  AND p.price <= ?                                  -- only with a maximum price
  AND p.stars >= ?                                  -- only with a minimum rating
  AND p.bestseller = 1                              -- only with "Bestsellers only"
;

-- one page of matching products, best-rated first (join); with a search term on the default sort, the MATCH score ranks titles first
-- URL: /products
SELECT p.p_id, p.p_name, p.img_url, p.p_url, p.price, p.stars, p.bestseller, c.c_name,
       MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE) AS score   -- only with a search term
FROM product p JOIN category c ON c.c_id = p.c_id
WHERE p.price > 0
  AND MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE)   -- only with a search term
  AND p.c_id = ?                                    -- only with a category
  AND p.price >= ?                                  -- only with a minimum price
  AND p.price <= ?                                  -- only with a maximum price
  AND p.stars >= ?                                  -- only with a minimum rating
  AND p.bestseller = 1                              -- only with "Bestsellers only"
ORDER BY score DESC, p.stars DESC, p.price ASC
-- or by the chosen sort: p.price ASC | p.price DESC | p.bestseller DESC, p.stars DESC, p.price ASC
LIMIT ? OFFSET ?;


-- search the catalog with the categories, keywords and price range Gemini picked; the category line is dropped if it leaves too few results
-- URL: /finder
SELECT p.p_id, p.p_name, p.img_url, p.p_url, p.price, p.stars, p.bestseller, c.c_name,
       MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE) AS score
FROM product p JOIN category c ON c.c_id = p.c_id
WHERE p.price > 0 AND p.price >= ? AND p.price <= ?
  AND MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE)
  AND p.c_id IN (?, ?, ?)
ORDER BY score DESC, p.stars DESC, p.bestseller DESC
LIMIT 12;


-- your budget
-- URL: /budget
SELECT budget
FROM user
WHERE u_id = ?;

-- update your budget
-- URL: /budget (POST)
UPDATE user
SET budget = ?
WHERE u_id = ?;

-- how much you are spending on each person, and how much is already bought (join + aggregation)
-- URL: /budget
SELECT receiver.u_id, receiver.f_name, receiver.l_name, SUM(p.price) AS total_price, COUNT(*) AS item_count, SUM(CASE WHEN gf.bought THEN p.price ELSE 0 END) AS bought_total
FROM gift gf
JOIN item i ON i.i_id = gf.i_id
JOIN product p ON p.p_id = i.p_id
JOIN wishlist w ON w.w_id = i.w_id
JOIN user receiver ON receiver.u_id = w.wisher
WHERE gf.giver = ?
GROUP BY receiver.u_id, receiver.f_name, receiver.l_name
ORDER BY total_price DESC;

-- every gift you've claimed, with its group
-- URL: /budget
SELECT w.wisher AS u_id, gg.g_name, i.i_id, p.p_name, p.price, gf.bought
FROM gift gf
JOIN item i ON i.i_id = gf.i_id
JOIN product p ON p.p_id = i.p_id
JOIN wishlist w ON w.w_id = i.w_id
LEFT
JOIN giftgroup gg ON gg.g_id = w.g_id
WHERE gf.giver = ?
ORDER BY p.price DESC;

-- everyone in a group
-- URL: /groups/{id}/santa
SELECT u.u_id, u.f_name, u.l_name
FROM user_group ug
JOIN user u ON u.u_id = ug.u_id
WHERE ug.g_id = ?
ORDER BY u.f_name, u.l_name;

-- a group's exclusions (pairs who shouldn't draw each other)
-- URL: /groups/{id}/santa
SELECT e.e_id, e.note, a.f_name AS a_name, b.f_name AS b_name
FROM exclude e
JOIN user a ON a.u_id = e.user_a
JOIN user b ON b.u_id = e.user_b
WHERE e.g_id = ?
ORDER BY e.e_id;

-- add an exclusion, only between two members of the group
-- URL: /groups/{id}/santa/exclusions (POST)
INSERT INTO exclude (g_id, user_a, user_b, note)
SELECT ?, ?, ?, ?
FROM DUAL
WHERE EXISTS (SELECT 1 FROM user_group WHERE g_id = ? AND u_id = ?) AND EXISTS (SELECT 1 FROM user_group WHERE g_id = ? AND u_id = ?);

-- remove an exclusion
-- URL: /groups/{id}/santa/exclusions/{eid}/delete (POST)
DELETE
FROM exclude
WHERE e_id = ? AND g_id = ?;

-- every giver/receiver pair no exclusion rules out (the draw picks from these)
-- URL: /groups/{id}/santa, /groups/{id}/santa/draw (POST)
SELECT giver.u_id AS giver, receiver.u_id AS receiver, u.f_name AS receiver_name
FROM user_group giver
JOIN user_group receiver ON receiver.g_id = giver.g_id AND receiver.u_id <> giver.u_id
JOIN user u ON u.u_id = receiver.u_id
WHERE giver.g_id = ?
AND NOT EXISTS  (SELECT 1
FROM exclude e
WHERE e.g_id = giver.g_id AND ((e.user_a = giver.u_id AND e.user_b = receiver.u_id) OR (e.user_a = receiver.u_id AND e.user_b = giver.u_id)))
ORDER BY giver.u_id, u.f_name;

-- who you're buying for in a group, with their list
-- URL: /groups/{id}/santa
SELECT u.u_id, u.f_name, u.l_name, (SELECT MIN(w.w_id) FROM wishlist w WHERE w.wisher = u.u_id AND w.g_id = p.g_id) AS w_id
FROM pair p
JOIN user u ON u.u_id = p.receiver
WHERE p.g_id = ? AND p.giver = ?
ORDER BY u.f_name;

-- whether names have been drawn yet
-- URL: /groups/{id}/santa
SELECT COUNT(*) AS n
FROM pair
WHERE g_id = ?;

-- clear a group's draw (before drawing again, or to reset it)
-- URL: /groups/{id}/santa/draw (POST), /groups/{id}/santa/reset (POST)
DELETE
FROM pair
WHERE g_id = ?;

-- save one pair from the draw (run once per giver)
-- URL: /groups/{id}/santa/draw (POST)
INSERT INTO pair (g_id, giver, receiver)
VALUES (?, ?, ?);
