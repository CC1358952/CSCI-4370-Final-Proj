-- Create the database.
create database if not exists csx370_sleigh_list;

-- Use the created database.
use csx370_sleigh_list;

-- Create the user table.
create table if not exists user (
    u_id int auto_increment,
    u_name varchar(30) not null,
    password varchar(255) not null,
    f_name varchar(30) not null,
    l_name varchar(30) not null,
    budget decimal(7, 2) default 0.00,
    primary key (u_id),
    unique (u_name),
    constraint u_name_min_length check (char_length(trim(u_name)) >= 2),
    constraint f_name_min_length check (char_length(trim(f_name)) >= 2),
    constraint l_name_min_length check (char_length(trim(l_name)) >= 2)
);

create table if not exists giftgroup (
    g_id int auto_increment,
    g_name varchar(30) not null,
    g_code varchar(9) not null,
    exchange_date date not null,
    primary key (g_id),
    unique (g_code),
    constraint g_name_min_length check (char_length(trim(g_name)) >= 2)
);

create table if not exists user_group (
    u_id int not null,
    g_id int not null,
    primary key (u_id, g_id),
    foreign key (u_id) references user(u_id) on delete cascade,
    foreign key (g_id) references giftgroup(g_id) on delete cascade
);

create table if not exists exclude (
    e_id int auto_increment,
    g_id int not null,
    user_a int not null,
    user_b int not null,
    note varchar(255),
    unique(g_id, user_a, user_b),
    primary key (e_id),
    foreign key (g_id) references giftgroup(g_id) on delete cascade,
    foreign key (user_a) references user(u_id) on delete cascade,
    foreign key (user_b) references user(u_id) on delete cascade
);

create table if not exists pair (
    pair_id int auto_increment,
    g_id int not null,
    giver int not null,
    receiver int not null,
    unique(g_id, giver),
    unique(g_id, receiver),
    primary key (pair_id),
    foreign key (g_id) references giftgroup(g_id) on delete cascade,
    foreign key (giver) references user(u_id) on delete cascade,
    foreign key (receiver) references user(u_id) on delete cascade
);

create table if not exists wishlist (
    w_id int auto_increment,
    w_name varchar(30) not null,
    wisher int not null,
    g_id int, -- if null, wishlist has not been shared with a group yet.
    primary key (w_id),
    foreign key (wisher) references user(u_id) on delete cascade,
    foreign key (g_id) references giftgroup(g_id) on delete cascade
);

create table if not exists category (
    c_id int auto_increment,
    c_name varchar(255) not null,
    primary key (c_id),
    unique (c_name)
);

create table if not exists product (
    p_id varchar(10),
    p_name varchar(255) not null,
    img_url varchar(255) not null,
    p_url varchar(255) not null,
    stars decimal(2, 1) not null,
    price decimal(7, 2) not null,
    c_id int not null,
    bestseller boolean default false,
    primary key (p_id),
    foreign key (c_id) references category(c_id) on delete cascade
);

create table if not exists item (
    i_id int auto_increment,
    p_id varchar(10) not null,
    w_id int not null,
    priority int default 0,
    note varchar(255),
    primary key (i_id),
    foreign key (w_id) references wishlist(w_id) on delete cascade,
    foreign key (p_id) references product(p_id) on delete cascade,
    constraint item_priority_range check (priority >= 0 and priority <= 1)
);

create table if not exists gift (
    i_id int not null,
    giver int not null,
    bought boolean default false,
    primary key (i_id), -- an item can only be gifted once
    foreign key (i_id) references item(i_id) on delete cascade,
    foreign key (giver) references user(u_id) on delete cascade
);

-- Indexes. See perf.txt for the queries they speed up and the measured timings.

-- Default product browse sort (/products): ORDER BY stars DESC, price ASC with LIMIT
-- reads the first rows of this index instead of sorting all 100,000 products.
create index idx_product_stars_price on product (stars desc, price asc);

-- Price-sorted browse and price-range filters (/products, /finder).
create index idx_product_price on product (price);

-- Keyword search on product titles (/products?q=..., /finder) with MATCH ... AGAINST.
create fulltext index idx_product_name_ft on product (p_name);

