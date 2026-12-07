-- queries.sql

-- Product search: returns products in a chosen category within a price
-- range and at or above a minimum star rating, best-rated first.
-- URL: /products
SELECT p.p_id, p.p_name, p.img_url, p.price, p.stars, p.bestseller, c.c_name
FROM product p JOIN category c ON p.c_id = c.c_id
WHERE c.c_id=? AND p.price BETWEEN ? AND ? AND p.stars >= ?
ORDER BY p.stars DESC, p.price ASC
LIMIT ?;

-- Claim an item: records that the logged-in user is buying an item on another
-- member's wishlist. Inserts nothing if the item is on the user's own list;
-- the gift primary key prevents an item from being claimed twice.
-- URL: /claims (POST, from /friend-list)
INSERT INTO gift (i_id, giver)
SELECT i.i_id, ?
FROM item i JOIN wishlist w ON i.w_id = w.w_id
WHERE i.i_id = ? AND w.wisher <> ?;


-- Mark Claims as Bought
UPDATE gift
SET bought = 1
WHERE i_id = ? AND giver = ?;

-- Unclaim Item
DELETE
FROM gift
WHERE i_id = ? AND giver = ?;

-- Add Product to Wishlist
INSERT INTO item (p_id, w_id, priority)
SELECT ?, w.w_id, ?
FROM wishlist w
WHERE w.w_id = ? AND w.wisher = ?;

-- Spoiler Protected List
SELECT i.i_id, p.p_name, p.img_url, p.price, i.priority, i.note, u.u_name, g.bought
FROM item i JOIN wishlist w ON i.w_id = w.w_id
JOIN product p ON i.p_id = p.p_id
LEFT JOIN gift g ON i.i_id = g.i_id AND w.wisher <> ?
LEFT JOIN user u ON g.giver = u.u_id
WHERE i.w_id = ?
ORDER BY i.i_id;

-- Budget and total price
SELECT receiver.u_id, receiver.u_name, SUM(p.price) AS total_price, COUNT(*) AS item_count, giver.budget AS budget
FROM gift g JOIN item i ON g.i_id = i.i_id
JOIN product p ON i.p_id = p.p_id
JOIN wishlist w ON i.w_id = w.w_id
JOIN user receiver ON w.wisher = receiver.u_id
JOIN user giver ON g.giver = giver.u_id
WHERE g.giver = ?
GROUP BY receiver.u_id, receiver.u_name, giver.budget
ORDER BY total_price DESC;

-- User Group
SELECT u.u_id, u.u_name, SUM(p.price) AS total_value, COUNT(i.i_id)-COUNT(g.i_id) AS unclaimed_items
FROM user_group ug JOIN user u ON ug.u_id = u.u_id
JOIN wishlist w on w.wisher = u.u_id AND w.g_id = ug.g_id
JOIN item i ON i.w_id = w.w_id
JOIN product p ON i.p_id = p.p_id
LEFT JOIN gift g on g.i_id = i.i_id
WHERE ug.g_id = ?
GROUP BY u.u_id, u.u_name;