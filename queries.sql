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


