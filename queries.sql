-- queries.sql
-- Every SQL statement the Sleigh List web app runs, grouped by page.
-- The app sends each one as a JDBC PreparedStatement; "?" marks a bound parameter.
-- Statements marked [JOIN] / [AGGREGATE] are the non-trivial ones.


-- =====================================================================
-- Sign up and log in   (/register.html, /login.html)
-- =====================================================================

-- Look up a user by username at login; the app checks the bcrypt hash in Java.
-- URL: /login (POST, from /login.html)
select * from user where u_name = ?;

-- Create an account with a bcrypt-hashed password.
-- URL: /register (POST, from /register.html)
insert into user (u_name, password, f_name, l_name, budget) values (?, ?, ?, ?, ?);


-- =====================================================================
-- Your groups   (/groups)
-- =====================================================================

-- [JOIN] [AGGREGATE] The logged-in user's groups with member counts, days until
-- the exchange and whether names have been drawn.
-- URL: /groups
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

-- [JOIN] Members of each of the user's groups, for the avatar row on each card.
-- URL: /groups, /lists
SELECT ug.g_id, u.u_id, u.f_name, u.l_name
FROM user_group ug
JOIN user u ON u.u_id = ug.u_id
WHERE ug.g_id IN (SELECT g_id FROM user_group WHERE u_id = ?)
ORDER BY ug.g_id, u.f_name, u.l_name;

-- Make sure a freshly generated invite code isn't already taken.
-- URL: /groups (POST)
SELECT 1 FROM giftgroup WHERE g_code = ?;

-- Create a group (run in one transaction with the next statement).
-- URL: /groups (POST)
INSERT INTO giftgroup (g_name, g_code, exchange_date) VALUES (?, ?, ?);

-- Add the creator, or someone joining by code, to the group.
-- URL: /groups (POST), /groups/join (POST)
INSERT INTO user_group (u_id, g_id) VALUES (?, ?);
INSERT IGNORE INTO user_group (u_id, g_id) VALUES (?, ?);

-- Find the group for an invite code.
-- URL: /groups/join (POST)
SELECT g_id FROM giftgroup WHERE g_code = ?;


-- =====================================================================
-- Group dashboard   (/groups/{id})
-- =====================================================================

-- Membership check used before showing any group page.
-- URL: /groups/{id}, /groups/{id}/santa, /lists, /lists/{id}/share
SELECT 1 FROM user_group WHERE u_id = ? AND g_id = ?;

-- Group header: name, invite code, exchange date and days left.
-- URL: /groups/{id}, /groups/{id}/santa
SELECT g_id, g_name, g_code, exchange_date, DATEDIFF(exchange_date, CURDATE()) AS days_left
FROM giftgroup WHERE g_id = ?;

-- [JOIN] [AGGREGATE] Each member with the size of the list they shared, how many
-- of its items nobody has claimed yet, and its total value.
-- URL: /groups/{id}
SELECT u.u_id, u.f_name, u.l_name, MIN(w.w_id) AS w_id,
       COUNT(i.i_id) AS item_count,
       COUNT(i.i_id) - COUNT(gf.i_id) AS unclaimed,
       COALESCE(SUM(p.price), 0) AS list_value
FROM user_group ug
JOIN user u ON u.u_id = ug.u_id
LEFT JOIN wishlist w ON w.wisher = u.u_id AND w.g_id = ug.g_id
LEFT JOIN item i ON i.w_id = w.w_id
LEFT JOIN product p ON p.p_id = i.p_id
LEFT JOIN gift gf ON gf.i_id = i.i_id
WHERE ug.g_id = ?
GROUP BY u.u_id, u.f_name, u.l_name
ORDER BY u.f_name, u.l_name;

-- [JOIN] [AGGREGATE] The six product categories wished for most in the group.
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

