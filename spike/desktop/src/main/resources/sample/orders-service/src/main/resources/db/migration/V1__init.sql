create table order (
    id uuid primary key,
    name text not null,
    version bigint not null default 0
);

create table customer (
    id uuid primary key,
    name text not null,
    version bigint not null default 0
);

create table payment (
    id uuid primary key,
    name text not null,
    version bigint not null default 0
);

create table inventory (
    id uuid primary key,
    name text not null,
    version bigint not null default 0
);

create table shipping (
    id uuid primary key,
    name text not null,
    version bigint not null default 0
);
