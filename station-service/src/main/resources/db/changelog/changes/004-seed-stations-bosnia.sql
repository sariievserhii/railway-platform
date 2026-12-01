--liquibase formatted sql

-- Demo data: northern Bosnia and Herzegovina and the link to Serbia (Zvornik - Ruma).
-- Coordinates and platform counts are realistic approximations, not official data.

--changeset railway:station-004 context:demo
insert into stations (code, name, city, platforms, latitude, longitude) values
    -- Bosnia and Herzegovina
    ('DOBOJ',      'Doboj',      'Doboj',      6, 44.7310, 18.0880),
    ('BANJA-LUKA', 'Banja Luka', 'Banja Luka', 5, 44.7820, 17.1910),
    ('NOVI-GRAD',  'Novi Grad',  'Novi Grad',  3, 45.0480, 16.3780),
    ('TUZLA',      'Tuzla',      'Tuzla',      4, 44.5380, 18.6760),
    ('ZVORNIK',    'Zvornik',    'Zvornik',    2, 44.3870, 19.1050),
    -- Serbia
    ('RUMA',       'Ruma',       'Ruma',       4, 45.0080, 19.8220);
--rollback delete from stations where code in ('DOBOJ','BANJA-LUKA','NOVI-GRAD','TUZLA','ZVORNIK','RUMA');