-- Leave a group (one transaction): release my claims on the group's lists,
-- un-share my lists, drop my Secret Santa pairs and exclusions, remove the
-- membership, and delete the group if nobody is left.
-- URL: /groups/{id}/leave (POST)
DELETE gf FROM gift gf
JOIN item i ON i.i_id = gf.i_id
JOIN wishlist w ON w.w_id = i.w_id
WHERE gf.giver = ? AND w.g_id = ?;
UPDATE wishlist SET g_id = NULL WHERE wisher = ? AND g_id = ?;
DELETE FROM pair WHERE g_id = ? AND (giver = ? OR receiver = ?);
DELETE FROM exclude WHERE g_id = ? AND (user_a = ? OR user_b = ?);
DELETE FROM user_group WHERE u_id = ? AND g_id = ?;
DELETE FROM giftgroup WHERE g_id = ? AND NOT EXISTS (SELECT 1 FROM user_group WHERE g_id = ?);


-- =====================================================================
-- My wish lists   (/lists)
-- =====================================================================

-- [JOIN] [AGGREGATE] The user's lists with item counts, totals and the group each is shared with.
-- URL: /lists, /products, /finder (the "Add to list" menu)
SELECT w.w_id, w.w_name, w.g_id, g.g_name, COUNT(i.i_id) AS item_count,
       COALESCE(SUM(p.price), 0) AS total
FROM wishlist w
LEFT JOIN giftgroup g ON g.g_id = w.g_id
LEFT JOIN item i ON i.w_id = w.w_id
LEFT JOIN product p ON p.p_id = i.p_id
WHERE w.wisher = ?
GROUP BY w.w_id, w.w_name, w.g_id, g.g_name
ORDER BY w.w_id;

-- The "Add a gift" search on the list page runs the product search below with
-- LIMIT 8.
-- URL: /lists?id={listId}&q=

-- [JOIN] Items on one of the user's own lists (no claim information).
-- URL: /lists?id={listId}
SELECT i.i_id, i.priority, i.note, p.p_id, p.p_name, p.img_url, p.p_url, p.price, c.c_name
FROM item i
JOIN product p ON p.p_id = i.p_id
JOIN category c ON c.c_id = p.c_id
WHERE i.w_id = ?
ORDER BY i.priority DESC, i.i_id;

-- Create a list, optionally shared with a group.
-- URL: /lists (POST)
INSERT INTO wishlist (w_name, wisher, g_id) VALUES (?, ?, ?);

-- Share a list with a group, or make it private (g_id = NULL).
-- URL: /lists/{id}/share (POST)
UPDATE wishlist SET g_id = ? WHERE w_id = ? AND wisher = ?;

-- Delete one of the user's lists (its items and claims cascade).
-- URL: /lists/{id}/delete (POST)
DELETE FROM wishlist WHERE w_id = ? AND wisher = ?;

-- Add a product to a list with its priority (Must-have / Nice to have) and an
-- optional note. Inserts nothing if the list isn't the user's or the product is
-- already on it. Also used by "Undo" after removing an item.
-- URL: /lists/items (POST, from /lists, /products and /finder)
INSERT INTO item (p_id, w_id, priority, note)
SELECT ?, w.w_id, ?, ? FROM wishlist w WHERE w.w_id = ? AND w.wisher = ?
AND NOT EXISTS (SELECT 1 FROM item i WHERE i.w_id = w.w_id AND i.p_id = ?);

-- [JOIN] [AGGREGATE] Item count and total of a list, returned after an instant
-- add or remove so the page can update its counts without reloading.
-- URL: /lists/items (POST), /lists/{listId}/items/{itemId}/delete (POST)
SELECT COUNT(i.i_id) AS item_count, COALESCE(SUM(p.price), 0) AS total
FROM wishlist w
LEFT JOIN item i ON i.w_id = w.w_id
LEFT JOIN product p ON p.p_id = i.p_id
WHERE w.w_id = ? AND w.wisher = ?;

