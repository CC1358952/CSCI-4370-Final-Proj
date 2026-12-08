-- search products by category, price and rating
SELECT p.p_id, p.p_name, p.img_url, p.price, p.stars, p.bestseller, c.c_name
FROM product p JOIN category c ON p.c_id = c.c_id
WHERE c.c_id=? AND p.price BETWEEN ? AND ? AND p.stars >= ?
ORDER BY p.stars DESC, p.price ASC
LIMIT ?;

-- claim an item from a friend's list
INSERT INTO gift (i_id, giver)
SELECT i.i_id, ?
FROM item i JOIN wishlist w ON i.w_id = w.w_id
WHERE i.i_id = ? AND w.wisher <> ?;

-- mark a claimed item as bought
UPDATE gift
SET bought = 1
WHERE i_id = ? AND giver = ?;

-- unclaim an item
DELETE
FROM gift
WHERE i_id = ? AND giver = ?;

-- add a product to your wishlist
INSERT INTO item (p_id, w_id, priority)
SELECT ?, w.w_id, ?
FROM wishlist w
WHERE w.w_id = ? AND w.wisher = ?;

-- view a list without showing its owner who claimed what
SELECT i.i_id, p.p_name, p.img_url, p.price, i.priority, i.note, u.u_name, g.bought
FROM item i JOIN wishlist w ON i.w_id = w.w_id
JOIN product p ON i.p_id = p.p_id
LEFT JOIN gift g ON i.i_id = g.i_id AND w.wisher <> ?
LEFT JOIN user u ON g.giver = u.u_id
WHERE i.w_id = ?
ORDER BY i.i_id;

-- total you're spending on each person you're buying for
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
SELECT u.u_id, u.u_name, SUM(p.price) AS total_value, COUNT(i.i_id)-COUNT(g.i_id) AS unclaimed_items
FROM user_group ug JOIN user u ON ug.u_id = u.u_id
JOIN wishlist w on w.wisher = u.u_id AND w.g_id = ug.g_id
JOIN item i ON i.w_id = w.w_id
JOIN product p ON i.p_id = p.p_id
LEFT JOIN gift g on g.i_id = i.i_id
WHERE ug.g_id = ?
GROUP BY u.u_id, u.u_name;

-- show the groups you're in
SELECT g.g_id, g.g_name, g.g_code, g.exchange_date,
       DATEDIFF(g.exchange_date, CURDATE()) AS days_left,
       COUNT(DISTINCT everyone.u_id) AS member_count,
       (SELECT COUNT(*) FROM pair p WHERE p.g_id = g.g_id) AS pair_count
FROM user_group mine
JOIN giftgroup g ON g.g_id = mine.g_id
JOIN user_group everyone ON everyone.g_id = g.g_id
WHERE mine.u_id = ?
GROUP BY g.g_id, g.g_name, g.g_code, g.exchange_date
ORDER BY g.exchange_date, g.g_name;

-- show a group's name, invite code and exchange date
SELECT g_id, g_name, g_code, exchange_date, DATEDIFF(exchange_date, CURDATE()) AS days_left
FROM giftgroup
WHERE g_id = ?;

-- create a group
INSERT INTO giftgroup (g_name, g_code, exchange_date)
VALUES (?, ?, ?);

-- join a group with its invite code (also adds the creator to a new group)
INSERT IGNORE INTO user_group (u_id, g_id)
SELECT ?, g_id
FROM giftgroup
WHERE g_code = ?;

-- leave a group
DELETE FROM user_group
WHERE u_id = ? AND g_id = ?;

-- show your wishlists
SELECT w.w_id, w.w_name, w.g_id, g.g_name, COUNT(i.i_id) AS item_count,
       COALESCE(SUM(p.price), 0) AS total
FROM wishlist w
LEFT JOIN giftgroup g ON g.g_id = w.g_id
LEFT JOIN item i ON i.w_id = w.w_id
LEFT JOIN product p ON p.p_id = i.p_id
WHERE w.wisher = ?
GROUP BY w.w_id, w.w_name, w.g_id, g.g_name
ORDER BY w.w_id;

-- show a list's name, owner and group
SELECT w.w_id, w.w_name, w.wisher, w.g_id, g.g_name, u.u_id, u.f_name, u.l_name
FROM wishlist w
JOIN user u ON u.u_id = w.wisher
LEFT JOIN giftgroup g ON g.g_id = w.g_id
WHERE w.w_id = ?;

-- show the lists shared with a group
SELECT w.w_id, w.w_name, u.u_id, u.f_name, u.l_name
FROM wishlist w JOIN user u ON u.u_id = w.wisher
WHERE w.g_id = ?
ORDER BY u.f_name, u.l_name, w.w_id;

-- create a wishlist
INSERT INTO wishlist (w_name, wisher, g_id)
VALUES (?, ?, ?);

-- add your list to a group
UPDATE wishlist
SET g_id = ?
WHERE w_id = ? AND wisher = ?;

-- edit an item's priority and note on your list
UPDATE item i JOIN wishlist w ON w.w_id = i.w_id
SET i.priority = ?, i.note = ?
WHERE i.i_id = ? AND w.wisher = ?;

-- remove an item from your list
DELETE i
FROM item i JOIN wishlist w ON w.w_id = i.w_id
WHERE i.i_id = ? AND w.wisher = ?;

-- update your budget
UPDATE user
SET budget = ?
WHERE u_id = ?;

-- save a secret santa pair
INSERT INTO pair (g_id, giver, receiver)
VALUES (?, ?, ?);

-- show who you're buying for in secret santa
SELECT u.u_id, u.f_name, u.l_name,
    (SELECT MIN(w.w_id) FROM wishlist w WHERE w.wisher = u.u_id AND w.g_id = p.g_id) AS w_id
FROM pair p JOIN user u ON u.u_id = p.receiver
WHERE p.g_id = ? AND p.giver = ?
ORDER BY u.f_name;