-- [JOIN] One item on the user's own list: renders the new row after an instant
-- add, and remembers a removed item's details for "Undo".
-- URL: /lists/{listId}/items/{itemId}/row, /lists/{listId}/items/{itemId}/delete (POST)
SELECT i.i_id, i.w_id, i.priority, i.note, p.p_id, p.p_name, p.img_url, p.p_url, p.price, c.c_name
FROM item i
JOIN wishlist w ON w.w_id = i.w_id
JOIN product p ON p.p_id = i.p_id
JOIN category c ON c.c_id = p.c_id
WHERE i.i_id = ? AND w.wisher = ?;

-- Name of one of the user's lists (for the "Added to ..." message and ownership check).
-- URL: /lists/items (POST)
SELECT w_name FROM wishlist WHERE w_id = ? AND wisher = ?;

-- Product ids already on a list, to mark "On this list" in search results.
-- URL: /lists?id=&q=, /products, /finder
SELECT p_id FROM item WHERE w_id = ?;

-- [JOIN] Change an item's priority and note, only on the user's own list.
-- URL: /lists/{listId}/items/{itemId} (POST)
UPDATE item i JOIN wishlist w ON w.w_id = i.w_id
SET i.priority = ?, i.note = ?
WHERE i.i_id = ? AND w.wisher = ?;

-- [JOIN] Remove an item, only from the user's own list.
-- URL: /lists/{listId}/items/{itemId}/delete (POST)
DELETE i FROM item i JOIN wishlist w ON w.w_id = i.w_id
WHERE i.i_id = ? AND w.wisher = ?;


-- =====================================================================
-- A member's list and claims   (/lists/{id}/view)
-- =====================================================================

-- [JOIN] List header: owner, name and the group it is shared with.
-- URL: /lists/{id}/view
SELECT w.w_id, w.w_name, w.wisher, w.g_id, g.g_name, u.u_id, u.f_name, u.l_name
FROM wishlist w
JOIN user u ON u.u_id = w.wisher
LEFT JOIN giftgroup g ON g.g_id = w.g_id
WHERE w.w_id = ?;

-- [JOIN] Spoiler-protected list: items with who claimed them. The gift join only
-- matches when the viewer isn't the list owner, so owners never see claims.
-- The first parameter is the viewer (or the owner, in "Preview as ..." mode).
-- URL: /lists/{id}/view, /lists/{id}/view?preview
SELECT i.i_id, i.priority, i.note, p.p_name, p.img_url, p.p_url, p.price, c.c_name,
       gf.giver, gf.bought, u.f_name AS giver_name
FROM item i
JOIN wishlist w ON w.w_id = i.w_id
JOIN product p ON p.p_id = i.p_id
JOIN category c ON c.c_id = p.c_id
LEFT JOIN gift gf ON gf.i_id = i.i_id AND w.wisher <> ?
LEFT JOIN user u ON u.u_id = gf.giver
WHERE i.w_id = ?
ORDER BY i.priority DESC, i.i_id;

-- [JOIN] Other lists shared with the same group, for the sidebar.
-- URL: /lists/{id}/view
SELECT w.w_id, w.w_name, u.u_id, u.f_name, u.l_name
FROM wishlist w JOIN user u ON u.u_id = w.wisher
WHERE w.g_id = ? AND w.w_id <> ?
ORDER BY u.f_name, u.l_name, w.w_id;

-- [JOIN] Claim an item ("I'm buying this"). Inserts nothing unless the item is on
-- a list shared with one of the user's groups and isn't the user's own; the
-- gift primary key stops an item from being claimed twice.
-- URL: /claims (POST, from /lists/{id}/view)
INSERT INTO gift (i_id, giver)
SELECT i.i_id, ? FROM item i
JOIN wishlist w ON w.w_id = i.w_id
JOIN user_group ug ON ug.g_id = w.g_id AND ug.u_id = ?
WHERE i.i_id = ? AND w.wisher <> ?;

-- Mark a claimed gift as bought.
-- URL: /claims/{itemId}/purchased (POST, from /lists/{id}/view and /budget)
UPDATE gift SET bought = 1 WHERE i_id = ? AND giver = ?;

-- Unclaim an item so others can buy it.
-- URL: /claims/{itemId}/delete (POST, from /lists/{id}/view and /budget)
DELETE FROM gift WHERE i_id = ? AND giver = ?;


-- =====================================================================
-- Browse gifts   (/products)
-- =====================================================================

-- All categories for the filter menu.
-- URL: /products, /finder
SELECT c_id, c_name FROM category ORDER BY c_name;

-- Catalog size shown in the page header (products with a listed price).
-- URL: /products
SELECT COUNT(*) AS n FROM product WHERE price > 0;

-- [JOIN] Product search. The app adds only the filters the user set; this is the
-- full form. Keyword search uses the FULLTEXT index (idx_product_name_ft); the
-- default sort uses idx_product_stars_price and the price sorts idx_product_price.
-- ORDER BY is one of: p.stars DESC, p.price ASC | p.price ASC | p.price DESC |
-- p.bestseller DESC, p.stars DESC, p.price ASC
-- URL: /products?q=&category=&min=&max=&rating=&bestseller=&sort=&page=
-- When a keyword is given with the default sort, the SELECT also computes
--   MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE) AS score
-- and the ORDER BY starts with score DESC, so exact-phrase matches come first.
SELECT p.p_id, p.p_name, p.img_url, p.p_url, p.price, p.stars, p.bestseller, c.c_name
FROM product p JOIN category c ON c.c_id = p.c_id
WHERE p.price > 0
  AND MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE)
  AND p.c_id = ?
  AND p.price >= ?
  AND p.price <= ?
  AND p.stars >= ?
  AND p.bestseller = 1
ORDER BY p.stars DESC, p.price ASC
LIMIT ? OFFSET ?;

-- [AGGREGATE] Result count for the same filters, for "N results" and paging.
-- URL: /products
SELECT COUNT(*) AS n FROM product p
WHERE p.price > 0
  AND MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE)
  AND p.c_id = ? AND p.price >= ? AND p.price <= ? AND p.stars >= ? AND p.bestseller = 1;


-- =====================================================================
-- AI gift finder   (/finder)
-- =====================================================================

-- [JOIN] Products for what the AI (or keyword parser) read from the request:
-- keyword relevance, price range, and up to three categories. Run once inside the
-- categories and, if that finds fewer than 6, again without the category filter.
-- URL: /finder?q=
SELECT p.p_id, p.p_name, p.img_url, p.p_url, p.price, p.stars, p.bestseller, c.c_name,
       MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE) AS score
FROM product p JOIN category c ON c.c_id = p.c_id
WHERE p.price > 0 AND p.price >= ? AND p.price <= ?
  AND MATCH(p.p_name) AGAINST (? IN BOOLEAN MODE)
  AND p.c_id IN (?, ?, ?)
ORDER BY score DESC, p.stars DESC, p.bestseller DESC
LIMIT 12;


-- =====================================================================
-- Holiday budget   (/budget)
-- =====================================================================

-- The user's budget.
-- URL: /budget
SELECT budget FROM user WHERE u_id = ?;

-- Update the user's budget.
-- URL: /budget (POST)
UPDATE user SET budget = ? WHERE u_id = ?;

-- [JOIN] [AGGREGATE] Claimed spending per recipient, with how much is already bought.
-- URL: /budget
SELECT receiver.u_id, receiver.f_name, receiver.l_name,
       SUM(p.price) AS total_price, COUNT(*) AS item_count,
       SUM(CASE WHEN gf.bought THEN p.price ELSE 0 END) AS bought_total
FROM gift gf
JOIN item i ON i.i_id = gf.i_id
JOIN product p ON p.p_id = i.p_id
JOIN wishlist w ON w.w_id = i.w_id
JOIN user receiver ON receiver.u_id = w.wisher
WHERE gf.giver = ?
GROUP BY receiver.u_id, receiver.f_name, receiver.l_name
ORDER BY total_price DESC;

-- [JOIN] Every gift the user claimed, with the recipient's group.
-- URL: /budget
SELECT w.wisher AS u_id, gg.g_name, i.i_id, p.p_name, p.price, gf.bought
FROM gift gf
JOIN item i ON i.i_id = gf.i_id
JOIN product p ON p.p_id = i.p_id
JOIN wishlist w ON w.w_id = i.w_id
LEFT JOIN giftgroup gg ON gg.g_id = w.g_id
WHERE gf.giver = ?
ORDER BY p.price DESC;


-- =====================================================================
-- Secret Santa   (/groups/{id}/santa)
-- =====================================================================

-- [JOIN] Group members.
-- URL: /groups/{id}/santa
SELECT u.u_id, u.f_name, u.l_name
FROM user_group ug JOIN user u ON u.u_id = ug.u_id
WHERE ug.g_id = ? ORDER BY u.f_name, u.l_name;

-- [JOIN] Exclusions with both people's names.
-- URL: /groups/{id}/santa
SELECT e.e_id, e.note, a.f_name AS a_name, b.f_name AS b_name
FROM exclude e
JOIN user a ON a.u_id = e.user_a
JOIN user b ON b.u_id = e.user_b
WHERE e.g_id = ? ORDER BY e.e_id;

-- [JOIN] Every allowed (giver, receiver) pair: two different members with no
-- exclusion between them in either direction. Drives the "Who can draw whom"
-- panel and the draw itself.
-- URL: /groups/{id}/santa, /groups/{id}/santa/draw (POST)
SELECT giver.u_id AS giver, receiver.u_id AS receiver, u.f_name AS receiver_name
FROM user_group giver
JOIN user_group receiver ON receiver.g_id = giver.g_id AND receiver.u_id <> giver.u_id
JOIN user u ON u.u_id = receiver.u_id
WHERE giver.g_id = ?
  AND NOT EXISTS (SELECT 1 FROM exclude e
                  WHERE e.g_id = giver.g_id
                    AND ((e.user_a = giver.u_id AND e.user_b = receiver.u_id)
                      OR (e.user_a = receiver.u_id AND e.user_b = giver.u_id)))
ORDER BY giver.u_id, u.f_name;

-- Add an exclusion, only if both people are in the group (smaller id stored first).
-- URL: /groups/{id}/santa/exclusions (POST)
INSERT INTO exclude (g_id, user_a, user_b, note)
SELECT ?, ?, ?, ? FROM DUAL
WHERE EXISTS (SELECT 1 FROM user_group WHERE g_id = ? AND u_id = ?)
  AND EXISTS (SELECT 1 FROM user_group WHERE g_id = ? AND u_id = ?);

-- Remove an exclusion.
-- URL: /groups/{id}/santa/exclusions/{eid}/delete (POST)
DELETE FROM exclude WHERE e_id = ? AND g_id = ?;

-- [AGGREGATE] Whether names have been drawn.
-- URL: /groups/{id}/santa
SELECT COUNT(*) AS n FROM pair WHERE g_id = ?;

-- [JOIN] Who the logged-in user is buying for, with a link to that person's list.
-- URL: /groups/{id}/santa
SELECT u.u_id, u.f_name, u.l_name,
       (SELECT MIN(w.w_id) FROM wishlist w WHERE w.wisher = u.u_id AND w.g_id = p.g_id) AS w_id
FROM pair p JOIN user u ON u.u_id = p.receiver
WHERE p.g_id = ? AND p.giver = ?
ORDER BY u.f_name;

-- Save a draw (one transaction): clear old pairs, then insert one row per giver.
-- The assignment itself is computed in Java from the eligible pairs above.
-- URL: /groups/{id}/santa/draw (POST)
DELETE FROM pair WHERE g_id = ?;
INSERT INTO pair (g_id, giver, receiver) VALUES (?, ?, ?);

-- Redo the draw: clear every pair in the group.
-- URL: /groups/{id}/santa/reset (POST)
DELETE FROM pair WHERE g_id = ?;
